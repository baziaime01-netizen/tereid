package com.example.domain.engine

import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.Candle
import com.example.domain.model.CorrelationGroup
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.EvidenceItem
import com.example.domain.model.EvidencePolarity
import com.example.domain.model.EvidenceQualityBreakdown
import com.example.domain.model.EvidenceQualityWeights
import com.example.domain.model.FibonacciLevels
import com.example.domain.model.GateCheckResult
import com.example.domain.model.IndicatorSnapshot
import com.example.domain.model.MarketConditionReport
import com.example.domain.model.MarketDataSnapshot
import com.example.domain.model.MarketRegime
import com.example.domain.model.MarketType
import com.example.domain.model.MultiTimeframeReport
import com.example.domain.model.ProbabilityAssessment
import com.example.domain.model.SignalOutputStatus
import com.example.domain.model.SignalReport
import com.example.domain.model.SupplementalToolsSnapshot
import com.example.domain.model.SymbolSpec
import com.example.domain.model.Timeframe
import com.example.domain.model.TrendAnalysis
import com.example.domain.model.TrendDirection
import com.example.domain.model.VolumeAnalysis
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

object MultiTimeframeAndDecisionEngine {

    const val ALGORITHM_VERSION = "ATLAS-RULE-v1.0.0"

    fun analyzeTrend(candles: List<Candle>, indicators: IndicatorSnapshot): TrendAnalysis {
        if (candles.size < 20) {
            return TrendAnalysis(TrendDirection.NEUTRAL, TrendDirection.NEUTRAL, TrendDirection.NEUTRAL, 0, "داده کافی نیست")
        }
        val close = candles.last().close
        val ema20 = indicators.ema20
        val ema50 = indicators.ema50
        val ema200 = indicators.ema200

        val macro = when {
            ema200 != null && ema50 != null && close > ema200 && ema50 > ema200 -> TrendDirection.BULLISH
            ema200 != null && ema50 != null && close < ema200 && ema50 < ema200 -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val medium = when {
            ema20 != null && ema50 != null && close > ema50 && ema20 > ema50 -> TrendDirection.BULLISH
            ema20 != null && ema50 != null && close < ema50 && ema20 < ema50 -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
        val shortPrev = candles.getOrNull(candles.size - 6)?.close ?: close
        val pctDelta = (close - shortPrev) / shortPrev * 100.0
        val short = when {
            pctDelta > 0.6 -> TrendDirection.BULLISH
            pctDelta < -0.6 -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }

        val alignmentBonus = listOf(macro, medium, short).count { it == medium && it != TrendDirection.NEUTRAL } * 25
        val slopeBonus = min(25, (abs(pctDelta) * 5).toInt())
        val strength = (alignmentBonus + slopeBonus).coerceIn(0, 100)

        val phaseHint = when {
            macro == TrendDirection.BULLISH && short == TrendDirection.BEARISH -> "احتمال اصلاح کوتاه‌مدت در روند صعودی کلان"
            macro == TrendDirection.BEARISH && short == TrendDirection.BULLISH -> "احتمال پولبک موقت در روند نزولی کلان"
            else -> null
        }

        return TrendAnalysis(macro, medium, short, strength, phaseHint)
    }

    fun analyzeVolumeAndCondition(
        candles: List<Candle>,
        symbolSpec: SymbolSpec,
        indicators: IndicatorSnapshot,
        snapshot: MarketDataSnapshot
    ): Pair<VolumeAnalysis, MarketConditionReport> {
        val volumes = candles.mapNotNull { it.volume }.filter { it > 0.0 }
        val lastVol = candles.lastOrNull()?.volume
        val volumeAnalysis = if (symbolSpec.marketType == MarketType.FOREX || volumes.size < 20 || lastVol == null) {
            VolumeAnalysis(
                isVolumeReliable = false,
                limitationNoteFa = if (symbolSpec.marketType == MarketType.FOREX) {
                    "نرخ مرجع روزانه فارکس فاقد داده حجم معاملاتی است."
                } else {
                    "داده حجم معتبر برای مقایسه با میانگین در دسترس نیست."
                },
                relativeVolumeRatio = null,
                sameHourBaselineRatio = null,
                priceVolumeDivergenceFa = null
            )
        } else {
            val avgVol = volumes.takeLast(20).average().coerceAtLeast(1e-9)
            val relVol = lastVol / avgVol
            val recentPriceChange = if (candles.size >= 5) {
                candles.last().close - candles[candles.size - 5].close
            } else 0.0
            val avgPrevVol = volumes.dropLast(3).takeLast(10).average().coerceAtLeast(1e-9)
            val avgRecentVol = volumes.takeLast(3).average()
            val divergence = when {
                recentPriceChange > 0 && avgRecentVol < avgPrevVol * 0.7 ->
                    "واگرایی منفی حجم: رشد قیمت با کاهش حجم در همین منبع همراه بوده است."
                recentPriceChange < 0 && avgRecentVol < avgPrevVol * 0.7 ->
                    "کاهش فشار فروش: افت قیمت با حجم پایین‌تر رخ داده است."
                else -> null
            }
            VolumeAnalysis(
                isVolumeReliable = true,
                limitationNoteFa = "حجم مربوط به منبع ${symbolSpec.primarySourceName} است و نماینده کل حجم بازار جهانی نیست.",
                relativeVolumeRatio = relVol,
                sameHourBaselineRatio = relVol,
                priceVolumeDivergenceFa = divergence
            )
        }

        // Volatility and gap check
        val atrSeries = TechnicalIndicators.atrSeries(candles, 14).filterNotNull()
        val medianAtr = if (atrSeries.isNotEmpty()) {
            val sorted = atrSeries.sorted()
            sorted[sorted.size / 2]
        } else null
        val currentAtr = indicators.atr14
        val abnormalVol = currentAtr != null && medianAtr != null && medianAtr > 0 && currentAtr > medianAtr * 2.2

        var gapDetected = false
        for (i in max(1, candles.size - 10) until candles.size) {
            val prevClose = candles[i - 1].close
            val gapPct = abs(candles[i].open - prevClose) / prevClose * 100.0
            if (gapPct > 1.8) {
                gapDetected = true
                break
            }
        }

        val close = candles.lastOrNull()?.close ?: 0.0
        val bbWidthPct = if (indicators.bbUpper != null && indicators.bbLower != null && close > 0) {
            (indicators.bbUpper - indicators.bbLower) / close * 100.0
        } else null

        val regime = when {
            snapshot.freshnessStatus == DataFreshnessStatus.UNAVAILABLE || snapshot.freshnessStatus == DataFreshnessStatus.SOURCE_OFFLINE ->
                MarketRegime.ILLIQUID_OR_UNRELIABLE
            abnormalVol -> MarketRegime.HIGH_VOLATILITY
            bbWidthPct != null && bbWidthPct < 2.2 -> MarketRegime.RANGING
            else -> MarketRegime.TRENDING
        }

        val condition = MarketConditionReport(
            regime = regime,
            abnormalVolatility = abnormalVol,
            liquidityWarningFa = if (snapshot.gapCount > 0) "وجود ${snapshot.gapCount} گپ زمانی در تاریخچه کندل‌ها" else null,
            priceGapDetected = gapDetected,
            shallowSourceRiskFa = if (symbolSpec.secondarySourceName == null) "عدم وجود منبع دوم برای راستی‌آزمایی هم‌زمان قیمت" else null,
            scheduledEventWarningFa = if (symbolSpec.marketType == MarketType.FOREX) "نرخ مرجع روزانه ECB ممکن است نوسانات ساعتی اخبار اقتصادی را منعکس نکند" else null
        )
        return volumeAnalysis to condition
    }

    fun analyzeSupplementalTools(
        candles: List<Candle>,
        trend: TrendAnalysis,
        indicators: IndicatorSnapshot
    ): SupplementalToolsSnapshot {
        val recent = candles.takeLast(50)
        val fib = if (recent.size >= 20) {
            val anchorLow = recent.minOf { it.low }
            val anchorHigh = recent.maxOf { it.high }
            val range = anchorHigh - anchorLow
            if (range > 0) {
                val isBull = trend.mediumTrend != TrendDirection.BEARISH
                FibonacciLevels(
                    anchorLow = anchorLow,
                    anchorHigh = anchorHigh,
                    direction = if (isBull) TrendDirection.BULLISH else TrendDirection.BEARISH,
                    level382 = if (isBull) anchorHigh - 0.382 * range else anchorLow + 0.382 * range,
                    level500 = if (isBull) anchorHigh - 0.500 * range else anchorLow + 0.500 * range,
                    level618 = if (isBull) anchorHigh - 0.618 * range else anchorLow + 0.618 * range
                )
            } else null
        } else null

        val lastClose = candles.lastOrNull()?.close ?: 0.0
        val atrPct = if (indicators.atr14 != null && lastClose > 0) (indicators.atr14 / lastClose) * 100.0 else null

        val returns = recent.zipWithNext { a, b -> (b.close - a.close) / a.close }
        val zScore = if (returns.size >= 10) {
            val mean = returns.average()
            val std = sqrt(returns.sumOf { (it - mean).pow(2) } / returns.size)
            if (std > 1e-9) (returns.last() - mean) / std else 0.0
        } else null

        return SupplementalToolsSnapshot(
            fibonacci = fib,
            atrVolatilityPct = atrPct,
            returnZScore = zScore,
            chartPatternHintFa = null,
            elliottWaveNoteFa = "شمارش امواج الیوت بدون تأیید چنددرجه‌ای قطعی نیست و به‌عنوان سناریوی جایگزین با عدم‌قطعیت بالا در نظر گرفته می‌شود.",
            wyckoffRuleNoteFa = "فاز وایکوف تنها با شکست معتبر ساختار و جهش حجم نسبی بالای ۱.۵x استنادپذیر است.",
            profileAvailabilityNoteFa = "Volume Profile / Market Profile دقیق نیازمند داده تیک-به‌-تیک است و روی OHLCV عمومی تقریب زده نمی‌شود."
        )
    }

    fun evaluateMultiTimeframe(
        primaryTf: Timeframe,
        primaryTrend: TrendDirection,
        higherTfSnapshot: Pair<Timeframe, TrendDirection>?,
        lowerTfSnapshot: Pair<Timeframe, TrendDirection>?,
        hasUnclosedCandle: Boolean
    ): MultiTimeframeReport {
        val directions = linkedMapOf<String, TrendDirection>()
        val confirmatory = mutableListOf<Timeframe>()
        val conflicts = mutableListOf<String>()

        higherTfSnapshot?.let { (tf, dir) ->
            directions[tf.labelFa] = dir
            confirmatory.add(tf)
            if (primaryTrend != TrendDirection.NEUTRAL && dir != TrendDirection.NEUTRAL && dir != primaryTrend) {
                conflicts.add("تعارض با تایم‌فریم بالاتر (${tf.labelFa}: ${dir.labelFa} در برابر ${primaryTf.labelFa}: ${primaryTrend.labelFa})")
            }
        }
        directions[primaryTf.labelFa] = primaryTrend
        lowerTfSnapshot?.let { (tf, dir) ->
            directions[tf.labelFa] = dir
            confirmatory.add(tf)
            if (primaryTrend != TrendDirection.NEUTRAL && dir != TrendDirection.NEUTRAL && dir != primaryTrend) {
                conflicts.add("سیگنال کوتاه‌مدت (${tf.labelFa}) خلاف جهت روند اصلی (${primaryTf.labelFa}) است")
            }
        }

        val counterTrendWarning = if (higherTfSnapshot != null &&
            primaryTrend != TrendDirection.NEUTRAL &&
            higherTfSnapshot.second != TrendDirection.NEUTRAL &&
            primaryTrend != higherTfSnapshot.second
        ) {
            "هشدار: جهت فعلی تایم‌فریم اصلی (${primaryTf.labelFa}) خلاف روند کلان (${higherTfSnapshot.first.labelFa}) است."
        } else null

        return MultiTimeframeReport(
            primaryTimeframe = primaryTf,
            confirmatoryTimeframes = confirmatory,
            timingTimeframe = lowerTfSnapshot?.first,
            primaryDirection = primaryTrend,
            timeframeDirections = directions,
            conflicts = conflicts,
            counterTrendWarningFa = counterTrendWarning,
            provisionalUnclosedExcluded = hasUnclosedCandle
        )
    }

    fun generateSignalReport(
        symbolSpec: SymbolSpec,
        primarySnapshot: MarketDataSnapshot,
        higherTfSnapshot: MarketDataSnapshot?,
        lowerTfSnapshot: MarketDataSnapshot?,
        settings: AtlasUserSettings,
        weights: EvidenceQualityWeights = EvidenceQualityWeights(),
        historicalSampleStats: ProbabilityAssessment? = null,
        nowEpochMs: Long = System.currentTimeMillis()
    ): SignalReport {
        val closedCandles = primarySnapshot.candles.filter { it.isClosed }
        val indicators = TechnicalIndicators.snapshot(closedCandles, symbolSpec.marketType)
        val trend = analyzeTrend(closedCandles, indicators)
        val structure = MarketStructureAndPriceActionEngine.analyzeStructure(closedCandles)
        val zones = MarketStructureAndPriceActionEngine.identifyPriceZones(closedCandles, structure.swingPoints, indicators.atr14)
        val patterns = MarketStructureAndPriceActionEngine.detectCandlePatterns(closedCandles, zones)
        val (volumeAnalysis, condition) = analyzeVolumeAndCondition(closedCandles, symbolSpec, indicators, primarySnapshot)
        val supplemental = analyzeSupplementalTools(closedCandles, trend, indicators)

        val higherDir = higherTfSnapshot?.candles?.filter { it.isClosed }?.takeIf { it.size >= 20 }?.let { hc ->
            analyzeTrend(hc, TechnicalIndicators.snapshot(hc, symbolSpec.marketType)).mediumTrend
        }
        val lowerDir = lowerTfSnapshot?.candles?.filter { it.isClosed }?.takeIf { it.size >= 20 }?.let { lc ->
            analyzeTrend(lc, TechnicalIndicators.snapshot(lc, symbolSpec.marketType)).mediumTrend
        }
        val mtfReport = evaluateMultiTimeframe(
            primaryTf = primarySnapshot.timeframe,
            primaryTrend = trend.mediumTrend,
            higherTfSnapshot = higherTfSnapshot?.let { if (higherDir != null) it.timeframe to higherDir else null },
            lowerTfSnapshot = lowerTfSnapshot?.let { if (lowerDir != null) it.timeframe to lowerDir else null },
            hasUnclosedCandle = primarySnapshot.candles.any { !it.isClosed }
        )

        // Determine candidate scenario direction from non-correlated primary structure + trend
        val candidateDirection = when {
            structure.structureDirection == TrendDirection.BULLISH && trend.mediumTrend == TrendDirection.BULLISH -> TrendDirection.BULLISH
            structure.structureDirection == TrendDirection.BEARISH && trend.mediumTrend == TrendDirection.BEARISH -> TrendDirection.BEARISH
            structure.lastEvent?.confirmedByCandleClose == true && trend.mediumTrend == structure.lastEvent.direction -> structure.lastEvent.direction
            else -> TrendDirection.NEUTRAL
        }

        // Collect correlated-grouped Evidence (never double-count momentum oscillators!)
        val supporting = mutableListOf<EvidenceItem>()
        val opposing = mutableListOf<EvidenceItem>()
        val unavailable = mutableListOf<EvidenceItem>()

        // 1. Structure & Trend Group
        if (candidateDirection != TrendDirection.NEUTRAL) {
            if (structure.structureDirection == candidateDirection) {
                supporting.add(
                    EvidenceItem(
                        id = "struct_dir",
                        titleFa = "هم‌جهتی ساختار سقف‌ها و کف‌ها (${structure.structureDirection.labelFa})",
                        group = CorrelationGroup.TREND_STRUCTURE,
                        polarity = EvidencePolarity.SUPPORTING,
                        detailFa = structure.summaryFa
                    )
                )
            } else if (structure.structureDirection != TrendDirection.NEUTRAL) {
                opposing.add(
                    EvidenceItem(
                        id = "struct_opp",
                        titleFa = "تعارض ساختار بازار با جهت کاندید",
                        group = CorrelationGroup.TREND_STRUCTURE,
                        polarity = EvidencePolarity.OPPOSING,
                        detailFa = structure.summaryFa
                    )
                )
            }
        }

        // 2. Multi-timeframe Group
        if (higherDir != null && candidateDirection != TrendDirection.NEUTRAL) {
            if (higherDir == candidateDirection) {
                supporting.add(
                    EvidenceItem(
                        id = "mtf_align",
                        titleFa = "هم‌جهتی با تایم‌فریم بالاتر (${higherTfSnapshot.timeframe.labelFa})",
                        group = CorrelationGroup.MULTI_TIMEFRAME,
                        polarity = EvidencePolarity.SUPPORTING,
                        detailFa = "روند تایم‌فریم کلان نیز ${higherDir.labelFa} است."
                    )
                )
            } else if (higherDir != TrendDirection.NEUTRAL) {
                opposing.add(
                    EvidenceItem(
                        id = "mtf_conflict",
                        titleFa = "خلاف روند تایم‌فریم بالاتر (${higherTfSnapshot.timeframe.labelFa})",
                        group = CorrelationGroup.MULTI_TIMEFRAME,
                        polarity = EvidencePolarity.OPPOSING,
                        detailFa = "تایم‌فریم بالاتر جهت ${higherDir.labelFa} دارد و ریسک برگشت را افزایش می‌دهد."
                    )
                )
            }
        } else {
            unavailable.add(
                EvidenceItem(
                    id = "mtf_missing",
                    titleFa = "تایم‌فریم بالاتر در دسترس نیست",
                    group = CorrelationGroup.MULTI_TIMEFRAME,
                    polarity = EvidencePolarity.UNAVAILABLE,
                    detailFa = "تأیید چندتایم‌فریمی کامل با تایم‌فریم کلان انجام نشد."
                )
            )
        }

        // 3. Momentum Oscillators (ONE consolidated non-double-counted evidence group!)
        val rsi = indicators.rsi14
        val stochK = indicators.stochK
        val macdHist = indicators.macdHistogram
        if (rsi != null && candidateDirection != TrendDirection.NEUTRAL) {
            val momentumBull = (rsi in 48.0..68.0) && (macdHist == null || macdHist > 0)
            val momentumBear = (rsi in 32.0..52.0) && (macdHist == null || macdHist < 0)
            val overbought = rsi > 72.0 && (stochK == null || stochK > 80.0)
            val oversold = rsi < 28.0 && (stochK == null || stochK < 20.0)

            when {
                candidateDirection == TrendDirection.BULLISH && momentumBull && !overbought ->
                    supporting.add(
                        EvidenceItem(
                            id = "mom_group",
                            titleFa = "تأیید یکپارچه مومنتوم (RSI=${"%.1f".format(rsi)})",
                            group = CorrelationGroup.MOMENTUM_OSCILLATORS,
                            polarity = EvidencePolarity.SUPPORTING,
                            detailFa = "مومنتوم بدون اشباع خرید با جهت صعودی هم‌خوان است (اندیکاتورهای هم‌بسته یک شاهد محسوب شده‌اند)."
                        )
                    )
                candidateDirection == TrendDirection.BEARISH && momentumBear && !oversold ->
                    supporting.add(
                        EvidenceItem(
                            id = "mom_group",
                            titleFa = "تأیید یکپارچه مومنتوم (RSI=${"%.1f".format(rsi)})",
                            group = CorrelationGroup.MOMENTUM_OSCILLATORS,
                            polarity = EvidencePolarity.SUPPORTING,
                            detailFa = "مومنتوم بدون اشباع فروش با جهت نزولی هم‌خوان است."
                        )
                    )
                (candidateDirection == TrendDirection.BULLISH && overbought) ||
                    (candidateDirection == TrendDirection.BEARISH && oversold) ->
                    opposing.add(
                        EvidenceItem(
                            id = "mom_extreme",
                            titleFa = "هشدار اشباع مومنتوم (RSI=${"%.1f".format(rsi)})",
                            group = CorrelationGroup.MOMENTUM_OSCILLATORS,
                            polarity = EvidencePolarity.OPPOSING,
                            detailFa = "اسیلاتورها در محدوده اشباع هستند و ریسک اصلاح بالا است."
                        )
                    )
            }
        }

        // 4. Price Action & Zone Group
        val confirmedPattern = patterns.firstOrNull { it.confirmedByNextCandle && it.direction == candidateDirection }
        val opposingPattern = patterns.firstOrNull { it.confirmedByNextCandle && candidateDirection != TrendDirection.NEUTRAL && it.direction != candidateDirection }
        if (confirmedPattern != null) {
            supporting.add(
                EvidenceItem(
                    id = "pa_confirm",
                    titleFa = "الگوی تأییدشده ${confirmedPattern.nameFa}",
                    group = CorrelationGroup.PRICE_ACTION_ZONE,
                    polarity = EvidencePolarity.SUPPORTING,
                    detailFa = "نسبت بدنه ${"%.2f".format(confirmedPattern.bodyToWickRatio)} و تأییدشده توسط کندل بعدی."
                )
            )
        }
        if (opposingPattern != null) {
            opposing.add(
                EvidenceItem(
                    id = "pa_opp",
                    titleFa = "الگوی کندلی مخالف (${opposingPattern.nameFa})",
                    group = CorrelationGroup.PRICE_ACTION_ZONE,
                    polarity = EvidencePolarity.OPPOSING,
                    detailFa = "شواهد پرایس‌اکشن خلاف سناریو مشاهده شد."
                )
            )
        }

        // 5. Volume Group
        if (!volumeAnalysis.isVolumeReliable) {
            unavailable.add(
                EvidenceItem(
                    id = "vol_unavail",
                    titleFa = "تحلیل حجم و VWAP در دسترس نیست",
                    group = CorrelationGroup.VOLUME_FLOW,
                    polarity = EvidencePolarity.UNAVAILABLE,
                    detailFa = volumeAnalysis.limitationNoteFa
                )
            )
        } else {
            val rel = volumeAnalysis.relativeVolumeRatio ?: 1.0
            if (rel >= 1.1 && volumeAnalysis.priceVolumeDivergenceFa == null) {
                supporting.add(
                    EvidenceItem(
                        id = "vol_support",
                        titleFa = "حجم نسبی مناسب (${"%.2f".format(rel)}x)",
                        group = CorrelationGroup.VOLUME_FLOW,
                        polarity = EvidencePolarity.SUPPORTING,
                        detailFa = volumeAnalysis.limitationNoteFa
                    )
                )
            } else if (volumeAnalysis.priceVolumeDivergenceFa != null) {
                opposing.add(
                    EvidenceItem(
                        id = "vol_div",
                        titleFa = "واگرایی یا ضعف حجم",
                        group = CorrelationGroup.VOLUME_FLOW,
                        polarity = EvidencePolarity.OPPOSING,
                        detailFa = volumeAnalysis.priceVolumeDivergenceFa
                    )
                )
            }
        }

        // 6. Cross-source check
        val deviation = primarySnapshot.crossSourceDeviationPct
        if (deviation != null && deviation > settings.maxCrossSourceDeviationPct) {
            opposing.add(
                EvidenceItem(
                    id = "data_div",
                    titleFa = "اختلاف قیمت غیرعادی میان منابع (${"%.2f".format(deviation)}٪)",
                    group = CorrelationGroup.DATA_INTEGRITY,
                    polarity = EvidencePolarity.OPPOSING,
                    detailFa = "اختلاف از سقف مجاز (${settings.maxCrossSourceDeviationPct}٪) بیشتر است."
                )
            )
        }

        // Calculate hypothetical Entry / Invalidation / SL / Targets & R:R
        val lastPrice = closedCandles.lastOrNull()?.close
        val atr = indicators.atr14 ?: (lastPrice?.times(0.01))
        var entryLow: Double? = null
        var entryHigh: Double? = null
        var invalidation: Double? = null
        var stopLoss: Double? = null
        var target1: Double? = null
        var target2: Double? = null
        var rrRatio: Double? = null

        if (lastPrice != null && atr != null && atr > 0 && candidateDirection != TrendDirection.NEUTRAL) {
            if (candidateDirection == TrendDirection.BULLISH) {
                entryLow = lastPrice - atr * 0.25
                entryHigh = lastPrice + atr * 0.15
                val demandFloor = zones.filter { it.highPrice < lastPrice }.maxOfOrNull { it.lowPrice }
                invalidation = min(lastPrice - atr * 1.4, demandFloor ?: (lastPrice - atr * 1.4))
                stopLoss = invalidation - atr * 0.15
                val risk = (lastPrice - stopLoss).coerceAtLeast(atr * 0.5)
                target1 = lastPrice + risk * 1.8
                target2 = lastPrice + risk * 2.6
                rrRatio = (target1 - lastPrice) / risk
            } else {
                entryLow = lastPrice - atr * 0.15
                entryHigh = lastPrice + atr * 0.25
                val supplyCeiling = zones.filter { it.lowPrice > lastPrice }.minOfOrNull { it.highPrice }
                invalidation = max(lastPrice + atr * 1.4, supplyCeiling ?: (lastPrice + atr * 1.4))
                stopLoss = invalidation + atr * 0.15
                val risk = (stopLoss - lastPrice).coerceAtLeast(atr * 0.5)
                target1 = lastPrice - risk * 1.8
                target2 = lastPrice - risk * 2.6
                rrRatio = (lastPrice - target1) / risk
            }
        }

        // Compute Quality Breakdown (0..100, strictly separated from probability!)
        val freshnessScore = when (primarySnapshot.freshnessStatus) {
            DataFreshnessStatus.LIVE -> 100
            DataFreshnessStatus.DELAYED -> 65
            DataFreshnessStatus.STALE -> 20
            DataFreshnessStatus.SOURCE_OFFLINE, DataFreshnessStatus.UNAVAILABLE -> 0
        }
        val structureScore = when {
            candidateDirection == TrendDirection.NEUTRAL -> 20
            structure.lastEvent?.confirmedByCandleClose == true && structure.structureDirection == candidateDirection -> 90
            structure.structureDirection == candidateDirection -> 75
            else -> 40
        }
        val mtfScore = when {
            mtfReport.conflicts.isNotEmpty() -> 25
            higherDir != null && higherDir == candidateDirection -> 90
            else -> 50
        }
        val zoneScore = if (invalidation != null && zones.isNotEmpty()) 75 else 30
        val volMomScore = when {
            supporting.any { it.group == CorrelationGroup.MOMENTUM_OSCILLATORS } &&
                supporting.any { it.group == CorrelationGroup.VOLUME_FLOW } -> 85
            supporting.any { it.group == CorrelationGroup.MOMENTUM_OSCILLATORS } -> 65
            else -> 40
        }
        val histScore = if (historicalSampleStats?.isComputable == true) 75 else 45
        val costLiqScore = if (condition.regime == MarketRegime.ILLIQUID_OR_UNRELIABLE || condition.abnormalVolatility) 25 else 80
        val opposingPenalty = (opposing.size * 12).coerceAtMost(40)

        val weightedRaw = (
            freshnessScore * weights.dataFreshnessWeight +
                structureScore * weights.structureAlignmentWeight +
                mtfScore * weights.mtfAlignmentWeight +
                zoneScore * weights.zoneAndInvalidationWeight +
                volMomScore * weights.volumeMomentumWeight +
                histScore * weights.historicalQualityWeight +
                costLiqScore * weights.costLiquidityWeight
            ) - opposingPenalty
        val totalQuality = weightedRaw.toInt().coerceIn(0, 100)

        val qualityBreakdown = EvidenceQualityBreakdown(
            dataFreshnessScore = freshnessScore,
            structureAlignmentScore = structureScore,
            mtfAlignmentScore = mtfScore,
            zoneAndInvalidationScore = zoneScore,
            volumeMomentumScore = volMomScore,
            historicalStatScore = histScore,
            opposingPenalty = opposingPenalty,
            costLiquidityScore = costLiqScore,
            totalScore0To100 = totalQuality,
            weightsVersion = weights.version,
            limitationExplanationFa = "امتیاز کیفیت شواهد ($totalQuality از ۱۰۰) میزان هم‌خوانی و پاکیزگی داده‌های فعلی را نشان می‌دهد و به‌هیچ‌وجه به معنای احتمال موفقیت $totalQuality٪ نیست."
        )

        // 10 Mandatory Decision Gates (Section 7)
        val distinctSupportGroups = supporting.map { it.group }.toSet().size
        val roundTripCostPct = ((settings.feeBpsPerSide * 2) + settings.spreadBps + settings.slippageBps) / 100.0
        val expectedMovePct = if (lastPrice != null && target1 != null) abs(target1 - lastPrice) / lastPrice * 100.0 else 0.0

        val gates = listOf(
            GateCheckResult(
                gateNameFa = "۱. کیفیت، کامل‌بودن و تازگی داده",
                passed = closedCandles.size >= primarySnapshot.timeframe.minClosedCandles &&
                    (primarySnapshot.freshnessStatus == DataFreshnessStatus.LIVE || primarySnapshot.freshnessStatus == DataFreshnessStatus.DELAYED),
                reasonFa = when {
                    primarySnapshot.freshnessStatus == DataFreshnessStatus.STALE -> "داده قدیمی است و برای سیگنال جدید معتبر نیست."
                    primarySnapshot.freshnessStatus == DataFreshnessStatus.SOURCE_OFFLINE -> "منبع قطع است و داده کش آفلاین برای صدور سیگنال استفاده نمی‌شود."
                    primarySnapshot.freshnessStatus == DataFreshnessStatus.UNAVAILABLE -> "داده معتبر در دسترس نیست."
                    closedCandles.size < primarySnapshot.timeframe.minClosedCandles -> "تعداد کندل بسته (${closedCandles.size}) کمتر از حداقل (${primarySnapshot.timeframe.minClosedCandles}) است."
                    else -> "تعداد ${closedCandles.size} کندل بسته با وضعیت ${primarySnapshot.freshnessStatus.labelFa} تأیید شد."
                }
            ),
            GateCheckResult(
                gateNameFa = "۲. عدم اختلاف غیرعادی میان منابع",
                passed = deviation == null || deviation <= settings.maxCrossSourceDeviationPct,
                reasonFa = if (deviation != null && deviation > settings.maxCrossSourceDeviationPct) {
                    "اختلاف ${"%.2f".format(deviation)}٪ بین منابع بیشتر از آستانه مجاز است."
                } else {
                    "تفاوت غیرعادی بین منابع مشاهده نشد."
                }
            ),
            GateCheckResult(
                gateNameFa = "۳. وضعیت قابل‌تحلیل بازار",
                passed = condition.regime != MarketRegime.ILLIQUID_OR_UNRELIABLE && !condition.abnormalVolatility,
                reasonFa = if (condition.abnormalVolatility) "نوسان غیرعادی (بیش از ۲.۲ برابر ATR میانه) شناسایی شد." else "وضعیت بازار: ${condition.regime.labelFa}."
            ),
            GateCheckResult(
                gateNameFa = "۴. نقدشوندگی و هزینه‌های تخمینی قابل‌قبول",
                passed = expectedMovePct > roundTripCostPct * 3.0,
                reasonFa = "حاشیه حرکت فرضی (${"%.2f".format(expectedMovePct)}٪) در برابر هزینه تخمینی (${"%.2f".format(roundTripCostPct)}٪)."
            ),
            GateCheckResult(
                gateNameFa = "۵. وجود حداقل ۲ گروه شاهد مستقل غیرتکراری",
                passed = candidateDirection != TrendDirection.NEUTRAL && distinctSupportGroups >= 2,
                reasonFa = "تعداد گروه‌های مستقل موافق: $distinctSupportGroups (روند/ساختار، مومنتوم تجمیعی، پرایس‌اکشن، حجم، MTF)."
            ),
            GateCheckResult(
                gateNameFa = "۶. وزن شواهد مخالف و تعارض تایم‌فریم‌ها",
                passed = opposing.size <= 1 && mtfReport.conflicts.isEmpty(),
                reasonFa = if (mtfReport.conflicts.isNotEmpty()) mtfReport.conflicts.first() else "تعداد شواهد مخالف: ${opposing.size}."
            ),
            GateCheckResult(
                gateNameFa = "۷. مشخص‌بودن نقطه ابطال فرضیه",
                passed = invalidation != null && stopLoss != null,
                reasonFa = if (invalidation != null) "نقطه ابطال مشخص شد." else "نقطه ابطال تحلیلی قابل‌تعریف نیست."
            ),
            GateCheckResult(
                gateNameFa = "۸. منطقی‌بودن نسبت ریسک به بازده فرضی",
                passed = rrRatio != null && rrRatio >= 1.5,
                reasonFa = if (rrRatio != null) "نسبت محاسبه‌شده: ۱ به ${"%.2f".format(rrRatio)}." else "R:R قابل محاسبه نیست."
            ),
            GateCheckResult(
                gateNameFa = "۹. رعایت حداقل امتیاز کیفیت شواهد",
                passed = totalQuality >= settings.minQualityScoreThreshold,
                reasonFa = "امتیاز کیفیت $totalQuality از ۱۰۰ (حداقل آستانه تنظیمات: ${settings.minQualityScoreThreshold})."
            ),
            GateCheckResult(
                gateNameFa = "۱۰. نبود ریسک داده‌ای یا گپ بحرانی",
                passed = !condition.priceGapDetected && primarySnapshot.gapCount <= 1,
                reasonFa = if (condition.priceGapDetected) "شکاف قیمتی شدید در کندل‌های اخیر مشاهده شد." else "گپ غیرعادی بحرانی وجود ندارد."
            )
        )

        val failedGates = gates.filter { !it.passed }
        val outputStatus = when {
            failedGates.isNotEmpty() -> SignalOutputStatus.NO_SIGNAL
            totalQuality >= 75 && primarySnapshot.freshnessStatus == DataFreshnessStatus.LIVE -> SignalOutputStatus.SIMULATION_OPPORTUNITY
            else -> SignalOutputStatus.EDUCATIONAL_SCENARIO
        }

        val probability = historicalSampleStats?.takeIf {
            it.isComputable && it.sampleCount >= 30
        } ?: ProbabilityAssessment(
            isComputable = false,
            calibratedWinRatePct = null,
            sampleCount = historicalSampleStats?.sampleCount ?: 0,
            testPeriodLabel = historicalSampleStats?.testPeriodLabel,
            confidenceIntervalLabel = null,
            calibrationMethod = null,
            displayTextFa = "احتمال موفقیت معتبر هنوز قابل محاسبه نیست."
        )

        val assumptions = listOf(
            "محاسبات صرفاً روی کندل‌های بسته‌شده انجام شده و کندل جاریِ باز در نتیجه قطعی دخالت داده نشده است.",
            "اندیکاتورهای مومنتوم هم‌بسته (RSI، Stochastic و MACD) به‌عنوان یک گروه شاهد واحد شمارش شده‌اند.",
            "خروجی فاقد هرگونه دستور معاملاتی واقعی بوده و صرفاً برای آموزش و شبیه‌سازی است."
        )

        val risks = buildList {
            mtfReport.counterTrendWarningFa?.let { add(it) }
            condition.shallowSourceRiskFa?.let { add(it) }
            condition.scheduledEventWarningFa?.let { add(it) }
            if (primarySnapshot.freshnessStatus == DataFreshnessStatus.DELAYED) {
                add("داده این نماد دارای تأخیر مرجع است و برای ورود لحظه‌ای مناسب نیست.")
            }
            add("در تحلیل بنیادی/اخبار، فید خبری تأییدشده لحظه‌ای متصل نیست؛ تحلیل بنیادی ناقص محسوب می‌شود.")
        }

        val validUntil = nowEpochMs + (primarySnapshot.timeframe.durationMs * 4)

        return SignalReport(
            signalId = "SIG-${symbolSpec.symbol}-${primarySnapshot.timeframe.code}-${UUID.randomUUID().toString().take(8)}",
            marketType = symbolSpec.marketType,
            symbol = symbolSpec.symbol,
            generatedAtEpochMs = nowEpochMs,
            dataStatus = primarySnapshot.freshnessStatus,
            dataSourcesLabel = listOfNotNull(symbolSpec.primarySourceName, symbolSpec.secondarySourceName).joinToString(" + "),
            lastDataUpdateEpochMs = primarySnapshot.lastUpdatedEpochMs ?: nowEpochMs,
            primaryTimeframe = primarySnapshot.timeframe,
            confirmatoryTimeframes = mtfReport.confirmatoryTimeframes,
            scenarioDirection = if (outputStatus == SignalOutputStatus.NO_SIGNAL) TrendDirection.NEUTRAL else candidateDirection,
            outputStatus = outputStatus,
            hypotheticalEntryLow = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else entryLow,
            hypotheticalEntryHigh = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else entryHigh,
            invalidationPrice = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else invalidation,
            hypotheticalStopLoss = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else stopLoss,
            hypotheticalTarget1 = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else target1,
            hypotheticalTarget2 = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else target2,
            riskToRewardRatio = if (outputStatus == SignalOutputStatus.NO_SIGNAL) null else rrRatio,
            supportingEvidence = supporting,
            opposingEvidence = opposing,
            unavailableMethods = unavailable,
            assumptionsFa = assumptions,
            rejectionOrNoSignalReasonsFa = failedGates.map { "${it.gateNameFa}: ${it.reasonFa}" },
            risksAndEventsFa = risks,
            qualityBreakdown = qualityBreakdown,
            probabilityAssessment = probability,
            validUntilEpochMs = validUntil,
            algorithmVersion = ALGORITHM_VERSION,
            gateChecks = gates,
            trendAnalysis = trend,
            structureAnalysis = structure,
            indicators = indicators,
            zones = zones,
            candlePatterns = patterns,
            volumeAnalysis = volumeAnalysis,
            marketCondition = condition,
            supplementalTools = supplemental,
            mtfReport = mtfReport
        )
    }
}
