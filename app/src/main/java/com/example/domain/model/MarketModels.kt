package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MarketType(
    val titleFa: String,
    val tradingHoursFa: String,
    val holidayRuleFa: String,
    val timezoneId: String,
    val priceUnitFa: String,
    val liquidityNoteFa: String,
    val rateLimitNoteFa: String,
    val hasPublicNoKeyFeed: Boolean
) {
    CRYPTO(
        titleFa = "رمزارزها",
        tradingHoursFa = "۲۴ ساعته / ۷ روز هفته",
        holidayRuleFa = "بدون تعطیلی رسمی",
        timezoneId = "UTC",
        priceUnitFa = "دلار / تتر (USDT)",
        liquidityNoteFa = "نقدشوندگی بالا در جفت‌ارزهای اصلی اسپات؛ حجم تک‌صرافی نماینده کل بازار نیست",
        rateLimitNoteFa = "کش ۳۰ ثانیه‌ای + فاصله حداقل ۵۰۰ میلی‌ثانیه بین درخواست‌های هر منبع",
        hasPublicNoKeyFeed = true
    ),
    FOREX(
        titleFa = "فارکس",
        tradingHoursFa = "دوشنبه تا جمعه (بانکی/بین‌بانکی)؛ مرجع روزانه ECB",
        holidayRuleFa = "تعطیلی آخر هفته و تعطیلات بانک مرکزی اروپا",
        timezoneId = "Europe/Berlin",
        priceUnitFa = "نرخ برابری ارز مظنه",
        liquidityNoteFa = "داده عمومی مرجع روزانه بدون حجم معاملاتی متمرکز",
        rateLimitNoteFa = "کش ۱۵ دقیقه‌ای برای نرخ مرجع روزانه",
        hasPublicNoKeyFeed = true
    ),
    STOCKS(
        titleFa = "سهام",
        tradingHoursFa = "ساعات رسمی بورس مربوطه",
        holidayRuleFa = "تعطیلات رسمی بورس",
        timezoneId = "America/New_York",
        priceUnitFa = "ارز بازار بورس (تعدیل‌شده در صورت منبع معتبر)",
        liquidityNoteFa = "نیازمند منبع داده مجاز یا کلید API از طریق سرور واسط امن",
        rateLimitNoteFa = "غیرفعال در نسخه بدون سرور اختصاصی",
        hasPublicNoKeyFeed = false
    ),
    INDICES(
        titleFa = "شاخص‌های بورسی",
        tradingHoursFa = "مطابق ساعات بورس مرجع",
        holidayRuleFa = "تعطیلات رسمی بورس مرجع",
        timezoneId = "America/New_York",
        priceUnitFa = "واحد شاخص (Point)",
        liquidityNoteFa = "داده لحظه‌ای شاخص‌ها نیازمند لایسنس رسمی توزیع داده است",
        rateLimitNoteFa = "غیرفعال در نسخه بدون سرور واسط",
        hasPublicNoKeyFeed = false
    ),
    COMMODITIES(
        titleFa = "کالاها (طلا، نقره، نفت)",
        tradingHoursFa = "بازار جهانی کالا (یکشنبه شب تا جمعه)",
        holidayRuleFa = "تعطیلات رسمی بازار کالا",
        timezoneId = "America/New_York",
        priceUnitFa = "دلار به ازای هر اونس / بشکه",
        liquidityNoteFa = "نیازمند منبع معتبر کالایی یا سرور واسط امن بدون افشای کلید",
        rateLimitNoteFa = "غیرفعال در نسخه بدون سرور واسط",
        hasPublicNoKeyFeed = false
    ),
    FUTURES(
        titleFa = "قراردادهای آتی",
        tradingHoursFa = "ساعات رسمی بورس مشتقه",
        holidayRuleFa = "سررسید قرارداد و تعطیلات بورس",
        timezoneId = "America/Chicago",
        priceUnitFa = "واحد قرارداد استاندارد",
        liquidityNoteFa = "مستلزم دسترسی قانونی، مشخصات قرارداد و فید معتبر سررسید",
        rateLimitNoteFa = "غیرفعال تا زمان اتصال به منبع مجاز",
        hasPublicNoKeyFeed = false
    )
}

