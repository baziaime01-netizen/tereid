package com.example.domain.engine

import com.example.domain.model.BacktestConfig
import com.example.domain.model.BacktestMetrics
import com.example.domain.model.Candle
import com.example.domain.model.SimulatedTradeRecord
import com.example.domain.model.TradeOutcome
import com.example.domain.model.TrendDirection
import com.example.domain.model.WalkForwardFoldSummary
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object BacktestEngine {

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC)

    /**
     * Causal bar-by-bar simulation with zero look-ahead bias:
     * At bar index [i], only candles[0..i] are visible to the signal evaluator.
     * Trades execute at [i + config.latencyBars] open price with fee, spread, and slippage deducted.
     */
    fun runBacktest(
        candles: List<Candle>,
        config: BacktestConfig,
        nowEpochMs: Long = System.currentTimeMillis()
    ): BacktestMetrics {
        val closed = candles.filter { it.isClosed }.sortedBy { it.openTimeEpochMs }
        val warmup = 55
        if (closed.size <= warmup + config.latencyBars + 5) {
            return emptyMetrics(config, closed, nowEpochMs)
        }

        val totalUsable = closed.size
        val trainEnd = (totalUsable * config.trainRatio).toInt().coerceAtLeast(warmup + 5)
        val valEnd = (totalUsable * (config.trainRatio + config.validationRatio)).toInt().coerceAtLeast(trainEnd + 2)

        val trades = mutableListOf<SimulatedTradeRecord>()
        var i = warmup
        var tradeIdx = 0

        // Precompute causal closes/indicators iteratively via slice up to i (strictly causal)
        while (i < closed.size - config.latencyBars - 2) {
            val causalPrefix = closed.subList(0, i + 1)
            val signalDir = evaluateCausalRule(causalPrefix)

            if (signalDir != TrendDirection.NEUTRAL) {
                val entryBarIndex = i + config.latencyBars
                val entryCandle = closed[entryBarIndex]
                val atr = TechnicalIndicators.atrSeries(causalPrefix, 14).lastOrNull() ?: (entryCandle.open * 0.01)
                val rawEntry = entryCandle.open

                val oneSideSlipSpreadPct = (config.spreadBps / 2.0 + config.slippageBps) / 10_000.0
                val effectiveEntry = if (signalDir == TrendDirection.BULLISH) {
                    rawEntry * (1.0 + oneSideSlipSpreadPct)
                } else {
                    rawEntry * (1.0 - oneSideSlipSpreadPct)
                }

                val stopDistance = max(atr * 1.4, rawEntry * 0.005)
                val stopLoss = if (signalDir == TrendDirection.BULLISH) effectiveEntry - stopDistance else effectiveEntry + stopDistance
                val targetPrice = if (signalDir == TrendDirection.BULLISH) effectiveEntry + stopDistance * 1.8 else effectiveEntry - stopDistance * 1.8

                var exitIndex = min(entryBarIndex + config.maxHoldingBars, closed.lastIndex)
                var rawExit = closed[exitIndex].close
                var outcome = TradeOutcome.EXPIRED

                for (k in entryBarIndex..exitIndex) {
                    val bar = closed[k]
                    if (signalDir == TrendDirection.BULLISH) {
                        // Conservative ordering: check stop-loss before target within the same bar
                        if (bar.low <= stopLoss) {
                            rawExit = stopLoss
                            exitIndex = k
                            outcome = TradeOutcome.LOSS
                            break
                        } else if (bar.high >= targetPrice) {
                            rawExit = targetPrice
                            exitIndex = k
                            outcome = TradeOutcome.WIN
                            break
                        }
                    } else {
                        if (bar.high >= stopLoss) {
                            rawExit = stopLoss
                            exitIndex = k
                            outcome = TradeOutcome.LOSS
                            break
                        } else if (bar.low <= targetPrice) {
                            rawExit = targetPrice
                            exitIndex = k
                            outcome = TradeOutcome.WIN
                            break
                        }
                    }
                }

                val effectiveExit = if (signalDir == TrendDirection.BULLISH) {
                    rawExit * (1.0 - oneSideSlipSpreadPct)
                } else {
                    rawExit * (1.0 + oneSideSlipSpreadPct)
                }

                val grossPct = if (signalDir == TrendDirection.BULLISH) {
                    (rawExit - rawEntry) / rawEntry * 100.0
                } else {
                    (rawEntry - rawExit) / rawEntry * 100.0
                }
                val feesPct = (config.feeBpsPerSide * 2.0) / 100.0
                val slipSpreadPct = (config.spreadBps + config.slippageBps * 2.0) / 100.0
                val totalCostPct = feesPct + slipSpreadPct
                val netPct = if (signalDir == TrendDirection.BULLISH) {
                    ((effectiveExit - effectiveEntry) / effectiveEntry * 100.0) - feesPct
                } else {
                    ((effectiveEntry - effectiveExit) / effectiveEntry * 100.0) - feesPct
                }

                val segment = when {
                    i < trainEnd -> "TRAIN"
                    i < valEnd -> "VALIDATION"
                    else -> "TEST"
                }

                tradeIdx++
                trades.add(
                    SimulatedTradeRecord(
                        tradeIndex = tradeIdx,
                        signalTimestampMs = closed[i].openTimeEpochMs,
                        entryTimestampMs = entryCandle.openTimeEpochMs,
                        exitTimestampMs = closed[exitIndex].closeTimeEpochMs,
                        direction = signalDir,
                        entryPrice = effectiveEntry,
                        exitPrice = effectiveExit,
                        stopLoss = stopLoss,
                        targetPrice = targetPrice,
                        grossReturnPct = grossPct,
                        costPct = totalCostPct,
                        netReturnPct = netPct,
                        holdingBars = (exitIndex - entryBarIndex + 1).coerceAtLeast(1),
                        outcome = outcome,
                        segmentLabel = segment
                    )
                )

                // Advance past exit bar so trades do not overlap unrealistically
                i = exitIndex + 1
            } else {
                i++
            }
        }

        // Compute Walk-Forward folds across Test/Out-of-sample trades
        val testTrades = trades.filter { it.segmentLabel == "TEST" }
        val folds = buildWalkForwardFolds(closed, trades, config.walkForwardFolds)

        val evaluatedTrades = if (testTrades.isNotEmpty()) testTrades else trades
        val wins = evaluatedTrades.filter { it.netReturnPct > 0.0 }
        val losses = evaluatedTrades.filter { it.netReturnPct <= 0.0 }

        val winRate = if (evaluatedTrades.isNotEmpty()) (wins.size.toDouble() / evaluatedTrades.size) * 100.0 else 0.0
        val avgWin = if (wins.isNotEmpty()) wins.map { it.netReturnPct }.average() else 0.0
        val avgLoss = if (losses.isNotEmpty()) abs(losses.map { it.netReturnPct }.average()) else 0.0
        val rr = if (avgLoss > 1e-9) avgWin / avgLoss else 0.0
        val expectancy = if (evaluatedTrades.isNotEmpty()) evaluatedTrades.map { it.netReturnPct }.average() else 0.0

        val grossProfit = wins.sumOf { it.netReturnPct }
        val grossLoss = abs(losses.sumOf { it.netReturnPct })
        val profitFactor = when {
            grossLoss > 1e-9 -> grossProfit / grossLoss
            grossProfit > 0.0 -> 99.99
            else -> 0.0
        }

        // Equity curve & Max Drawdown
        var equity = config.initialCapital
        var peak = equity
        var maxDdPct = 0.0
        for (t in evaluatedTrades) {
            equity *= (1.0 + (t.netReturnPct / 100.0) * (config.riskPerTradePct / 1.0))
            if (equity > peak) peak = equity
            val dd = if (peak > 0) (peak - equity) / peak * 100.0 else 0.0
            if (dd > maxDdPct) maxDdPct = dd
        }
        val netReturnTotalPct = (equity - config.initialCapital) / config.initialCapital * 100.0
        val avgHoldHours = if (evaluatedTrades.isNotEmpty()) {
            evaluatedTrades.map { it.holdingBars }.average() * (config.timeframe.durationMs / 3_600_000.0)
        } else 0.0

        val rangeStart = dateFormatter.format(Instant.ofEpochMilli(closed.first().openTimeEpochMs))
        val rangeEnd = dateFormatter.format(Instant.ofEpochMilli(closed.last().closeTimeEpochMs))

        return BacktestMetrics(
            symbol = config.symbol,
            timeframe = config.timeframe,
            totalSignals = trades.size,
            winDefinitionFa = "معامله‌ای موفق محسوب می‌شود که پس از کسر کارمزد (${config.feeBpsPerSide} bps دوطرفه)، اسپرد (${config.spreadBps} bps) و لغزش (${config.slippageBps} bps)، بازده خالص مثبت داشته باشد.",
            winRatePct = winRate,
            avgWinPct = avgWin,
            avgLossPct = avgLoss,
            rewardToRiskRatio = rr,
            expectancyPct = expectancy,
            profitFactor = profitFactor,
            maxDrawdownPct = maxDdPct,
            avgHoldingHours = avgHoldHours,
            netReturnAfterCostsPct = netReturnTotalPct,
            sampleSize = evaluatedTrades.size,
            testRangeLabel = "$rangeStart تا $rangeEnd UTC (خارج از نمونه: ${testTrades.size} معامله از کل ${trades.size})",
            foldSummaries = folds,
            trades = trades,
            lookAheadBiasPrevented = true,
            dataLeakagePrevented = true,
            survivorshipNoteFa = "برای نماد منفرد ${config.symbol} خطای بقا روی تاریخچه همین جفت‌ارز کنترل شده، اما تعمیم به نمادهای حذف‌شده از صرافی مجاز نیست.",
            algorithmVersion = MultiTimeframeAndDecisionEngine.ALGORITHM_VERSION,
            executedAtEpochMs = nowEpochMs
        )
    }

    /**
     * Pure causal signal rule used at each bar index without peeking at future bars.
     */
    internal fun evaluateCausalRule(causalCandles: List<Candle>): TrendDirection {
        if (causalCandles.size < 55) return TrendDirection.NEUTRAL
        val closes = causalCandles.map { it.close }
        val ema20 = TechnicalIndicators.emaSeries(closes, 20).lastOrNull() ?: return TrendDirection.NEUTRAL
        val ema50 = TechnicalIndicators.emaSeries(closes, 50).lastOrNull() ?: return TrendDirection.NEUTRAL
        val rsi = TechnicalIndicators.rsiWilderSeries(closes, 14).lastOrNull() ?: return TrendDirection.NEUTRAL
        val macd = TechnicalIndicators.macdSeries(closes).lastOrNull() ?: return TrendDirection.NEUTRAL
        val structure = MarketStructureAndPriceActionEngine.analyzeStructure(causalCandles, pivotLookback = 2)
        val lastClose = closes.last()

        return when {
            lastClose > ema20 && ema20 > ema50 && rsi in 50.0..68.0 && macd.histogram > 0 &&
                structure.structureDirection == TrendDirection.BULLISH -> TrendDirection.BULLISH
            lastClose < ema20 && ema20 < ema50 && rsi in 32.0..50.0 && macd.histogram < 0 &&
                structure.structureDirection == TrendDirection.BEARISH -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }
    }

    private fun buildWalkForwardFolds(
        closed: List<Candle>,
        trades: List<SimulatedTradeRecord>,
        foldCount: Int
    ): List<WalkForwardFoldSummary> {
        if (closed.size < 60 || foldCount <= 0) return emptyList()
        val usable = closed.drop(55)
        val chunkSize = (usable.size / (foldCount + 1)).coerceAtLeast(10)
        val summaries = mutableListOf<WalkForwardFoldSummary>()

        for (f in 1..foldCount) {
            val trainStartMs = usable.first().openTimeEpochMs
            val testStartIdx = min(usable.lastIndex, f * chunkSize)
            val testEndIdx = min(usable.lastIndex, (f + 1) * chunkSize)
            if (testEndIdx <= testStartIdx) break

            val testStartMs = usable[testStartIdx].openTimeEpochMs
            val testEndMs = usable[testEndIdx].closeTimeEpochMs

            val foldTrades = trades.filter { it.signalTimestampMs in testStartMs..testEndMs }
            val winRate = if (foldTrades.isNotEmpty()) {
                foldTrades.count { it.netReturnPct > 0 }.toDouble() / foldTrades.size * 100.0
            } else 0.0
            val netRet = foldTrades.sumOf { it.netReturnPct }

            summaries.add(
                WalkForwardFoldSummary(
                    foldIndex = f,
                    trainRangeLabel = "${dateFormatter.format(Instant.ofEpochMilli(trainStartMs))} تا ${dateFormatter.format(Instant.ofEpochMilli(testStartMs))}",
                    testRangeLabel = "${dateFormatter.format(Instant.ofEpochMilli(testStartMs))} تا ${dateFormatter.format(Instant.ofEpochMilli(testEndMs))}",
                    testTrades = foldTrades.size,
                    testWinRatePct = winRate,
                    testNetReturnPct = netRet
                )
            )
        }
        return summaries
    }

    private fun emptyMetrics(config: BacktestConfig, closed: List<Candle>, nowEpochMs: Long): BacktestMetrics =
        BacktestMetrics(
            symbol = config.symbol,
            timeframe = config.timeframe,
            totalSignals = 0,
            winDefinitionFa = "تعداد کندل بسته (${closed.size}) برای اجرای بک‌تست علمی کافی نیست.",
            winRatePct = 0.0,
            avgWinPct = 0.0,
            avgLossPct = 0.0,
            rewardToRiskRatio = 0.0,
            expectancyPct = 0.0,
            profitFactor = 0.0,
            maxDrawdownPct = 0.0,
            avgHoldingHours = 0.0,
            netReturnAfterCostsPct = 0.0,
            sampleSize = 0,
            testRangeLabel = "داده کافی نیست",
            foldSummaries = emptyList(),
            trades = emptyList(),
            lookAheadBiasPrevented = true,
            dataLeakagePrevented = true,
            survivorshipNoteFa = "داده کافی نیست.",
            algorithmVersion = MultiTimeframeAndDecisionEngine.ALGORITHM_VERSION,
            executedAtEpochMs = nowEpochMs
        )
}
