package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.CandlePatternSignal
import com.example.domain.model.MarketStructureAnalysis
import com.example.domain.model.PriceZone
import com.example.domain.model.StructureBreakEvent
import com.example.domain.model.StructureLabel
import com.example.domain.model.SwingPoint
import com.example.domain.model.SwingType
import com.example.domain.model.TrendDirection
import com.example.domain.model.ZoneType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object MarketStructureAndPriceActionEngine {

    /**
     * Strictly causal pivot detection: a pivot at index [p] is only confirmed once
     * [p + lookback] closed candles exist. Zero future look-ahead.
     */
    fun analyzeStructure(candles: List<Candle>, pivotLookback: Int = 3): MarketStructureAnalysis {
        if (candles.size < pivotLookback * 2 + 3) {
            return MarketStructureAnalysis(
                swingPoints = emptyList(),
                lastEvent = null,
                structureDirection = TrendDirection.NEUTRAL,
                summaryFa = "تعداد کندل بسته برای تشخیص ساختار بازار کافی نیست."
            )
        }

        val rawSwings = mutableListOf<SwingPoint>()
        val maxCandidateIdx = candles.size - 1 - pivotLookback

        for (i in pivotLookback..maxCandidateIdx) {
            val current = candles[i]
            var isHigh = true
            var isLow = true
            for (offset in 1..pivotLookback) {
                if (candles[i - offset].high >= current.high || candles[i + offset].high > current.high) {
                    isHigh = false
                }
                if (candles[i - offset].low <= current.low || candles[i + offset].low < current.low) {
                    isLow = false
                }
            }
            if (isHigh) {
                rawSwings.add(
                    SwingPoint(
                        index = i,
                        timestampMs = current.openTimeEpochMs,
                        price = current.high,
                        type = SwingType.HIGH,
                        label = null
                    )
                )
            }
            if (isLow) {
                rawSwings.add(
                    SwingPoint(
                        index = i,
                        timestampMs = current.openTimeEpochMs,
                        price = current.low,
                        type = SwingType.LOW,
                        label = null
                    )
                )
            }
        }

        val labeled = mutableListOf<SwingPoint>()
        var lastHigh: SwingPoint? = null
        var lastLow: SwingPoint? = null

        for (sp in rawSwings) {
            if (sp.type == SwingType.HIGH) {
                val lbl = when {
                    lastHigh == null -> null
                    sp.price > lastHigh.price -> StructureLabel.HH
                    else -> StructureLabel.LH
                }
                val item = sp.copy(label = lbl)
                labeled.add(item)
                lastHigh = item
            } else {
                val lbl = when {
                    lastLow == null -> null
                    sp.price > lastLow.price -> StructureLabel.HL
                    else -> StructureLabel.LL
                }
                val item = sp.copy(label = lbl)
                labeled.add(item)
                lastLow = item
            }
        }

        val recentHighs = labeled.filter { it.type == SwingType.HIGH }
        val recentLows = labeled.filter { it.type == SwingType.LOW }

        val structureDir = when {
            recentHighs.lastOrNull()?.label == StructureLabel.HH &&
                recentLows.lastOrNull()?.label == StructureLabel.HL -> TrendDirection.BULLISH
            recentHighs.lastOrNull()?.label == StructureLabel.LH &&
                recentLows.lastOrNull()?.label == StructureLabel.LL -> TrendDirection.BEARISH
            else -> TrendDirection.NEUTRAL
        }

        // Check BOS / CHoCH strictly using closed candle close price after the last swing pivot
        var lastEvent: StructureBreakEvent? = null
        val prevSwingHigh = recentHighs.lastOrNull()
        val prevSwingLow = recentLows.lastOrNull()
        val lastClosed = candles.last()

        if (prevSwingHigh != null && lastClosed.close > prevSwingHigh.price && prevSwingHigh.index < candles.lastIndex) {
            val isChoch = structureDir == TrendDirection.BEARISH
            lastEvent = StructureBreakEvent(
                typeLabel = if (isChoch) "CHoCH" else "BOS",
                direction = TrendDirection.BULLISH,
                brokenLevel = prevSwingHigh.price,
                confirmationClosePrice = lastClosed.close,
                timestampMs = lastClosed.openTimeEpochMs,
                confirmedByCandleClose = true
            )
        } else if (prevSwingLow != null && lastClosed.close < prevSwingLow.price && prevSwingLow.index < candles.lastIndex) {
            val isChoch = structureDir == TrendDirection.BULLISH
            lastEvent = StructureBreakEvent(
                typeLabel = if (isChoch) "CHoCH" else "BOS",
                direction = TrendDirection.BEARISH,
                brokenLevel = prevSwingLow.price,
                confirmationClosePrice = lastClosed.close,
                timestampMs = lastClosed.openTimeEpochMs,
                confirmedByCandleClose = true
            )
        }

        val summary = buildString {
            append("ساختار فعلی: ${structureDir.labelFa}")
            if (lastEvent != null) {
                append(" | ${lastEvent.typeLabel} ${lastEvent.direction.labelFa} با بسته‌شدن کندل روی ${"%.4f".format(lastEvent.confirmationClosePrice)}")
            } else {
                append(" | شکست ساختار جدید با بسته‌شدن کندل ثبت نشده است")
            }
        }

        return MarketStructureAnalysis(
            swingPoints = labeled.takeLast(12),
            lastEvent = lastEvent,
            structureDirection = structureDir,
            summaryFa = summary
        )
    }

    fun identifyPriceZones(
        candles: List<Candle>,
        swingPoints: List<SwingPoint>,
        atr14: Double?
    ): List<PriceZone> {
        if (candles.isEmpty() || swingPoints.isEmpty()) return emptyList()
        val currentPrice = candles.last().close
        val zoneHalfWidth = max((atr14 ?: (currentPrice * 0.005)) * 0.35, currentPrice * 0.0015)

        val clusters = mutableListOf<MutableList<SwingPoint>>()
        for (sp in swingPoints) {
            val match = clusters.firstOrNull { cluster ->
                val avg = cluster.map { it.price }.average()
                abs(sp.price - avg) <= zoneHalfWidth * 2.2
            }
            if (match != null) {
                match.add(sp)
            } else {
                clusters.add(mutableListOf(sp))
            }
        }

        val totalBars = candles.size.toDouble().coerceAtLeast(1.0)
        return clusters
            .filter { it.size >= 1 }
            .map { cluster ->
                val mid = cluster.map { it.price }.average()
                val low = mid - zoneHalfWidth
                val high = mid + zoneHalfWidth
                val newestIdx = cluster.maxOf { it.index }
                val freshness = ((newestIdx / totalBars) * 100.0).toInt().coerceIn(10, 100)

                val majorityHigh = cluster.count { it.type == SwingType.HIGH } >= cluster.count { it.type == SwingType.LOW }
                val type = when {
                    mid > currentPrice && cluster.size >= 2 -> ZoneType.SUPPLY
                    mid > currentPrice -> ZoneType.RESISTANCE
                    mid <= currentPrice && cluster.size >= 2 -> ZoneType.DEMAND
                    else -> ZoneType.SUPPORT
                }
                val distancePct = abs(mid - currentPrice) / currentPrice * 100.0
                val reactionStrength = (cluster.size * 1.2 + if (majorityHigh && mid > currentPrice) 0.5 else 0.3)

                PriceZone(
                    type = type,
                    lowPrice = low,
                    highPrice = high,
                    touchCount = cluster.size,
                    freshnessScore0To100 = freshness,
                    reactionStrengthPct = reactionStrength,
                    distanceFromPricePct = distancePct
                )
            }
            .sortedWith(compareBy<PriceZone> { it.distanceFromPricePct }.thenByDescending { it.touchCount })
            .take(6) // Prevent cluttering the chart with excessive meaningless levels
    }

    fun detectCandlePatterns(
        candles: List<Candle>,
        zones: List<PriceZone>
    ): List<CandlePatternSignal> {
        if (candles.size < 4) return emptyList()
        val patterns = mutableListOf<CandlePatternSignal>()

        // Evaluate only the 2 most recent closed formations where a next closed candle can confirm
        val checkIndices = listOf(candles.lastIndex - 1, candles.lastIndex).filter { it >= 1 }
        for (idx in checkIndices) {
            val prev = candles[idx - 1]
            val curr = candles[idx]
            val next = candles.getOrNull(idx + 1)

            val fullRange = (curr.high - curr.low).coerceAtLeast(1e-9)
            val body = abs(curr.close - curr.open)
            val bodyRatio = body / fullRange
            val upperWick = curr.high - max(curr.open, curr.close)
            val lowerWick = min(curr.open, curr.close) - curr.low

            val nearZone = zones.any { z ->
                curr.low <= z.highPrice * 1.003 && curr.high >= z.lowPrice * 0.997
            }

            // Bullish Engulfing with strong body ratio
            if (prev.close < prev.open &&
                curr.close > curr.open &&
                curr.open <= prev.close &&
                curr.close >= prev.open &&
                bodyRatio >= 0.55
            ) {
                val confirmed = next != null && next.close > curr.close
                patterns.add(
                    CandlePatternSignal(
                        nameFa = "انگالفینگ صعودی",
                        direction = TrendDirection.BULLISH,
                        timestampMs = curr.openTimeEpochMs,
                        bodyToWickRatio = bodyRatio,
                        nearKeyLevel = nearZone,
                        confirmedByNextCandle = confirmed
                    )
                )
            }

            // Bearish Engulfing with strong body ratio
            if (prev.close > prev.open &&
                curr.close < curr.open &&
                curr.open >= prev.close &&
                curr.close <= prev.open &&
                bodyRatio >= 0.55
            ) {
                val confirmed = next != null && next.close < curr.close
                patterns.add(
                    CandlePatternSignal(
                        nameFa = "انگالفینگ نزولی",
                        direction = TrendDirection.BEARISH,
                        timestampMs = curr.openTimeEpochMs,
                        bodyToWickRatio = bodyRatio,
                        nearKeyLevel = nearZone,
                        confirmedByNextCandle = confirmed
                    )
                )
            }

            // Hammer / Bullish Pin Bar (lower wick >= 2x body and small upper wick)
            if (body > 0.0 && lowerWick >= body * 2.0 && upperWick <= body * 0.7 && nearZone) {
                val confirmed = next != null && next.close > curr.high
                patterns.add(
                    CandlePatternSignal(
                        nameFa = "پین‌بار صعودی در ناحیه کلیدی",
                        direction = TrendDirection.BULLISH,
                        timestampMs = curr.openTimeEpochMs,
                        bodyToWickRatio = bodyRatio,
                        nearKeyLevel = true,
                        confirmedByNextCandle = confirmed
                    )
                )
            }

            // Shooting Star / Bearish Pin Bar (upper wick >= 2x body and small lower wick)
            if (body > 0.0 && upperWick >= body * 2.0 && lowerWick <= body * 0.7 && nearZone) {
                val confirmed = next != null && next.close < curr.low
                patterns.add(
                    CandlePatternSignal(
                        nameFa = "پین‌بار نزولی در ناحیه کلیدی",
                        direction = TrendDirection.BEARISH,
                        timestampMs = curr.openTimeEpochMs,
                        bodyToWickRatio = bodyRatio,
                        nearKeyLevel = true,
                        confirmedByNextCandle = confirmed
                    )
                )
            }
        }
        return patterns.distinctBy { "${it.nameFa}_${it.timestampMs}" }
    }
}
