package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.IndicatorSnapshot
import com.example.domain.model.MarketType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

data class MacdPoint(val macd: Double, val signal: Double, val histogram: Double)
data class BollingerPoint(val upper: Double, val middle: Double, val lower: Double)
data class StochasticPoint(val k: Double, val d: Double)

object TechnicalIndicators {

    fun smaSeries(values: List<Double>, period: Int): List<Double?> {
        if (period <= 0 || values.isEmpty()) return List(values.size) { null }
        val result = MutableList<Double?>(values.size) { null }
        var sum = 0.0
        for (i in values.indices) {
            sum += values[i]
            if (i >= period) sum -= values[i - period]
            if (i >= period - 1) result[i] = sum / period
        }
        return result
    }

    fun emaSeries(values: List<Double>, period: Int): List<Double?> {
        if (period <= 0 || values.size < period) return List(values.size) { null }
        val result = MutableList<Double?>(values.size) { null }
        val initialSma = values.subList(0, period).average()
        result[period - 1] = initialSma
        val k = 2.0 / (period + 1)
        var prev = initialSma
        for (i in period until values.size) {
            val current = values[i] * k + prev * (1.0 - k)
            result[i] = current
            prev = current
        }
        return result
    }

    fun rsiWilderSeries(closes: List<Double>, period: Int = 14): List<Double?> {
        if (period <= 0 || closes.size <= period) return List(closes.size) { null }
        val result = MutableList<Double?>(closes.size) { null }
        var gainSum = 0.0
        var lossSum = 0.0
        for (i in 1..period) {
            val diff = closes[i] - closes[i - 1]
            if (diff > 0) gainSum += diff else lossSum += abs(diff)
        }
        var avgGain = gainSum / period
        var avgLoss = lossSum / period
        result[period] = computeRsiValue(avgGain, avgLoss)

        for (i in (period + 1) until closes.size) {
            val diff = closes[i] - closes[i - 1]
            val gain = if (diff > 0) diff else 0.0
            val loss = if (diff < 0) abs(diff) else 0.0
            avgGain = ((avgGain * (period - 1)) + gain) / period
            avgLoss = ((avgLoss * (period - 1)) + loss) / period
            result[i] = computeRsiValue(avgGain, avgLoss)
        }
        return result
    }

