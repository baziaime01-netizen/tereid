package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class TrendDirection(val labelFa: String) {
    BULLISH("صعودی"),
    BEARISH("نزولی"),
    NEUTRAL("خنثی")
}

@Serializable
data class TrendAnalysis(
    val macroTrend: TrendDirection,
    val mediumTrend: TrendDirection,
    val shortTrend: TrendDirection,
    val strengthScore0To100: Int,
    val phaseChangeHintFa: String?
)

@Serializable
enum class SwingType { HIGH, LOW }

@Serializable
enum class StructureLabel { HH, HL, LH, LL }

@Serializable
data class SwingPoint(
    val index: Int,
    val timestampMs: Long,
    val price: Double,
    val type: SwingType,
    val label: StructureLabel?
)

@Serializable
data class StructureBreakEvent(
    val typeLabel: String, // BOS or CHoCH
    val direction: TrendDirection,
    val brokenLevel: Double,
    val confirmationClosePrice: Double,
    val timestampMs: Long,
    val confirmedByCandleClose: Boolean
)

@Serializable
data class MarketStructureAnalysis(
    val swingPoints: List<SwingPoint>,
    val lastEvent: StructureBreakEvent?,
    val structureDirection: TrendDirection,
    val summaryFa: String
)

@Serializable
data class CandlePatternSignal(
    val nameFa: String,
    val direction: TrendDirection,
    val timestampMs: Long,
    val bodyToWickRatio: Double,
    val nearKeyLevel: Boolean,
    val confirmedByNextCandle: Boolean
)

@Serializable
enum class ZoneType(val labelFa: String) {
    SUPPORT("حمایت"),
    RESISTANCE("مقاومت"),
    DEMAND("ناحیه تقاضا"),
    SUPPLY("ناحیه عرضه")
}

@Serializable
data class PriceZone(
    val type: ZoneType,
    val lowPrice: Double,
    val highPrice: Double,
    val touchCount: Int,
    val freshnessScore0To100: Int,
    val reactionStrengthPct: Double,
    val distanceFromPricePct: Double
)

@Serializable
data class VolumeAnalysis(
    val isVolumeReliable: Boolean,
    val limitationNoteFa: String,
    val relativeVolumeRatio: Double?,
    val sameHourBaselineRatio: Double?,
    val priceVolumeDivergenceFa: String?
)

@Serializable
data class IndicatorSnapshot(
    val rsi14: Double?,
    val macdLine: Double?,
    val macdSignal: Double?,
    val macdHistogram: Double?,
    val ema20: Double?,
    val ema50: Double?,
    val ema200: Double?,
    val sma50: Double?,
    val atr14: Double?,
    val bbUpper: Double?,
    val bbMiddle: Double?,
    val bbLower: Double?,
    val stochK: Double?,
    val stochD: Double?,
    val vwap: Double?,
    val vwapLimitationNoteFa: String?
)

@Serializable
data class FibonacciLevels(
    val anchorLow: Double,
    val anchorHigh: Double,
    val direction: TrendDirection,
    val level382: Double,
    val level500: Double,
    val level618: Double
)

@Serializable
data class SupplementalToolsSnapshot(
    val fibonacci: FibonacciLevels?,
    val atrVolatilityPct: Double?,
    val returnZScore: Double?,
    val chartPatternHintFa: String?,
    val elliottWaveNoteFa: String,
    val wyckoffRuleNoteFa: String,
    val profileAvailabilityNoteFa: String
)

@Serializable
enum class MarketRegime(val labelFa: String) {
    TRENDING("رونددار"),
    RANGING("خنثی / نوسانی"),
    HIGH_VOLATILITY("نوسان غیرعادی"),
    ILLIQUID_OR_UNRELIABLE("نقدشوندگی پایین / داده نامطمئن")
}

@Serializable
data class MarketConditionReport(
    val regime: MarketRegime,
    val abnormalVolatility: Boolean,
    val liquidityWarningFa: String?,
    val priceGapDetected: Boolean,
    val shallowSourceRiskFa: String?,
    val scheduledEventWarningFa: String?
)

@Serializable
data class MultiTimeframeReport(
    val primaryTimeframe: Timeframe,
    val confirmatoryTimeframes: List<Timeframe>,
    val timingTimeframe: Timeframe?,
    val primaryDirection: TrendDirection,
    val timeframeDirections: Map<String, TrendDirection>,
    val conflicts: List<String>,
    val counterTrendWarningFa: String?,
    val provisionalUnclosedExcluded: Boolean
)

@Serializable
enum class EvidencePolarity { SUPPORTING, OPPOSING, UNAVAILABLE }

