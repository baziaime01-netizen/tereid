package com.example.data.repository

import com.example.data.catalog.MarketCatalog
import com.example.data.local.AtlasDatabase
import com.example.data.local.BacktestRunEntity
import com.example.data.local.CachedCandleEntity
import com.example.data.local.PaperPositionEntity
import com.example.data.local.SettingsEntity
import com.example.data.local.SignalAuditEntity
import com.example.data.remote.BinancePublicAdapter
import com.example.data.remote.CoinbasePublicAdapter
import com.example.data.remote.FrankfurterFxAdapter
import com.example.domain.engine.BacktestEngine
import com.example.domain.engine.CandleValidator
import com.example.domain.engine.MultiTimeframeAndDecisionEngine
import com.example.domain.model.AnalysisStageProgress
import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.AuditOutcomeStatus
import com.example.domain.model.BacktestConfig
import com.example.domain.model.BacktestMetrics
import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketDataSnapshot
import com.example.domain.model.MarketType
import com.example.domain.model.PaperPosition
import com.example.domain.model.PaperPositionStatus
import com.example.domain.model.SignalAuditRecord
import com.example.domain.model.SignalOutputStatus
import com.example.domain.model.SignalReport
import com.example.domain.model.SourceHealthStatus
import com.example.domain.model.SymbolSpec
import com.example.domain.model.Timeframe
import com.example.domain.model.TrendDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class AtlasRepository(
    private val db: AtlasDatabase,
    private val binanceAdapter: BinancePublicAdapter,
    private val coinbaseAdapter: CoinbasePublicAdapter,
    private val frankfurterAdapter: FrankfurterFxAdapter
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _sourceHealth = MutableStateFlow<List<SourceHealthStatus>>(defaultSourceHealth())
    val sourceHealth: StateFlow<List<SourceHealthStatus>> = _sourceHealth.asStateFlow()

    val auditRecords: Flow<List<SignalAuditRecord>> = db.signalAuditDao()
        .observeAllAuditRecords()
        .map { list -> list.map { it.toDomain() } }

    val paperPositions: Flow<List<PaperPosition>> = db.paperPositionDao()
        .observeAllPositions()
        .map { list -> list.map { it.toDomain() } }

    val recentBacktests: Flow<List<BacktestMetrics>> = db.backtestRunDao()
        .observeRecentRuns()
        .map { entities ->
            entities.mapNotNull { runCatching { json.decodeFromString<BacktestMetrics>(it.payloadJson) }.getOrNull() }
        }

    val userSettings: Flow<AtlasUserSettings> = db.settingsDao()
        .observeSettings()
        .map { entity ->
            entity?.let { runCatching { json.decodeFromString<AtlasUserSettings>(it.payloadJson) }.getOrNull() }
                ?: AtlasUserSettings()
        }

    suspend fun getSettingsOnce(): AtlasUserSettings = withContext(Dispatchers.IO) {
        val raw = db.settingsDao().getSettingsOnce()?.payloadJson
        raw?.let { runCatching { json.decodeFromString<AtlasUserSettings>(it) }.getOrNull() }
            ?: AtlasUserSettings()
    }

    suspend fun saveSettings(settings: AtlasUserSettings) = withContext(Dispatchers.IO) {
        db.settingsDao().saveSettings(SettingsEntity(id = 1, payloadJson = json.encodeToString(settings)))
    }

    suspend fun clearCandleCache() = withContext(Dispatchers.IO) {
        db.candleCacheDao().clearAllCache()
    }

    suspend fun fetchMarketSnapshot(
        symbolSpec: SymbolSpec,
        timeframe: Timeframe,
        limit: Int = 220,
        nowEpochMs: Long = System.currentTimeMillis()
    ): MarketDataSnapshot = withContext(Dispatchers.IO) {
        if (!symbolSpec.isPublicFeedSupported) {
            return@withContext MarketDataSnapshot(
                symbolSpec = symbolSpec,
                timeframe = timeframe,
                candles = emptyList(),
                rejectedCount = 0,
                gapCount = 0,
                freshnessStatus = DataFreshnessStatus.UNAVAILABLE,
                crossSourceDeviationPct = null,
                anomalyWarningFa = symbolSpec.unavailableReasonFa,
                lastUpdatedEpochMs = null,
                isFromCache = false,
                errorMessageFa = symbolSpec.unavailableReasonFa ?: "داده در دسترس نیست"
            )
        }

        // Check short-lived cache first (30s for Crypto, 15m for ECB Forex)
        val cachedEntities = db.candleCacheDao().getCandles(symbolSpec.symbol, timeframe.code)
        val cacheTtlMs = if (symbolSpec.marketType == MarketType.CRYPTO) 30_000L else 15 * 60_000L
        val newestFetch = cachedEntities.maxOfOrNull { it.fetchedAtEpochMs } ?: 0L
        if (cachedEntities.size >= 30 && (nowEpochMs - newestFetch) <= cacheTtlMs) {
            val cachedCandles = cachedEntities.map { it.toDomain(timeframe) }
            val validated = CandleValidator.validateAndSanitize(
                rawCandles = cachedCandles,
                timeframe = timeframe,
                nowEpochMs = nowEpochMs,
                isFromOfflineCache = false,
                isDelayedFeed = symbolSpec.marketType == MarketType.FOREX
            )
            return@withContext MarketDataSnapshot(
                symbolSpec = symbolSpec,
                timeframe = timeframe,
                candles = validated.validClosedCandles + listOfNotNull(validated.latestUnclosedCandle),
                rejectedCount = validated.rejectedCount,
                gapCount = validated.gapCount,
                freshnessStatus = validated.freshnessStatus,
                crossSourceDeviationPct = null,
                anomalyWarningFa = null,
                lastUpdatedEpochMs = newestFetch,
                isFromCache = true,
                errorMessageFa = null
            )
        }

        val adapterResult = when (symbolSpec.marketType) {
            MarketType.CRYPTO -> binanceAdapter.fetchCandles(symbolSpec, timeframe, limit, nowEpochMs)
            MarketType.FOREX -> frankfurterAdapter.fetchCandles(symbolSpec, timeframe, limit, nowEpochMs)
            else -> Result.failure(UnsupportedOperationException("داده در دسترس نیست"))
        }

        if (adapterResult.isSuccess) {
            val payload = adapterResult.getOrThrow()
            updateSourceHealth(
                sourceId = payload.sourceId,
                status = if (payload.isDelayedFeed) DataFreshnessStatus.DELAYED else DataFreshnessStatus.LIVE,
                latencyMs = payload.latencyMs,
                errorSafe = null,
                timestampMs = nowEpochMs
            )

            val sanitized = CandleValidator.validateAndSanitize(
                rawCandles = payload.candles,
                timeframe = timeframe,
                nowEpochMs = nowEpochMs,
                isFromOfflineCache = false,
                isDelayedFeed = payload.isDelayedFeed
            )

            val allClean = sanitized.validClosedCandles + listOfNotNull(sanitized.latestUnclosedCandle)
            if (allClean.isNotEmpty()) {
                db.candleCacheDao().upsertCandles(allClean.map { it.toEntity() })
            }

            // Cross-source check on Coinbase if available
            var deviationPct: Double? = null
            var anomalyNote: String? = null
            val coinbaseId = symbolSpec.coinbaseProductId
            val lastClosedPrice = sanitized.validClosedCandles.lastOrNull()?.close
            if (coinbaseId != null && lastClosedPrice != null) {
                val cbRes = coinbaseAdapter.fetchLatestClosePrice(coinbaseId, timeframe)
                if (cbRes.isSuccess) {
                    val (cbPrice, cbLatency) = cbRes.getOrThrow()
                    updateSourceHealth("coinbase_public", DataFreshnessStatus.LIVE, cbLatency, null, nowEpochMs)
                    deviationPct = CandleValidator.calculateCrossSourceDeviationPct(lastClosedPrice, cbPrice)
                    if (deviationPct != null && deviationPct > 1.5) {
                        anomalyNote = "اختلاف قیمت ${"%.2f".format(deviationPct)}٪ بین Binance و Coinbase مشاهده شد؛ صدور سیگنال متوقف می‌شود."
                    }
                } else {
                    updateSourceHealth("coinbase_public", DataFreshnessStatus.SOURCE_OFFLINE, null, "عدم دسترسی به منبع دوم", nowEpochMs)
                }
            }

            return@withContext MarketDataSnapshot(
                symbolSpec = symbolSpec,
                timeframe = timeframe,
                candles = allClean,
                rejectedCount = sanitized.rejectedCount,
                gapCount = sanitized.gapCount,
                freshnessStatus = sanitized.freshnessStatus,
                crossSourceDeviationPct = deviationPct,
                anomalyWarningFa = anomalyNote,
                lastUpdatedEpochMs = nowEpochMs,
                isFromCache = false,
                errorMessageFa = null
            )
        } else {
            val errMsg = adapterResult.exceptionOrNull()?.localizedMessage ?: "خطا در دریافت داده"
            val sourceId = if (symbolSpec.marketType == MarketType.CRYPTO) "binance_public" else "frankfurter_ecb"
            updateSourceHealth(sourceId, DataFreshnessStatus.SOURCE_OFFLINE, null, errMsg, nowEpochMs)

            // Fallback to cached candles ONLY labeled strictly as SOURCE_OFFLINE
            if (cachedEntities.isNotEmpty()) {
                val cachedCandles = cachedEntities.map { it.toDomain(timeframe) }
                val validated = CandleValidator.validateAndSanitize(
                    rawCandles = cachedCandles,
                    timeframe = timeframe,
                    nowEpochMs = nowEpochMs,
                    isFromOfflineCache = true,
                    isDelayedFeed = symbolSpec.marketType == MarketType.FOREX
                )
                return@withContext MarketDataSnapshot(
                    symbolSpec = symbolSpec,
                    timeframe = timeframe,
                    candles = validated.validClosedCandles,
                    rejectedCount = validated.rejectedCount,
                    gapCount = validated.gapCount,
                    freshnessStatus = DataFreshnessStatus.SOURCE_OFFLINE,
                    crossSourceDeviationPct = null,
                    anomalyWarningFa = "ارتباط قطع است؛ داده ذخیره‌شده قبلی با وضعیت آفلاین نمایش داده می‌شود و سیگنال جدید صادر نمی‌گردد.",
                    lastUpdatedEpochMs = newestFetch,
                    isFromCache = true,
                    errorMessageFa = errMsg
                )
            }

            return@withContext MarketDataSnapshot(
                symbolSpec = symbolSpec,
                timeframe = timeframe,
                candles = emptyList(),
                rejectedCount = 0,
                gapCount = 0,
                freshnessStatus = DataFreshnessStatus.SOURCE_OFFLINE,
                crossSourceDeviationPct = null,
                anomalyWarningFa = errMsg,
                lastUpdatedEpochMs = null,
                isFromCache = false,
                errorMessageFa = errMsg
            )
        }
    }

    suspend fun runFullSymbolAnalysis(
        symbolSpec: SymbolSpec,
        primaryTimeframe: Timeframe,
        onProgress: (AnalysisStageProgress) -> Unit
    ): Pair<MarketDataSnapshot, SignalReport?> {
        val settings = getSettingsOnce()
        onProgress(AnalysisStageProgress(1, 5, "دریافت و اعتبارسنجی داده تایم‌فریم اصلی (${primaryTimeframe.labelFa})"))
        val primarySnap = fetchMarketSnapshot(symbolSpec, primaryTimeframe)

        if (!symbolSpec.isPublicFeedSupported || primarySnap.candles.isEmpty()) {
            return primarySnap to null
        }

        val higherTf = when (primaryTimeframe) {
            Timeframe.M15 -> Timeframe.H1
            Timeframe.H1 -> Timeframe.H4
            Timeframe.H4 -> Timeframe.D1
            Timeframe.D1 -> Timeframe.W1
            Timeframe.W1 -> null
        }
        val lowerTf = when (primaryTimeframe) {
            Timeframe.W1 -> Timeframe.D1
            Timeframe.D1 -> if (symbolSpec.marketType == MarketType.CRYPTO) Timeframe.H4 else null
            Timeframe.H4 -> Timeframe.H1
            Timeframe.H1 -> Timeframe.M15
            Timeframe.M15 -> null
        }

        onProgress(AnalysisStageProgress(2, 5, "دریافت داده‌های چندتایم‌فریمی و راستی‌آزمایی منابع"))
        val higherSnap = higherTf?.let { fetchMarketSnapshot(symbolSpec, it, limit = 120) }
        val lowerSnap = lowerTf?.let { fetchMarketSnapshot(symbolSpec, it, limit = 120) }

        onProgress(AnalysisStageProgress(3, 5, "محاسبه اندیکاتورها، ساختار بازار و سطوح عرضه و تقاضا"))
        val report = withContext(Dispatchers.Default) {
            MultiTimeframeAndDecisionEngine.generateSignalReport(
                symbolSpec = symbolSpec,
                primarySnapshot = primarySnap,
                higherTfSnapshot = higherSnap,
                lowerTfSnapshot = lowerSnap,
                settings = settings
            )
        }

        onProgress(AnalysisStageProgress(4, 5, "ثبت گزارش در دفتر کل خودارزیابی (Audit Log)"))
        recordAuditEntry(report, primarySnap.candles.lastOrNull { it.isClosed }?.close)

        onProgress(AnalysisStageProgress(5, 5, "ارزیابی سناریوهای باز و تکمیل گزارش"))
        evaluatePendingAuditsAndPaperPositions(symbolSpec.symbol, primarySnap.candles.filter { it.isClosed })

        return primarySnap to report
    }

    suspend fun runAndStoreBacktest(
        symbolSpec: SymbolSpec,
        config: BacktestConfig
    ): Result<BacktestMetrics> = withContext(Dispatchers.IO) {
        val snap = fetchMarketSnapshot(symbolSpec, config.timeframe, limit = 500)
        if (snap.candles.size < 65) {
            return@withContext Result.failure(
                IllegalStateException(snap.errorMessageFa ?: "تعداد کندل معتبر (${snap.candles.size}) برای اجرای بک‌تست علمی کافی نیست.")
            )
        }
        val metrics = withContext(Dispatchers.Default) {
            BacktestEngine.runBacktest(snap.candles, config)
        }
        db.backtestRunDao().insertRun(
            BacktestRunEntity(
                runId = "BT-${config.symbol}-${config.timeframe.code}-${metrics.executedAtEpochMs}",
                symbol = config.symbol,
                timeframeCode = config.timeframe.code,
                executedAtEpochMs = metrics.executedAtEpochMs,
                payloadJson = json.encodeToString(metrics)
            )
        )
        Result.success(metrics)
    }

    suspend fun openPaperPositionFromReport(report: SignalReport, notionalUsd: Double = 1000.0): Result<PaperPosition> =
        withContext(Dispatchers.IO) {
            if (report.outputStatus == SignalOutputStatus.NO_SIGNAL ||
                report.hypotheticalStopLoss == null ||
                report.hypotheticalTarget1 == null ||
                report.invalidationPrice == null
            ) {
                return@withContext Result.failure(IllegalStateException("برای گزارش «عدم صدور سیگنال» امکان ثبت شبیه‌سازی وجود ندارد."))
            }
            val entry = ((report.hypotheticalEntryLow ?: 0.0) + (report.hypotheticalEntryHigh ?: 0.0)) / 2.0
            if (entry <= 0.0) {
                return@withContext Result.failure(IllegalStateException("محدوده ورود فرضی معتبر نیست."))
            }
            val pos = PaperPosition(
                id = "SIM-${UUID.randomUUID().toString().take(8)}",
                signalId = report.signalId,
                marketType = report.marketType,
                symbol = report.symbol,
                direction = report.scenarioDirection,
                entryPrice = entry,
                stopLoss = report.hypotheticalStopLoss,
                targetPrice = report.hypotheticalTarget1,
                invalidationPrice = report.invalidationPrice,
                notionalSizeUsd = notionalUsd,
                openedAtEpochMs = System.currentTimeMillis(),
                validUntilEpochMs = report.validUntilEpochMs,
                status = PaperPositionStatus.OPEN,
                closedAtEpochMs = null,
                exitPrice = null,
                realizedPnlPct = null,
                algorithmVersion = report.algorithmVersion,
                noteFa = "معامله آموزشی/شبیه‌سازی — بدون ارسال سفارش واقعی"
            )
            db.paperPositionDao().upsertPosition(pos.toEntity())
            Result.success(pos)
        }

    suspend fun closePaperPositionManually(position: PaperPosition, currentPrice: Double) = withContext(Dispatchers.IO) {
        val pnl = if (position.direction == TrendDirection.BULLISH) {
            (currentPrice - position.entryPrice) / position.entryPrice * 100.0
        } else {
            (position.entryPrice - currentPrice) / position.entryPrice * 100.0
        }
        db.paperPositionDao().upsertPosition(
            position.copy(
                status = PaperPositionStatus.CLOSED_MANUAL,
                closedAtEpochMs = System.currentTimeMillis(),
                exitPrice = currentPrice,
                realizedPnlPct = pnl
            ).toEntity()
        )
    }

    private suspend fun recordAuditEntry(report: SignalReport, refPrice: Double?) {
        val initialOutcome = if (report.outputStatus == SignalOutputStatus.NO_SIGNAL) {
            AuditOutcomeStatus.NO_SIGNAL_RECORDED
        } else {
            AuditOutcomeStatus.PENDING
        }
        db.signalAuditDao().insertAuditRecord(
            SignalAuditEntity(
                signalId = report.signalId,
                marketTypeName = report.marketType.name,
                symbol = report.symbol,
                timeframeCode = report.primaryTimeframe.code,
                directionName = report.scenarioDirection.name,
                outputStatusName = report.outputStatus.name,
                qualityScore = report.qualityBreakdown.totalScore0To100,
                createdAtEpochMs = report.generatedAtEpochMs,
                validUntilEpochMs = report.validUntilEpochMs,
                referencePrice = refPrice,
                invalidationPrice = report.invalidationPrice,
                targetPrice = report.hypotheticalTarget1,
                stopLossPrice = report.hypotheticalStopLoss,
                outcomeStatusName = initialOutcome.name,
                evaluatedAtEpochMs = if (initialOutcome == AuditOutcomeStatus.NO_SIGNAL_RECORDED) report.generatedAtEpochMs else null,
                realizedMovePct = null,
                algorithmVersion = report.algorithmVersion
            )
        )
    }

    private suspend fun evaluatePendingAuditsAndPaperPositions(symbol: String, closedCandles: List<Candle>) {
        if (closedCandles.isEmpty()) return
        val now = System.currentTimeMillis()
        val pending = db.signalAuditDao().getPendingRecords().filter { it.symbol == symbol }
        for (rec in pending) {
            val postCandles = closedCandles.filter { it.closeTimeEpochMs > rec.createdAtEpochMs }
            if (postCandles.isEmpty()) continue
            val ref = rec.referencePrice ?: continue
            val target = rec.targetPrice
            val stop = rec.stopLossPrice
            val isBull = rec.directionName == TrendDirection.BULLISH.name

            var resolved: AuditOutcomeStatus? = null
            var movePct: Double? = null

            for (c in postCandles) {
                if (isBull) {
                    if (stop != null && c.low <= stop) {
                        resolved = AuditOutcomeStatus.STOP_HIT
                        movePct = (stop - ref) / ref * 100.0
                        break
                    }
                    if (target != null && c.high >= target) {
                        resolved = AuditOutcomeStatus.TARGET_REACHED
                        movePct = (target - ref) / ref * 100.0
                        break
                    }
                } else {
                    if (stop != null && c.high >= stop) {
                        resolved = AuditOutcomeStatus.STOP_HIT
                        movePct = (ref - stop) / ref * 100.0
                        break
                    }
                    if (target != null && c.low <= target) {
                        resolved = AuditOutcomeStatus.TARGET_REACHED
                        movePct = (ref - target) / ref * 100.0
                        break
                    }
                }
            }

            if (resolved == null && now > rec.validUntilEpochMs) {
                resolved = AuditOutcomeStatus.EXPIRED_INCONCLUSIVE
                val lastClose = postCandles.last().close
                movePct = if (isBull) (lastClose - ref) / ref * 100.0 else (ref - lastClose) / ref * 100.0
            }

            if (resolved != null) {
                db.signalAuditDao().updateAuditOutcome(rec.signalId, resolved.name, now, movePct)
            }
        }
    }

    private fun updateSourceHealth(
        sourceId: String,
        status: DataFreshnessStatus,
        latencyMs: Long?,
        errorSafe: String?,
        timestampMs: Long
    ) {
        _sourceHealth.value = _sourceHealth.value.map { item ->
            if (item.sourceId == sourceId) {
                item.copy(
                    status = status,
                    lastSuccessEpochMs = if (errorSafe == null) timestampMs else item.lastSuccessEpochMs,
                    lastLatencyMs = latencyMs ?: item.lastLatencyMs,
                    lastErrorSafe = errorSafe
                )
            } else item
        }
    }

    private fun defaultSourceHealth(): List<SourceHealthStatus> = listOf(
        SourceHealthStatus(
            sourceId = "binance_public",
            sourceName = "Binance Public Spot (+ data-api.binance.vision)",
            marketType = MarketType.CRYPTO,
            status = DataFreshnessStatus.DELAYED,
            lastSuccessEpochMs = null,
            lastLatencyMs = null,
            lastErrorSafe = null,
            rateLimitNoteFa = MarketType.CRYPTO.rateLimitNoteFa
        ),
        SourceHealthStatus(
            sourceId = "coinbase_public",
            sourceName = "Coinbase Exchange Public (راستی‌آزمایی متقابل)",
            marketType = MarketType.CRYPTO,
            status = DataFreshnessStatus.DELAYED,
            lastSuccessEpochMs = null,
            lastLatencyMs = null,
            lastErrorSafe = null,
            rateLimitNoteFa = "فراخوانی برای بررسی اختلاف قیمت منابع",
            isCrossCheckSource = true
        ),
        SourceHealthStatus(
            sourceId = "frankfurter_ecb",
            sourceName = "Frankfurter / ECB Reference API",
            marketType = MarketType.FOREX,
            status = DataFreshnessStatus.DELAYED,
            lastSuccessEpochMs = null,
            lastLatencyMs = null,
            lastErrorSafe = null,
            rateLimitNoteFa = MarketType.FOREX.rateLimitNoteFa
        ),
        SourceHealthStatus(
            sourceId = "unavailable_licensed_markets",
            sourceName = "سهام / شاخص‌ها / کالاها / آتی",
            marketType = MarketType.STOCKS,
            status = DataFreshnessStatus.UNAVAILABLE,
            lastSuccessEpochMs = null,
            lastLatencyMs = null,
            lastErrorSafe = "بدون سرور واسط یا کلید رسمی غیرفعال است",
            rateLimitNoteFa = "داده ساختگی تولید نمی‌شود"
        )
    )
}