@Serializable
enum class Timeframe(
    val code: String,
    val labelFa: String,
    val durationMs: Long,
    val staleThresholdMs: Long,
    val roleDescriptionFa: String,
    val minClosedCandles: Int
) {
    M15(
        code = "15m",
        labelFa = "۱۵ دقیقه",
        durationMs = 15 * 60_000L,
        staleThresholdMs = 30 * 60_000L,
        roleDescriptionFa = "زمان‌بندی دقیق‌تر فرضیه",
        minClosedCandles = 80
    ),
    H1(
        code = "1h",
        labelFa = "۱ ساعته",
        durationMs = 60 * 60_000L,
        staleThresholdMs = 2 * 60 * 60_000L,
        roleDescriptionFa = "تایم‌فریم تأیید و زمان‌بندی",
        minClosedCandles = 80
    ),
    H4(
        code = "4h",
        labelFa = "۴ ساعته",
        durationMs = 4 * 60 * 60_000L,
        staleThresholdMs = 8 * 60 * 60_000L,
        roleDescriptionFa = "ساختار میان‌مدت و جهت اصلی",
        minClosedCandles = 80
    ),
    D1(
        code = "1d",
        labelFa = "روزانه",
        durationMs = 24 * 60 * 60_000L,
        staleThresholdMs = 72 * 60 * 60_000L,
        roleDescriptionFa = "روند اصلی و ساختار کلان میانی",
        minClosedCandles = 60
    ),
    W1(
        code = "1w",
        labelFa = "هفتگی",
        durationMs = 7 * 24 * 60 * 60_000L,
        staleThresholdMs = 14 * 24 * 60 * 60_000L,
        roleDescriptionFa = "دید کلان بازار",
        minClosedCandles = 30
    )
}

@Serializable
enum class DataFreshnessStatus(val labelFa: String) {
    LIVE("داده زنده"),
    DELAYED("داده تأخیری"),
    STALE("داده قدیمی"),
    SOURCE_OFFLINE("منبع قطع است"),
    UNAVAILABLE("داده در دسترس نیست")
}

@Serializable
data class Candle(
    val marketType: MarketType,
    val symbol: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double?,
    val timeframe: Timeframe,
    val openTimeEpochMs: Long,
    val closeTimeEpochMs: Long,
    val timezoneId: String,
    val fetchedAtEpochMs: Long,
    val sourceId: String,
    val sourceName: String,
    val isClosed: Boolean,
    val isComplete: Boolean,
    val freshnessStatus: DataFreshnessStatus,
    val priceUnit: String,
    val quoteCurrency: String
)

@Serializable
data class SymbolSpec(
    val symbol: String,
    val displayNameFa: String,
    val marketType: MarketType,
    val baseAsset: String,
    val quoteAsset: String,
    val priceUnit: String,
    val tickSize: Double,
    val contractSize: Double,
    val primarySourceName: String,
    val secondarySourceName: String?,
    val coinbaseProductId: String? = null,
    val isPublicFeedSupported: Boolean,
    val unavailableReasonFa: String? = null
)

@Serializable
data class SourceHealthStatus(
    val sourceId: String,
    val sourceName: String,
    val marketType: MarketType,
    val status: DataFreshnessStatus,
    val lastSuccessEpochMs: Long?,
    val lastLatencyMs: Long?,
    val lastErrorSafe: String?,
    val rateLimitNoteFa: String,
    val isCrossCheckSource: Boolean = false
)

@Serializable
data class MarketDataSnapshot(
    val symbolSpec: SymbolSpec,
    val timeframe: Timeframe,
    val candles: List<Candle>,
    val rejectedCount: Int,
    val gapCount: Int,
    val freshnessStatus: DataFreshnessStatus,
    val crossSourceDeviationPct: Double?,
    val anomalyWarningFa: String?,
    val lastUpdatedEpochMs: Long?,
    val isFromCache: Boolean,
    val errorMessageFa: String?
)
