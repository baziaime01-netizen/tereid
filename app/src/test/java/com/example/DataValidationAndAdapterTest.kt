package com.example

import com.example.data.catalog.MarketCatalog
import com.example.data.remote.BinancePublicAdapter
import com.example.data.remote.MarketHttpClient
import com.example.domain.engine.CandleValidator
import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketType
import com.example.domain.model.Timeframe
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataValidationAndAdapterTest {

    private fun sampleCandle(
        openTimeMs: Long,
        closeTimeMs: Long,
        open: Double = 100.0,
        high: Double = 105.0,
        low: Double = 98.0,
        close: Double = 103.0,
        timezoneId: String = "UTC",
        isComplete: Boolean = true
    ) = Candle(
        marketType = MarketType.CRYPTO,
        symbol = "BTCUSDT",
        open = open,
        high = high,
        low = low,
        close = close,
        volume = 10.0,
        timeframe = Timeframe.H1,
        openTimeEpochMs = openTimeMs,
        closeTimeEpochMs = closeTimeMs,
        timezoneId = timezoneId,
        fetchedAtEpochMs = closeTimeMs + 1000L,
        sourceId = "test",
        sourceName = "Test",
        isClosed = true,
        isComplete = isComplete,
        freshnessStatus = DataFreshnessStatus.LIVE,
        priceUnit = "USDT",
        quoteCurrency = "USDT"
    )

    @Test
    fun `validator rejects corrupted duplicates invalid timezone and separates unclosed candle`() {
        val h1 = Timeframe.H1.durationMs
        val t0 = 1_700_000_000_000L
        val now = t0 + h1 * 2 + 5_000L // Candle 2 is still open

        val raw = listOf(
            sampleCandle(t0, t0 + h1 - 1), // valid closed 0
            sampleCandle(t0, t0 + h1 - 1), // duplicate openTime -> rejected
            sampleCandle(t0 + h1, t0 + 2 * h1 - 1, high = 90.0, low = 95.0), // high < low -> rejected
            sampleCandle(t0 + h1, t0 + 2 * h1 - 1, timezoneId = "Invalid/Zone"), // invalid tz -> rejected
            sampleCandle(t0 + h1, t0 + 2 * h1 - 1), // valid closed 1
            sampleCandle(t0 + 2 * h1, t0 + 3 * h1 - 1) // valid unclosed 2
        )

        val outcome = CandleValidator.validateAndSanitize(raw, Timeframe.H1, now)
        assertEquals(2, outcome.validClosedCandles.size)
        assertNotNull(outcome.latestUnclosedCandle)
        assertEquals(3, outcome.rejectedCount)
        assertEquals(DataFreshnessStatus.LIVE, outcome.freshnessStatus)
    }

    @Test
    fun `validator marks stale data and offline cache strictly`() {
        val h1 = Timeframe.H1.durationMs
        val t0 = 1_700_000_000_000L
        val candles = listOf(sampleCandle(t0, t0 + h1 - 1))

        val staleOut = CandleValidator.validateAndSanitize(
            candles, Timeframe.H1, nowEpochMs = t0 + h1 * 10
        )
        assertEquals(DataFreshnessStatus.STALE, staleOut.freshnessStatus)

        val offlineOut = CandleValidator.validateAndSanitize(
            candles, Timeframe.H1, nowEpochMs = t0 + h1 + 1000L, isFromOfflineCache = true
        )
        assertEquals(DataFreshnessStatus.SOURCE_OFFLINE, offlineOut.freshnessStatus)
    }

    @Test
    fun `cross source price discrepancy detects deviation percentage`() {
        val dev = CandleValidator.calculateCrossSourceDeviationPct(100_000.0, 102_500.0)
        assertNotNull(dev)
        assertEquals(2.5, dev!!, 0.001)
    }

    @Test
    fun `binance adapter fails over to mirror on primary HTTP error and handles invalid response`() = runTest {
        val primaryServer = MockWebServer()
        val mirrorServer = MockWebServer()
        primaryServer.enqueue(MockResponse().setResponseCode(451))
        mirrorServer.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """[[1700000000000,"60000.0","60500.0","59800.0","60200.0","120.5",1700003599999]]"""
            )
        )
        primaryServer.start()
        mirrorServer.start()

        try {
            val httpClient = MarketHttpClient(minHostSpacingMs = 0L, allowCleartextForLocalTest = true)
            val adapter = BinancePublicAdapter(
                httpClient = httpClient,
                primaryBaseUrl = primaryServer.url("").toString().trimEnd('/'),
                mirrorBaseUrl = mirrorServer.url("").toString().trimEnd('/')
            )
            val spec = MarketCatalog.findSymbol("BTCUSDT")!!
            val res = adapter.fetchCandles(spec, Timeframe.H1, limit = 50, nowEpochMs = 1700004000000L)
            assertTrue(res.exceptionOrNull()?.stackTraceToString() ?: "", res.isSuccess)
            assertEquals(1, res.getOrThrow().candles.size)
            assertEquals(60200.0, res.getOrThrow().candles.first().close, 0.01)

            // Now test both servers failing -> must return failure cleanly (not fake data)
            primaryServer.enqueue(MockResponse().setResponseCode(500))
            mirrorServer.enqueue(MockResponse().setResponseCode(503))
            val failRes = adapter.fetchCandles(spec, Timeframe.H1, limit = 50)
            assertTrue(failRes.isFailure)
            assertNull(failRes.getOrNull())
        } finally {
            primaryServer.shutdown()
            mirrorServer.shutdown()
        }
    }
}