private fun Candle.toEntity() = CachedCandleEntity(
    symbol = symbol,
    timeframeCode = timeframe.code,
    openTimeEpochMs = openTimeEpochMs,
    closeTimeEpochMs = closeTimeEpochMs,
    marketTypeName = marketType.name,
    open = open,
    high = high,
    low = low,
    close = close,
    volume = volume,
    timezoneId = timezoneId,
    fetchedAtEpochMs = fetchedAtEpochMs,
    sourceId = sourceId,
    sourceName = sourceName,
    isClosed = isClosed,
    isComplete = isComplete,
    priceUnit = priceUnit,
    quoteCurrency = quoteCurrency
)

private fun CachedCandleEntity.toDomain(timeframe: Timeframe) = Candle(
    marketType = MarketType.valueOf(marketTypeName),
    symbol = symbol,
    open = open,
    high = high,
    low = low,
    close = close,
    volume = volume,
    timeframe = timeframe,
    openTimeEpochMs = openTimeEpochMs,
    closeTimeEpochMs = closeTimeEpochMs,
    timezoneId = timezoneId,
    fetchedAtEpochMs = fetchedAtEpochMs,
    sourceId = sourceId,
    sourceName = sourceName,
    isClosed = isClosed,
    isComplete = isComplete,
    freshnessStatus = DataFreshnessStatus.LIVE,
    priceUnit = priceUnit,
    quoteCurrency = quoteCurrency
)

