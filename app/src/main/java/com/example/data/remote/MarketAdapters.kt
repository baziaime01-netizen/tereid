package com.example.data.remote

import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketType
import com.example.domain.model.SymbolSpec
import com.example.domain.model.Timeframe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class AdapterFetchResult(
    val candles: List<Candle>,
    val sourceId: String,
    val sourceName: String,
    val latencyMs: Long,
    val isDelayedFeed: Boolean
)

interface MarketDataAdapter {
    val sourceId: String
    val sourceName: String
    suspend fun fetchCandles(
        symbolSpec: SymbolSpec,
        timeframe: Timeframe,
        limit: Int = 220,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Result<AdapterFetchResult>
}

class BinancePublicAdapter(
    private val httpClient: MarketHttpClient,
    private val primaryBaseUrl: String = "https://api.binance.com",
    private val mirrorBaseUrl: String = "https://data-api.binance.vision"
) : MarketDataAdapter {

    override val sourceId: String = "binance_public"
    override val sourceName: String = "Binance Public Spot"

    override suspend fun fetchCandles(
        symbolSpec: SymbolSpec,
        timeframe: Timeframe,
        limit: Int,
        nowEpochMs: Long
    ): Result<AdapterFetchResult> {
        val safeLimit = limit.coerceIn(20, 500)
        val path = "/api/v3/klines?symbol=${symbolSpec.symbol}&interval=${timeframe.code}&limit=$safeLimit"

        val primaryRes = httpClient.getString("$primaryBaseUrl$path")
        val finalRes = if (primaryRes.isSuccess) {
            primaryRes
        } else {
            httpClient.getString("$mirrorBaseUrl$path")
        }

        return finalRes.mapCatching { resp ->
            val candles = parseBinanceKlines(resp.body, symbolSpec, timeframe, nowEpochMs)
            AdapterFetchResult(
                candles = candles,
                sourceId = sourceId,
                sourceName = sourceName,
                latencyMs = resp.latencyMs,
                isDelayedFeed = false
            )
        }
    }

    internal fun parseBinanceKlines(
        jsonBody: String,
        symbolSpec: SymbolSpec,
        timeframe: Timeframe,
        fetchedAtMs: Long
    ): List<Candle> {
        val array = Json.parseToJsonElement(jsonBody).jsonArray
        val list = ArrayList<Candle>(array.size)
        for (element in array) {
            val row = element.jsonArray
            if (row.size < 7) continue
            val openTime = row[0].jsonPrimitive.longOrNull ?: -1L
            val open = row[1].jsonPrimitive.content.toDoubleOrNull() ?: Double.NaN
            val high = row[2].jsonPrimitive.content.toDoubleOrNull() ?: Double.NaN
            val low = row[3].jsonPrimitive.content.toDoubleOrNull() ?: Double.NaN
            val close = row[4].jsonPrimitive.content.toDoubleOrNull() ?: Double.NaN
            val volume = row[5].jsonPrimitive.content.toDoubleOrNull()
            val closeTime = row[6].jsonPrimitive.longOrNull ?: (openTime + timeframe.durationMs - 1)

            list.add(
                Candle(
                    marketType = symbolSpec.marketType,
                    symbol = symbolSpec.symbol,
                    open = open,
                    high = high,
                    low = low,
                    close = close,
                    volume = volume,
                    timeframe = timeframe,
                    openTimeEpochMs = openTime,
                    closeTimeEpochMs = closeTime,
                    timezoneId = "UTC",
                    fetchedAtEpochMs = fetchedAtMs,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    isClosed = closeTime <= fetchedAtMs,
                    isComplete = !open.isNaN() && !high.isNaN() && !low.isNaN() && !close.isNaN(),
                    freshnessStatus = DataFreshnessStatus.LIVE,
                    priceUnit = symbolSpec.priceUnit,
                    quoteCurrency = symbolSpec.quoteAsset
                )
            )
        }
        return list
    }
}

class CoinbasePublicAdapter(
    private val httpClient: MarketHttpClient,
    private val baseUrl: String = "https://api.exchange.coinbase.com"
) {
    val sourceId: String = "coinbase_public"
    val sourceName: String = "Coinbase Exchange Public"

    suspend fun fetchLatestClosePrice(
        coinbaseProductId: String,
        timeframe: Timeframe
    ): Result<Pair<Double, Long>> {
        val granularitySec = when (timeframe) {
            Timeframe.M15 -> 900
            Timeframe.H1 -> 3600
            Timeframe.H4 -> 14400
            Timeframe.D1 -> 86400
            Timeframe.W1 -> 86400
        }
        val url = "$baseUrl/products/$coinbaseProductId/candles?granularity=$granularitySec"
        return httpClient.getString(url).mapCatching { resp ->
            val arr = Json.parseToJsonElement(resp.body).jsonArray
            if (arr.isEmpty()) error("بدون کندل")
            // Coinbase returns [ time, low, high, open, close, volume ] newest first
            val latestClosed = if (arr.size >= 2) arr[1].jsonArray else arr[0].jsonArray
            val closePrice = latestClosed[4].jsonPrimitive.doubleOrNull ?: error("قیمت نامعتبر")
            closePrice to resp.latencyMs
        }
    }
}

class FrankfurterFxAdapter(
    private val httpClient: MarketHttpClient,
    private val baseUrl: String = "https://api.frankfurter.app"
) : MarketDataAdapter {

    override val sourceId: String = "frankfurter_ecb"
    override val sourceName: String = "Frankfurter (ECB Reference)"

    override suspend fun fetchCandles(
        symbolSpec: SymbolSpec,
        timeframe: Timeframe,
        limit: Int,
        nowEpochMs: Long
    ): Result<AdapterFetchResult> {
        if (symbolSpec.marketType != MarketType.FOREX) {
            return Result.failure(IllegalArgumentException("فقط برای فارکس"))
        }
        if (timeframe != Timeframe.D1 && timeframe != Timeframe.W1) {
            return Result.failure(
                UnsupportedOperationException("منبع عمومی ECB فقط نرخ مرجع روزانه/هفتگی دارد؛ تایم‌فریم‌های درون‌روزی در نسخه بدون کلید در دسترس نیست.")
            )
        }

        val endDate = LocalDate.now(ZoneOffset.UTC)
        val lookbackDays = if (timeframe == Timeframe.D1) 180L else 540L
        val startDate = endDate.minusDays(lookbackDays)
        val fmt = DateTimeFormatter.ISO_LOCAL_DATE
        val url = "$baseUrl/${fmt.format(startDate)}..${fmt.format(endDate)}?from=${symbolSpec.baseAsset}&to=${symbolSpec.quoteAsset}"

        return httpClient.getString(url).mapCatching { resp ->
            val candles = parseFrankfurterSeries(resp.body, symbolSpec, timeframe, nowEpochMs)
            AdapterFetchResult(
                candles = candles,
                sourceId = sourceId,
                sourceName = sourceName,
                latencyMs = resp.latencyMs,
                isDelayedFeed = true
            )
        }
    }

    internal fun parseFrankfurterSeries(
        jsonBody: String,
        symbolSpec: SymbolSpec,
        timeframe: Timeframe,
        fetchedAtMs: Long
    ): List<Candle> {
        val root = Json.parseToJsonElement(jsonBody).jsonObject
        val ratesObj = root["rates"]?.jsonObject ?: return emptyList()
        val sortedDates = ratesObj.keys.sorted()

        val dailyRates = sortedDates.mapNotNull { dateStr ->
            val dayObj = ratesObj[dateStr]?.jsonObject ?: return@mapNotNull null
            val rate = dayObj[symbolSpec.quoteAsset]?.jsonPrimitive?.doubleOrNull ?: Double.NaN
            if (rate.isNaN() || rate <= 0.0) return@mapNotNull null
            LocalDate.parse(dateStr) to rate
        }

        val list = mutableListOf<Candle>()
        var prevClose: Double? = null
        for ((date, closeRate) in dailyRates) {
            val openRate = prevClose ?: closeRate
            val highRate = maxOf(openRate, closeRate)
            val lowRate = minOf(openRate, closeRate)
            val openMs = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val closeMs = openMs + 24 * 60 * 60_000L - 1L
            list.add(
                Candle(
                    marketType = symbolSpec.marketType,
                    symbol = symbolSpec.symbol,
                    open = openRate,
                    high = highRate,
                    low = lowRate,
                    close = closeRate,
                    volume = null,
                    timeframe = timeframe,
                    openTimeEpochMs = openMs,
                    closeTimeEpochMs = closeMs,
                    timezoneId = "Europe/Berlin",
                    fetchedAtEpochMs = fetchedAtMs,
                    sourceId = sourceId,
                    sourceName = sourceName,
                    isClosed = closeMs <= fetchedAtMs,
                    isComplete = true,
                    freshnessStatus = DataFreshnessStatus.DELAYED,
                    priceUnit = symbolSpec.priceUnit,
                    quoteCurrency = symbolSpec.quoteAsset
                )
            )
            prevClose = closeRate
        }
        return list
    }
}
