package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class BacktestConfig(
    val symbol: String,
    val timeframe: Timeframe,
    val trainRatio: Double = 0.50,
    val validationRatio: Double = 0.20,
    val testRatio: Double = 0.30,
    val walkForwardFolds: Int = 3,
    val feeBpsPerSide: Double = 10.0,
    val spreadBps: Double = 4.0,
    val slippageBps: Double = 5.0,
    val latencyBars: Int = 1,
    val initialCapital: Double = 10_000.0,
    val riskPerTradePct: Double = 1.0,
    val maxHoldingBars: Int = 24
)

@Serializable
enum class TradeOutcome(val labelFa: String) {
    WIN("هدف محقق شده"),
    LOSS("حد زیان فعال شده"),
    EXPIRED("بسته‌شدن در پایان مهلت")
}

@Serializable
data class SimulatedTradeRecord(
    val tradeIndex: Int,
    val signalTimestampMs: Long,
    val entryTimestampMs: Long,
    val exitTimestampMs: Long,
    val direction: TrendDirection,
    val entryPrice: Double,
    val exitPrice: Double,
    val stopLoss: Double,
    val targetPrice: Double,
    val grossReturnPct: Double,
    val costPct: Double,
    val netReturnPct: Double,
    val holdingBars: Int,
    val outcome: TradeOutcome,
    val segmentLabel: String // TRAIN / VALIDATION / TEST
)

@Serializable
data class WalkForwardFoldSummary(
    val foldIndex: Int,
    val trainRangeLabel: String,
    val testRangeLabel: String,
    val testTrades: Int,
    val testWinRatePct: Double,
    val testNetReturnPct: Double
)

@Serializable
data class BacktestMetrics(
    val symbol: String,
    val timeframe: Timeframe,
    val totalSignals: Int,
    val winDefinitionFa: String,
    val winRatePct: Double,
    val avgWinPct: Double,
    val avgLossPct: Double,
    val rewardToRiskRatio: Double,
    val expectancyPct: Double,
    val profitFactor: Double,
    val maxDrawdownPct: Double,
    val avgHoldingHours: Double,
    val netReturnAfterCostsPct: Double,
    val sampleSize: Int,
    val testRangeLabel: String,
    val foldSummaries: List<WalkForwardFoldSummary>,
    val trades: List<SimulatedTradeRecord>,
    val lookAheadBiasPrevented: Boolean,
    val dataLeakagePrevented: Boolean,
    val survivorshipNoteFa: String,
    val algorithmVersion: String,
    val executedAtEpochMs: Long
)

@Serializable
enum class PaperPositionStatus(val labelFa: String) {
    OPEN("باز (شبیه‌سازی)"),
    HIT_TARGET("رسیده به هدف فرضی"),
    HIT_STOP("برخورد به حد زیان فرضی"),
    INVALIDATED("باطل‌شده"),
    EXPIRED("منقضی‌شده"),
    CLOSED_MANUAL("بسته‌شده توسط کاربر")
}

@Serializable
data class PaperPosition(
    val id: String,
    val signalId: String,
    val marketType: MarketType,
    val symbol: String,
    val direction: TrendDirection,
    val entryPrice: Double,
    val stopLoss: Double,
    val targetPrice: Double,
    val invalidationPrice: Double,
    val notionalSizeUsd: Double,
    val openedAtEpochMs: Long,
    val validUntilEpochMs: Long,
    val status: PaperPositionStatus,
    val closedAtEpochMs: Long?,
    val exitPrice: Double?,
    val realizedPnlPct: Double?,
    val algorithmVersion: String,
    val noteFa: String
)

@Serializable
enum class AuditOutcomeStatus(val labelFa: String) {
    PENDING("در انتظار پایان بازه اعتبار"),
    TARGET_REACHED("سناریو به هدف رسید"),
    STOP_HIT("حد زیان فعال شد"),
    INVALIDATED("سناریو باطل شد"),
    EXPIRED_INCONCLUSIVE("منقضی / بی‌نتیجه"),
    NO_SIGNAL_RECORDED("عدم صدور سیگنال")
}

@Serializable
data class SignalAuditRecord(
    val signalId: String,
    val marketType: MarketType,
    val symbol: String,
    val timeframe: Timeframe,
    val direction: TrendDirection,
    val outputStatus: SignalOutputStatus,
    val qualityScore: Int,
    val createdAtEpochMs: Long,
    val validUntilEpochMs: Long,
    val referencePrice: Double?,
    val invalidationPrice: Double?,
    val targetPrice: Double?,
    val stopLossPrice: Double?,
    val outcomeStatus: AuditOutcomeStatus,
    val evaluatedAtEpochMs: Long?,
    val realizedMovePct: Double?,
    val algorithmVersion: String
)

@Serializable
data class NewsFeedItem(
    val id: String,
    val title: String,
    val sourceName: String,
    val publishedAtEpochMs: Long,
    val timezoneId: String,
    val isConfirmedFact: Boolean,
    val disclaimerFa: String
)

@Serializable
data class AtlasUserSettings(
    val defaultTimeframe: Timeframe = Timeframe.H4,
    val feeBpsPerSide: Double = 10.0,
    val spreadBps: Double = 4.0,
    val slippageBps: Double = 5.0,
    val enableAiExplanation: Boolean = true,
    val minQualityScoreThreshold: Int = 60,
    val maxCrossSourceDeviationPct: Double = 1.5
)
