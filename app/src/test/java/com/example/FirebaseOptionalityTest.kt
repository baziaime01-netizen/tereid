package com.example

import com.example.data.ai.AiExplanationState
import com.example.data.ai.AtlasAiExplainer
import com.example.data.catalog.MarketCatalog
import com.example.domain.engine.MultiTimeframeAndDecisionEngine
import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketDataSnapshot
import com.example.domain.model.MarketType
import com.example.domain.model.Timeframe
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class FirebaseOptionalityTest {

    @Test
    fun `ai explainer degrades cleanly when FirebaseApp is not initialized`() = runTest {
        val spec = MarketCatalog.findSymbol("BTCUSDT")!!
        val base = 1_700_000_000_000L
        val candles = (0 until 90).map { i ->
            val open = 1000.0 + i * 3.0
            val close = open + 1.5
            Candle(
                marketType = MarketType.CRYPTO,
                symbol = "BTCUSDT",
                open = open,
                high = close + 2.0,
                low = open - 2.0,
                close = close,
                volume = 500.0,
                timeframe = Timeframe.H4,
                openTimeEpochMs = base + i * Timeframe.H4.durationMs,
                closeTimeEpochMs = base + (i + 1) * Timeframe.H4.durationMs - 1,
                timezoneId = "UTC",
                fetchedAtEpochMs = base + 91 * Timeframe.H4.durationMs,
                sourceId = "test",
                sourceName = "Test",
                isClosed = true,
                isComplete = true,
                freshnessStatus = DataFreshnessStatus.LIVE,
                priceUnit = "USDT",
                quoteCurrency = "USDT"
            )
        }

        val snapshot = MarketDataSnapshot(
            symbolSpec = spec,
            timeframe = Timeframe.H4,
            candles = candles,
            rejectedCount = 0,
            gapCount = 0,
            freshnessStatus = DataFreshnessStatus.LIVE,
            crossSourceDeviationPct = 0.05,
            anomalyWarningFa = null,
            lastUpdatedEpochMs = candles.last().fetchedAtEpochMs,
            isFromCache = false,
            errorMessageFa = null
        )

        val report = MultiTimeframeAndDecisionEngine.generateSignalReport(
            symbolSpec = spec,
            primarySnapshot = snapshot,
            higherTfSnapshot = null,
            lowerTfSnapshot = null,
            settings = AtlasUserSettings()
        )

        val states = AtlasAiExplainer().explainReportStream(report).toList()
        assertTrue(states.first() is AiExplanationState.Loading)
        assertTrue(states.last() is AiExplanationState.Error)
    }
}