    private fun computeRsiValue(avgGain: Double, avgLoss: Double): Double {
        if (avgLoss == 0.0) return if (avgGain == 0.0) 50.0 else 100.0
        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    fun macdSeries(
        closes: List<Double>,
        fastPeriod: Int = 12,
        slowPeriod: Int = 26,
        signalPeriod: Int = 9
    ): List<MacdPoint?> {
        if (closes.size < slowPeriod + signalPeriod) return List(closes.size) { null }
        val fastEma = emaSeries(closes, fastPeriod)
        val slowEma = emaSeries(closes, slowPeriod)
        val macdRaw = MutableList<Double?>(closes.size) { null }
        val validMacdValues = mutableListOf<Double>()
        val validIndices = mutableListOf<Int>()

        for (i in closes.indices) {
            val f = fastEma[i]
            val s = slowEma[i]
            if (f != null && s != null) {
                val m = f - s
                macdRaw[i] = m
                validMacdValues.add(m)
                validIndices.add(i)
            }
        }

        val signalSeries = emaSeries(validMacdValues, signalPeriod)
        val result = MutableList<MacdPoint?>(closes.size) { null }
        for (j in validIndices.indices) {
            val idx = validIndices[j]
            val sig = signalSeries[j]
            val m = macdRaw[idx]
            if (sig != null && m != null) {
                result[idx] = MacdPoint(macd = m, signal = sig, histogram = m - sig)
            }
        }
        return result
    }

    fun atrSeries(candles: List<Candle>, period: Int = 14): List<Double?> {
        if (period <= 0 || candles.size <= period) return List(candles.size) { null }
        val trs = DoubleArray(candles.size)
        trs[0] = candles[0].high - candles[0].low
        for (i in 1 until candles.size) {
            val h = candles[i].high
            val l = candles[i].low
            val prevClose = candles[i - 1].close
            trs[i] = max(h - l, max(abs(h - prevClose), abs(l - prevClose)))
        }

        val result = MutableList<Double?>(candles.size) { null }
        var atr = (1..period).sumOf { trs[it] } / period
        result[period] = atr
        for (i in (period + 1) until candles.size) {
            atr = ((atr * (period - 1)) + trs[i]) / period
            result[i] = atr
        }
        return result
    }

    fun bollingerSeries(
        closes: List<Double>,
        period: Int = 20,
        stdDevMultiplier: Double = 2.0
    ): List<BollingerPoint?> {
        if (period <= 1 || closes.size < period) return List(closes.size) { null }
        val sma = smaSeries(closes, period)
        val result = MutableList<BollingerPoint?>(closes.size) { null }
        for (i in (period - 1) until closes.size) {
            val mid = sma[i] ?: continue
            val window = closes.subList(i - period + 1, i + 1)
            val variance = window.sumOf { (it - mid).pow(2) } / period
            val std = sqrt(variance)
            result[i] = BollingerPoint(
                upper = mid + stdDevMultiplier * std,
                middle = mid,
                lower = mid - stdDevMultiplier * std
            )
        }
        return result
    }

    fun stochasticSeries(
        candles: List<Candle>,
        kPeriod: Int = 14,
        dPeriod: Int = 3
    ): List<StochasticPoint?> {
        if (candles.size < kPeriod + dPeriod) return List(candles.size) { null }
        val rawK = MutableList<Double?>(candles.size) { null }
        val validK = mutableListOf<Double>()
        val validIndices = mutableListOf<Int>()

        for (i in (kPeriod - 1) until candles.size) {
            val window = candles.subList(i - kPeriod + 1, i + 1)
            val lowest = window.minOf { it.low }
            val highest = window.maxOf { it.high }
            val range = highest - lowest
            val kVal = if (range == 0.0) 50.0 else ((candles[i].close - lowest) / range) * 100.0
            rawK[i] = kVal
            validK.add(kVal)
            validIndices.add(i)
        }

        val dValues = smaSeries(validK, dPeriod)
        val result = MutableList<StochasticPoint?>(candles.size) { null }
        for (j in validIndices.indices) {
            val idx = validIndices[j]
            val kVal = rawK[idx]
            val dVal = dValues[j]
            if (kVal != null && dVal != null) {
                result[idx] = StochasticPoint(k = kVal, d = dVal)
            }
        }
        return result
    }

    fun computeVwapOrNull(candles: List<Candle>, marketType: MarketType): Pair<Double?, String?> {
        if (marketType == MarketType.FOREX) {
            return null to "VWAP برای فارکس به‌دلیل نبود داده حجم متمرکز محاسبه نمی‌شود"
        }
        val recent = candles.takeLast(24)
        if (recent.isEmpty() || recent.any { it.volume == null || it.volume <= 0.0 }) {
            return null to "داده حجم برای محاسبه معتبر VWAP کافی نیست"
        }
        var pvSum = 0.0
        var vSum = 0.0
        for (c in recent) {
            val typical = (c.high + c.low + c.close) / 3.0
            val vol = c.volume ?: 0.0
            pvSum += typical * vol
            vSum += vol
        }
        return if (vSum > 0.0) {
            (pvSum / vSum) to "محاسبه‌شده روی ۲۴ کندل بسته اخیرِ همین منبع (حجم یک صرافی)"
        } else {
            null to "مجموع حجم صفر است"
        }
    }

    fun snapshot(candles: List<Candle>, marketType: MarketType): IndicatorSnapshot {
        val closes = candles.map { it.close }
        val rsi = rsiWilderSeries(closes, 14).lastOrNull()
        val macd = macdSeries(closes).lastOrNull()
        val ema20 = emaSeries(closes, 20).lastOrNull()
        val ema50 = emaSeries(closes, 50).lastOrNull()
        val ema200 = emaSeries(closes, 200).lastOrNull()
        val sma50 = smaSeries(closes, 50).lastOrNull()
        val atr14 = atrSeries(candles, 14).lastOrNull()
        val bb = bollingerSeries(closes, 20, 2.0).lastOrNull()
        val stoch = stochasticSeries(candles, 14, 3).lastOrNull()
        val (vwap, vwapNote) = computeVwapOrNull(candles, marketType)

        return IndicatorSnapshot(
            rsi14 = rsi,
            macdLine = macd?.macd,
            macdSignal = macd?.signal,
            macdHistogram = macd?.histogram,
            ema20 = ema20,
            ema50 = ema50,
            ema200 = ema200,
            sma50 = sma50,
            atr14 = atr14,
            bbUpper = bb?.upper,
            bbMiddle = bb?.middle,
            bbLower = bb?.lower,
            stochK = stoch?.k,
            stochD = stoch?.d,
            vwap = vwap,
            vwapLimitationNoteFa = vwapNote
        )
    }
}
