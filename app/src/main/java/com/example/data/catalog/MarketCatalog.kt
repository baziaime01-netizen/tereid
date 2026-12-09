package com.example.data.catalog

import com.example.domain.model.MarketType
import com.example.domain.model.SymbolSpec

object MarketCatalog {

    val symbols: List<SymbolSpec> = listOf(
        // 1. Crypto (Live Public APIs, No API Key)
        SymbolSpec(
            symbol = "BTCUSDT",
            displayNameFa = "بیت‌کوین / تتر",
            marketType = MarketType.CRYPTO,
            baseAsset = "BTC",
            quoteAsset = "USDT",
            priceUnit = "USDT",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "Binance Public Spot",
            secondarySourceName = "Coinbase Exchange Public",
            coinbaseProductId = "BTC-USD",
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "ETHUSDT",
            displayNameFa = "اتریوم / تتر",
            marketType = MarketType.CRYPTO,
            baseAsset = "ETH",
            quoteAsset = "USDT",
            priceUnit = "USDT",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "Binance Public Spot",
            secondarySourceName = "Coinbase Exchange Public",
            coinbaseProductId = "ETH-USD",
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "SOLUSDT",
            displayNameFa = "سولانا / تتر",
            marketType = MarketType.CRYPTO,
            baseAsset = "SOL",
            quoteAsset = "USDT",
            priceUnit = "USDT",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "Binance Public Spot",
            secondarySourceName = "Coinbase Exchange Public",
            coinbaseProductId = "SOL-USD",
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "BNBUSDT",
            displayNameFa = "بایننس کوین / تتر",
            marketType = MarketType.CRYPTO,
            baseAsset = "BNB",
            quoteAsset = "USDT",
            priceUnit = "USDT",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "Binance Public Spot",
            secondarySourceName = null,
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "XRPUSDT",
            displayNameFa = "ریپل / تتر",
            marketType = MarketType.CRYPTO,
            baseAsset = "XRP",
            quoteAsset = "USDT",
            priceUnit = "USDT",
            tickSize = 0.0001,
            contractSize = 1.0,
            primarySourceName = "Binance Public Spot",
            secondarySourceName = "Coinbase Exchange Public",
            coinbaseProductId = "XRP-USD",
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "ADAUSDT",
            displayNameFa = "کاردانو / تتر",
            marketType = MarketType.CRYPTO,
            baseAsset = "ADA",
            quoteAsset = "USDT",
            priceUnit = "USDT",
            tickSize = 0.0001,
            contractSize = 1.0,
            primarySourceName = "Binance Public Spot",
            secondarySourceName = "Coinbase Exchange Public",
            coinbaseProductId = "ADA-USD",
            isPublicFeedSupported = true
        ),

        // 2. Forex (ECB Daily Reference via Frankfurter Public API - Marked Delayed)
        SymbolSpec(
            symbol = "EURUSD",
            displayNameFa = "یورو / دلار آمریکا",
            marketType = MarketType.FOREX,
            baseAsset = "EUR",
            quoteAsset = "USD",
            priceUnit = "USD",
            tickSize = 0.0001,
            contractSize = 100_000.0,
            primarySourceName = "Frankfurter (ECB Reference)",
            secondarySourceName = null,
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "GBPUSD",
            displayNameFa = "پوند / دلار آمریکا",
            marketType = MarketType.FOREX,
            baseAsset = "GBP",
            quoteAsset = "USD",
            priceUnit = "USD",
            tickSize = 0.0001,
            contractSize = 100_000.0,
            primarySourceName = "Frankfurter (ECB Reference)",
            secondarySourceName = null,
            isPublicFeedSupported = true
        ),
        SymbolSpec(
            symbol = "USDJPY",
            displayNameFa = "دلار آمریکا / ین ژاپن",
            marketType = MarketType.FOREX,
            baseAsset = "USD",
            quoteAsset = "JPY",
            priceUnit = "JPY",
            tickSize = 0.01,
            contractSize = 100_000.0,
            primarySourceName = "Frankfurter (ECB Reference)",
            secondarySourceName = null,
            isPublicFeedSupported = true
        ),

        // 3. Stocks (Unavailable without authenticated/licensed proxy server)
        SymbolSpec(
            symbol = "AAPL",
            displayNameFa = "اپل (NASDAQ)",
            marketType = MarketType.STOCKS,
            baseAsset = "AAPL",
            quoteAsset = "USD",
            priceUnit = "USD",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "نیازمند منبع مجاز سهام",
            secondarySourceName = null,
            isPublicFeedSupported = false,
            unavailableReasonFa = "داده در دسترس نیست: دریافت داده رسمی سهام نیازمند کلید API و سرور واسط امن است."
        ),
        SymbolSpec(
            symbol = "NVDA",
            displayNameFa = "انویدیا (NASDAQ)",
            marketType = MarketType.STOCKS,
            baseAsset = "NVDA",
            quoteAsset = "USD",
            priceUnit = "USD",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "نیازمند منبع مجاز سهام",
            secondarySourceName = null,
            isPublicFeedSupported = false,
            unavailableReasonFa = "داده در دسترس نیست: دریافت داده رسمی سهام نیازمند کلید API و سرور واسط امن است."
        ),

        // 4. Indices (Unavailable without licensed feed)
        SymbolSpec(
            symbol = "SPX",
            displayNameFa = "شاخص S&P 500",
            marketType = MarketType.INDICES,
            baseAsset = "SPX",
            quoteAsset = "USD",
            priceUnit = "Points",
            tickSize = 0.01,
            contractSize = 1.0,
            primarySourceName = "نیازمند لایسنس شاخص",
            secondarySourceName = null,
            isPublicFeedSupported = false,
            unavailableReasonFa = "داده در دسترس نیست: شاخص‌های بورسی نیازمند منبع دارای مجوز توزیع هستند."
        ),

        // 5. Commodities (Unavailable without licensed feed)
        SymbolSpec(
            symbol = "XAUUSD",
            displayNameFa = "طلای جهانی / دلار",
            marketType = MarketType.COMMODITIES,
            baseAsset = "XAU",
            quoteAsset = "USD",
            priceUnit = "USD/oz",
            tickSize = 0.01,
            contractSize = 100.0,
            primarySourceName = "نیازمند فید معتبر فلزات",
            secondarySourceName = null,
            isPublicFeedSupported = false,
            unavailableReasonFa = "داده در دسترس نیست: منبع عمومی رایگان و معتبر بدون کلید برای طلا متصل نیست."
        ),

        // 6. Futures (Unavailable without exchange feed)
        SymbolSpec(
            symbol = "ES1!",
            displayNameFa = "قرارداد آتی E-mini S&P 500",
            marketType = MarketType.FUTURES,
            baseAsset = "ES",
            quoteAsset = "USD",
            priceUnit = "Points",
            tickSize = 0.25,
            contractSize = 50.0,
            primarySourceName = "نیازمند فید بورس مشتقه",
            secondarySourceName = null,
            isPublicFeedSupported = false,
            unavailableReasonFa = "داده در دسترس نیست: دسترسی قانونی به داده آتی نیازمند فید رسمی بورس و مدیریت سررسید است."
        )
    )

    fun findSymbol(symbol: String): SymbolSpec? = symbols.firstOrNull { it.symbol.equals(symbol, ignoreCase = true) }
}