private fun SignalAuditEntity.toDomain() = SignalAuditRecord(
    signalId = signalId,
    marketType = MarketType.valueOf(marketTypeName),
    symbol = symbol,
    timeframe = Timeframe.entries.firstOrNull { it.code == timeframeCode } ?: Timeframe.H4,
    direction = TrendDirection.valueOf(directionName),
    outputStatus = SignalOutputStatus.valueOf(outputStatusName),
    qualityScore = qualityScore,
    createdAtEpochMs = createdAtEpochMs,
    validUntilEpochMs = validUntilEpochMs,
    referencePrice = referencePrice,
    invalidationPrice = invalidationPrice,
    targetPrice = targetPrice,
    stopLossPrice = stopLossPrice,
    outcomeStatus = AuditOutcomeStatus.valueOf(outcomeStatusName),
    evaluatedAtEpochMs = evaluatedAtEpochMs,
    realizedMovePct = realizedMovePct,
    algorithmVersion = algorithmVersion
)

private fun PaperPosition.toEntity() = PaperPositionEntity(
    id = id,
    signalId = signalId,
    marketTypeName = marketType.name,
    symbol = symbol,
    directionName = direction.name,
    entryPrice = entryPrice,
    stopLoss = stopLoss,
    targetPrice = targetPrice,
    invalidationPrice = invalidationPrice,
    notionalSizeUsd = notionalSizeUsd,
    openedAtEpochMs = openedAtEpochMs,
    validUntilEpochMs = validUntilEpochMs,
    statusName = status.name,
    closedAtEpochMs = closedAtEpochMs,
    exitPrice = exitPrice,
    realizedPnlPct = realizedPnlPct,
    algorithmVersion = algorithmVersion,
    noteFa = noteFa
)

private fun PaperPositionEntity.toDomain() = PaperPosition(
    id = id,
    signalId = signalId,
    marketType = MarketType.valueOf(marketTypeName),
    symbol = symbol,
    direction = TrendDirection.valueOf(directionName),
    entryPrice = entryPrice,
    stopLoss = stopLoss,
    targetPrice = targetPrice,
    invalidationPrice = invalidationPrice,
    notionalSizeUsd = notionalSizeUsd,
    openedAtEpochMs = openedAtEpochMs,
    validUntilEpochMs = validUntilEpochMs,
    status = PaperPositionStatus.valueOf(statusName),
    closedAtEpochMs = closedAtEpochMs,
    exitPrice = exitPrice,
    realizedPnlPct = realizedPnlPct,
    algorithmVersion = algorithmVersion,
    noteFa = noteFa
)
