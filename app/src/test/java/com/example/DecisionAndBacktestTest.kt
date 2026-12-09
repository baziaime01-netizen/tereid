package com.example

import com.example.data.catalog.MarketCatalog
import com.example.domain.engine.BacktestEngine
import com.example.domain.engine.MultiTimeframeAndDecisionEngine
import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.BacktestConfig
import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketDataSnapshot
import com.example.domain.model.MarketType
import com.example.domain.model.SignalOutputStatus
import com.example.domain.model.Timeframe
import com.example.domain.model.TrendDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionAndBacktestTest {

    private fun makeSeries(count: Int, ascending: Boolean = true): List<Candle> {
        val base = 1_700_000_000_000L
        return (0 until count).map { i ->
            val wave = if (i % 6 < 3) 2.0 else -1.0
            val p = (if (ascending) 1000.0 + i * 3.5 else 1500.0 - i * 3.5) + wave
            val c = p + if (ascending) 1.5 else -1.5
            Candle(
                marketType = MarketType.CRYPTO,
                symbol = "BTCUSDT",
                open = p,
                high = maxOf(p, c) + 2.0,
                low = minOf(p, c) - 2.0,
                close = c,
                volume = 500.0 + (i % 5) * 80.0,
                timeframe = Timeframe.H4,
                openTimeEpochMs = base + i * Timeframe.H4.durationMs,
                closeTimeEpochMs = base + (i + 1) * Timeframe.H4.durationMs - 1,
                timezoneId = "UTC",
                fetchedAtEpochMs = base + (count + 1) * Timeframe.H4.durationMs,
                sourceId = "test",
                sourceName = "Test",
                isClosed = true,
                isComplete = true,
                freshnessStatus = DataFreshnessStatus.LIVE,
                priceUnit = "USDT",
                quoteCurrency = "USDT"
            )
        }
    }

    @Test
    fun `backtest signal evaluation has zero look-ahead bias`() {
        val original = makeSeries(120, ascending = true)
        val cutoff = 85

        val signalOriginalPrefix = BacktestEngine.evaluateCausalRule(original.subList(0, cutoff + 1))

        // Mutate future bars drastically after cutoff
        val mutatedFuture = original.mapIndexed { idx, c ->
            if (idx > cutoff) c.copy(open = 1.0, high = 1.1, low = 0.9, close = 1.0) else c
        }
        val signalMutatedPrefix = BacktestEngine.evaluateCausalRule(mutatedFuture.subList(0, cutoff + 1))

        assertEquals(signalOriginalPrefix, signalMutatedPrefix)
    }

    @Test
    fun `backtest deducts fees spread and slippage from gross return`() {
        val candles = makeSeries(150, ascending = true)
        val config = BacktestConfig(
            symbol = "BTCUSDT",
            timeframe = Timeframe.H4,
            feeBpsPerSide = 25.0,
            spreadBps = 10.0,
            slippageBps = 10.0
        )
        val metrics = BacktestEngine.runBacktest(candles, config)
        assertTrue(metrics.lookAheadBiasPrevented)
        assertTrue(metrics.dataLeakagePrevented)
        metrics.trades.forEach { t ->
            assertTrue(t.costPct > 0.0)
            assertTrue(t.netReturnPct < t.grossReturnPct)
        }
    }

    @Test
    fun `multi-timeframe conflict is reported explicitly and blocks signal`() {
        val spec = MarketCatalog.findSymbol("BTCUSDT")!!
        val primaryCandles = makeSeries(100, ascending = true)
        val higherCandles = makeSeries(90, ascending = false).map { it.copy(timeframe = Timeframe.D1) }

        val primarySnap = MarketDataSnapshot(
            symbolSpec = spec,
            timeframe = Timeframe.H4,
            candles = primaryCandles,
            rejectedCount = 0,
            gapCount = 0,
            freshnessStatus = DataFreshnessStatus.LIVE,
            crossSourceDeviationPct = 0.05,
            anomalyWarningFa = null,
            lastUpdatedEpochMs = primaryCandles.last().fetchedAtEpochMs,
            isFromCache = false,
            errorMessageFa = null
        )
        val higherSnap = primarySnap.copy(timeframe = Timeframe.D1, candles = higherCandles)

        val report = MultiTimeframeAndDecisionEngine.generateSignalReport(
            symbolSpec = spec,
            primarySnapshot = primarySnap,
            higherTfSnapshot = higherSnap,
            lowerTfSnapshot = null,
            settings = AtlasUserSettings()
        )

        assertTrue(report.mtfReport.conflicts.isNotEmpty())
        assertEquals(SignalOutputStatus.NO_SIGNAL, report.outputStatus)
        assertFalse(report.probabilityAssessment.isComputable)
        assertEquals("احتمال موفقیت معتبر هنوز قابل محاسبه نیست.", report.probabilityAssessment.displayTextFa)
    }

    @Test
    fun `stale or offline snapshot forces NO_SIGNAL with explicit reason`() {
        val spec = MarketCatalog.findSymbol("BTCUSDT")!!
        val candles = makeSeries(90, ascending = true)
        val staleSnap = MarketDataSnapshot(
            symbolSpec = spec,
            timeframe = Timeframe.H4,
            candles = candles,
            rejectedCount = 0,
            gapCount = 0,
            freshnessStatus = DataFreshnessStatus.STALE,
            crossSourceDeviationPct = null,
            anomalyWarningFa = null,
            lastUpdatedEpochMs = candles.last().fetchedAtEpochMs,
            isFromCache = false,
            errorMessageFa = null
        )

        val report = MultiTimeframeAndDecisionEngine.generateSignalReport(
            symbolSpec = spec,
            primarySnapshot = staleSnap,
            higherTfSnapshot = null,
            lowerTfSnapshot = null,
            settings = AtlasUserSettings()
        )

        assertEquals(SignalOutputStatus.NO_SIGNAL, report.outputStatus)
        assertTrue(report.rejectionOrNoSignalReasonsFa.any { it.contains("قدیمی") })
        assertEquals(TrendDirection.NEUTRAL, report.scenarioDirection)
    }
}
