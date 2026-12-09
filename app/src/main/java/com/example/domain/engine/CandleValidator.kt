package com.example.domain.engine

import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.Timeframe
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class ValidationOutcome(
    val validClosedCandles: List<Candle>,
    val latestUnclosedCandle: Candle?,
    val rejectedCount: Int,
    val gapCount: Int,
    val freshnessStatus: DataFreshnessStatus
)

object CandleValidator {

    fun isValidTimezone(timezoneId: String): Boolean = try {
        ZoneId.of(timezoneId)
        true
    } catch (_: Exception) {
        false
    }

    fun isRecordConsistent(candle: Candle): Boolean {
        val prices = listOf(candle.open, candle.high, candle.low, candle.close)
        if (prices.any { it.isNaN() || it.isInfinite() || it <= 0.0 }) return false
        if (candle.high < max(candle.open, candle.close)) return false
        if (candle.low > min(candle.open, candle.close)) return false
        if (candle.high < candle.low) return false
        if (candle.volume != null && (candle.volume.isNaN() || candle.volume.isInfinite() || candle.volume < 0.0)) return false
        if (candle.openTimeEpochMs <= 0L || candle.closeTimeEpochMs <= candle.openTimeEpochMs) return false
        if (!isValidTimezone(candle.timezoneId)) return false
        if (candle.sourceId.isBlank() || candle.symbol.isBlank()) return false
        return true
    }

    fun validateAndSanitize(
        rawCandles: List<Candle>,
        timeframe: Timeframe,
        nowEpochMs: Long,
        isFromOfflineCache: Boolean = false,
        isDelayedFeed: Boolean = false
    ): ValidationOutcome {
        if (rawCandles.isEmpty()) {
            return ValidationOutcome(
                validClosedCandles = emptyList(),
                latestUnclosedCandle = null,
                rejectedCount = 0,
                gapCount = 0,
                freshnessStatus = if (isFromOfflineCache) DataFreshnessStatus.SOURCE_OFFLINE else DataFreshnessStatus.UNAVAILABLE
            )
        }

        var rejected = 0
        val dedupedByOpenTime = LinkedHashMap<Long, Candle>()

        val sortedRaw = rawCandles.sortedBy { it.openTimeEpochMs }
        for (candle in sortedRaw) {
            if (!isRecordConsistent(candle) || !candle.isComplete) {
                rejected++
                continue
            }
            if (dedupedByOpenTime.containsKey(candle.openTimeEpochMs)) {
                rejected++
                continue
            }
            val closed = candle.closeTimeEpochMs <= nowEpochMs
            dedupedByOpenTime[candle.openTimeEpochMs] = candle.copy(isClosed = closed)
        }

        val cleanList = dedupedByOpenTime.values.toList()
        if (cleanList.isEmpty()) {
            return ValidationOutcome(
                validClosedCandles = emptyList(),
                latestUnclosedCandle = null,
                rejectedCount = rejected,
                gapCount = 0,
                freshnessStatus = if (isFromOfflineCache) DataFreshnessStatus.SOURCE_OFFLINE else DataFreshnessStatus.UNAVAILABLE
            )
        }

        val unclosed = cleanList.lastOrNull { !it.isClosed }
        val closedCandles = cleanList.filter { it.isClosed }

        var gapCount = 0
        val expectedStep = timeframe.durationMs
        for (i in 1 until closedCandles.size) {
            val delta = closedCandles[i].openTimeEpochMs - closedCandles[i - 1].openTimeEpochMs
            if (delta > expectedStep * 1.5 && timeframe != Timeframe.D1 && timeframe != Timeframe.W1) {
                gapCount++
            }
        }

        val newestReferenceTime = (unclosed ?: closedCandles.last()).closeTimeEpochMs
        val ageMs = max(0L, nowEpochMs - newestReferenceTime)

        val freshness = when {
            isFromOfflineCache -> DataFreshnessStatus.SOURCE_OFFLINE
            isDelayedFeed -> if (ageMs > timeframe.staleThresholdMs * 2) DataFreshnessStatus.STALE else DataFreshnessStatus.DELAYED
            ageMs > timeframe.staleThresholdMs -> DataFreshnessStatus.STALE
            else -> DataFreshnessStatus.LIVE
        }

        return ValidationOutcome(
            validClosedCandles = closedCandles.map { it.copy(freshnessStatus = freshness) },
            latestUnclosedCandle = unclosed?.copy(freshnessStatus = freshness),
            rejectedCount = rejected,
            gapCount = gapCount,
            freshnessStatus = freshness
        )
    }

    fun calculateCrossSourceDeviationPct(primaryPrice: Double?, secondaryPrice: Double?): Double? {
        if (primaryPrice == null || secondaryPrice == null) return null
        if (primaryPrice <= 0.0 || secondaryPrice <= 0.0) return null
        return abs(primaryPrice - secondaryPrice) / primaryPrice * 100.0
    }
}
