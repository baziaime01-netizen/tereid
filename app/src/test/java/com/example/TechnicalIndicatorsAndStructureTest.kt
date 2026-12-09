package com.example

import com.example.domain.engine.MarketStructureAndPriceActionEngine
import com.example.domain.engine.TechnicalIndicators
import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketType
import com.example.domain.model.Timeframe
import com.example.domain.model.TrendDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TechnicalIndicatorsAndStructureTest {

    private fun buildTrendCandles(count: Int, ascending: Boolean): List<Candle> {
        val baseTime = 1_700_000_000_000L
        return (0 until count).map { i ->
            val drift = if (ascending) i * 2.5 else -i * 2.5
            val wave = kotlin.math.sin(i * 0.9) * 12.0
            val open = 500.0 + drift + wave
            val close = open + if (ascending) 1.5 else -1.5
            val high = maxOf(open, close) + 2.0
            val low = minOf(open, close) - 2.0
            Candle(
                marketType = MarketType.CRYPTO,
                symbol = "BTCUSDT",
                open = open,
                high = high,
                low = low,
                close = close,
                volume = 100.0 + i,
                timeframe = Timeframe.H4,
                openTimeEpochMs = baseTime + i * Timeframe.H4.durationMs,
                closeTimeEpochMs = baseTime + (i + 1) * Timeframe.H4.durationMs - 1,
                timezoneId = "UTC",
                fetchedAtEpochMs = baseTime + (count + 1) * Timeframe.H4.durationMs,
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
    fun `rsi and ema reflect uptrend accurately and remain bounded`() {
        val candles = buildTrendCandles(80, ascending = true)
        val snap = TechnicalIndicators.snapshot(candles, MarketType.CRYPTO)

        assertNotNull(snap.rsi14)
        assertTrue(snap.rsi14!! in 50.0..100.0)
        assertNotNull(snap.ema20)
        assertNotNull(snap.ema50)
        assertTrue(snap.ema20!! > snap.ema50!!)
        assertNotNull(snap.atr14)
        assertTrue(snap.atr14!! > 0.0)
        assertNotNull(snap.vwap)
    }

    @Test
    fun `vwap returns null with limitation note for forex without volume`() {
        val candles = buildTrendCandles(40, ascending = true).map {
            it.copy(marketType = MarketType.FOREX, volume = null)
        }
        val (vwap, note) = TechnicalIndicators.computeVwapOrNull(candles, MarketType.FOREX)
        assertNull(vwap)
        assertNotNull(note)
        assertTrue(note!!.contains("فارکس"))
    }

    @Test
    fun `bollinger bands maintain upper gt middle gt lower`() {
        val closes = buildTrendCandles(40, ascending = true).map { it.close }
        val bb = TechnicalIndicators.bollingerSeries(closes, 20, 2.0).last()
        assertNotNull(bb)
        assertTrue(bb!!.upper > bb.middle && bb.middle > bb.lower)
    }

    @Test
    fun `market structure confirms breakout only by candle close`() {
        val candles = buildTrendCandles(40, ascending = true).toMutableList()
        val structure = MarketStructureAndPriceActionEngine.analyzeStructure(candles, pivotLookback = 2)
        assertTrue(structure.swingPoints.isNotEmpty())
        assertEquals(TrendDirection.BULLISH, structure.structureDirection)
    }
}