@Serializable
enum class CorrelationGroup(val labelFa: String) {
    TREND_STRUCTURE("ساختار و روند"),
    MULTI_TIMEFRAME("هم‌جهتی تایم‌فریم‌ها"),
    MOMENTUM_OSCILLATORS("اسیلاتورهای مومنتوم (RSI/Stochastic/MACD)"),
    PRICE_ACTION_ZONE("پرایس اکشن و سطوح"),
    VOLUME_FLOW("حجم و جریان"),
    VOLATILITY_CONDITION("نوسان و شرایط بازار"),
    DATA_INTEGRITY("کیفیت و هم‌خوانی داده")
}

@Serializable
data class EvidenceItem(
    val id: String,
    val titleFa: String,
    val group: CorrelationGroup,
    val polarity: EvidencePolarity,
    val detailFa: String
)

@Serializable
data class GateCheckResult(
    val gateNameFa: String,
    val passed: Boolean,
    val reasonFa: String
)

@Serializable
data class EvidenceQualityWeights(
    val version: String = "v1.0",
    val dataFreshnessWeight: Double = 0.15,
    val structureAlignmentWeight: Double = 0.20,
    val mtfAlignmentWeight: Double = 0.20,
    val zoneAndInvalidationWeight: Double = 0.15,
    val volumeMomentumWeight: Double = 0.10,
    val historicalQualityWeight: Double = 0.10,
    val costLiquidityWeight: Double = 0.10
)

@Serializable
data class EvidenceQualityBreakdown(
    val dataFreshnessScore: Int,
    val structureAlignmentScore: Int,
    val mtfAlignmentScore: Int,
    val zoneAndInvalidationScore: Int,
    val volumeMomentumScore: Int,
    val historicalStatScore: Int,
    val opposingPenalty: Int,
    val costLiquidityScore: Int,
    val totalScore0To100: Int,
    val weightsVersion: String,
    val limitationExplanationFa: String
)

@Serializable
data class ProbabilityAssessment(
    val isComputable: Boolean,
    val calibratedWinRatePct: Double?,
    val sampleCount: Int,
    val testPeriodLabel: String?,
    val confidenceIntervalLabel: String?,
    val calibrationMethod: String?,
    val displayTextFa: String
)

@Serializable
enum class SignalOutputStatus(val labelFa: String) {
    EDUCATIONAL_SCENARIO("سناریوی آموزشی"),
    SIMULATION_OPPORTUNITY("فرصت شبیه‌سازی"),
    NO_SIGNAL("عدم صدور سیگنال"),
    EXPIRED("سناریو منقضی شده")
}

@Serializable
data class SignalReport(
    val signalId: String,
    val marketType: MarketType,
    val symbol: String,
    val generatedAtEpochMs: Long,
    val dataStatus: DataFreshnessStatus,
    val dataSourcesLabel: String,
    val lastDataUpdateEpochMs: Long,
    val primaryTimeframe: Timeframe,
    val confirmatoryTimeframes: List<Timeframe>,
    val scenarioDirection: TrendDirection,
    val outputStatus: SignalOutputStatus,
    val hypotheticalEntryLow: Double?,
    val hypotheticalEntryHigh: Double?,
    val invalidationPrice: Double?,
    val hypotheticalStopLoss: Double?,
    val hypotheticalTarget1: Double?,
    val hypotheticalTarget2: Double?,
    val riskToRewardRatio: Double?,
    val supportingEvidence: List<EvidenceItem>,
    val opposingEvidence: List<EvidenceItem>,
    val unavailableMethods: List<EvidenceItem>,
    val assumptionsFa: List<String>,
    val rejectionOrNoSignalReasonsFa: List<String>,
    val risksAndEventsFa: List<String>,
    val qualityBreakdown: EvidenceQualityBreakdown,
    val probabilityAssessment: ProbabilityAssessment,
    val validUntilEpochMs: Long,
    val algorithmVersion: String,
    val gateChecks: List<GateCheckResult>,
    val trendAnalysis: TrendAnalysis,
    val structureAnalysis: MarketStructureAnalysis,
    val indicators: IndicatorSnapshot,
    val zones: List<PriceZone>,
    val candlePatterns: List<CandlePatternSignal>,
    val volumeAnalysis: VolumeAnalysis,
    val marketCondition: MarketConditionReport,
    val supplementalTools: SupplementalToolsSnapshot,
    val mtfReport: MultiTimeframeReport,
    val aiHumanExplanationFa: String? = null
)

data class AnalysisStageProgress(
    val currentStep: Int,
    val totalSteps: Int,
    val stageLabelFa: String
)
