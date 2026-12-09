package com.example.presentation.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.AiExplanationState
import com.example.domain.model.MarketType
import com.example.domain.model.SignalOutputStatus
import com.example.domain.model.SignalReport
import com.example.domain.model.SymbolSpec
import com.example.domain.model.Timeframe
import com.example.presentation.components.CandlestickChartCanvas
import com.example.presentation.components.ExpandableSectionCard
import com.example.presentation.components.FreshnessStatusBadge
import com.example.presentation.components.RealProgressBanner
import com.example.presentation.components.SignalStatusBadge
import com.example.presentation.components.formatEpoch
import com.example.presentation.components.formatPrice
import com.example.presentation.viewmodel.SymbolAnalysisUiState
import com.example.ui.theme.BearishRose
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.WarningAmber

@Composable
fun SymbolDetailScreen(
    symbolSpec: SymbolSpec,
    selectedTimeframe: Timeframe,
    analysisState: SymbolAnalysisUiState,
    aiState: AiExplanationState,
    aiEnabled: Boolean,
    onBack: () -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onRefreshAnalysis: () -> Unit,
    onRequestAiExplanation: (SignalReport) -> Unit,
    onCreatePaperTrade: (SignalReport) -> Unit
) {
    val availableTimeframes = if (symbolSpec.marketType == MarketType.FOREX) {
        listOf(Timeframe.D1, Timeframe.W1)
    } else {
        Timeframe.entries
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("symbol_detail_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("symbol_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "بازگشت")
                        }
                        Column {
                            Text(
                                text = "${symbolSpec.symbol} — ${symbolSpec.displayNameFa}",
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                text = "${symbolSpec.marketType.titleFa} • ${symbolSpec.marketType.tradingHoursFa}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(
                        onClick = onRefreshAnalysis,
                        modifier = Modifier.testTag("symbol_refresh_button")
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "تحلیل مجدد")
                    }
                }

                // Timeframe Selector
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableTimeframes.forEach { tf ->
                        FilterChip(
                            selected = tf == selectedTimeframe,
                            onClick = { onSelectTimeframe(tf) },
                            label = { Text(tf.labelFa) },
                            modifier = Modifier.testTag("tf_chip_${tf.code}")
                        )
                    }
                }

                if (!symbolSpec.isPublicFeedSupported) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("داده در دسترس نیست", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = symbolSpec.unavailableReasonFa ?: "برای این بازار منبع عمومی بدون کلید محرمانه در دسترس نیست.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "مشخصات بازار: ${symbolSpec.marketType.tradingHoursFa} | منطقه زمانی: ${symbolSpec.marketType.timezoneId}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        if (symbolSpec.isPublicFeedSupported) {
            when (analysisState) {
                is SymbolAnalysisUiState.Idle -> Unit
                is SymbolAnalysisUiState.Loading -> {
                    item {
                        RealProgressBanner(
                            progress = analysisState.progress,
                            modifier = Modifier.widthIn(max = 780.dp)
                        )
                    }
                }
                is SymbolAnalysisUiState.Error -> {
                    item {
                        Card(
                            modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Text(
                                text = analysisState.messageFa,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is SymbolAnalysisUiState.Ready -> {
                    val snap = analysisState.snapshot
                    val report = analysisState.report

                    item {
                        Column(
                            modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CandlestickChartCanvas(
                                candles = snap.candles,
                                zones = report?.zones.orEmpty(),
                                invalidationPrice = report?.invalidationPrice,
                                targetPrice = report?.hypotheticalTarget1
                            )

                            if (report != null) {
                                TopSignalSummaryCard(
                                    report = report,
                                    aiEnabled = aiEnabled,
                                    onRequestAiExplanation = { onRequestAiExplanation(report) },
                                    onCreatePaperTrade = { onCreatePaperTrade(report) }
                                )

                                // AI Explanation Card (streaming / real errors)
                                if (aiState !is AiExplanationState.Idle) {
                                    AiExplanationPanel(aiState = aiState)
                                }

                                // Expandable Analytical Sections (All 18 mandatory report components)
                                ExpandableSectionCard(
                                    title = "گیت‌های تصمیم‌گیری (۱۰ شرط اجباری صدور سیگنال)",
                                    subtitle = "${report.gateChecks.count { it.passed }} از ${report.gateChecks.size} شرط پاس شده",
                                    initiallyExpanded = report.outputStatus == SignalOutputStatus.NO_SIGNAL,
                                    testTag = "section_gates"
                                ) {
                                    report.gateChecks.forEach { gate ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Icon(
                                                imageVector = if (gate.passed) Icons.Outlined.CheckCircle else Icons.Outlined.Cancel,
                                                contentDescription = null,
                                                tint = if (gate.passed) BullishEmerald else BearishRose
                                            )
                                            Column {
                                                Text(gate.gateNameFa, style = MaterialTheme.typography.labelLarge)
                                                Text(
                                                    gate.reasonFa,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                ExpandableSectionCard(
                                    title = "شواهد موافق، مخالف و روش‌های غیرقابل‌استفاده",
                                    subtitle = "موافق: ${report.supportingEvidence.size} | مخالف: ${report.opposingEvidence.size} | غیرقابل‌استفاده: ${report.unavailableMethods.size}",
                                    initiallyExpanded = true,
                                    testTag = "section_evidence"
                                ) {
                                    Text("شواهد موافق (بدون دوباره‌شماری هم‌بسته):", fontWeight = FontWeight.Bold)
                                    if (report.supportingEvidence.isEmpty()) {
                                        Text("شاهد مستقل تأییدکننده کافی وجود ندارد.", style = MaterialTheme.typography.bodyMedium)
                                    } else {
                                        report.supportingEvidence.forEach { ev ->
                                            Text("• [${ev.group.labelFa}] ${ev.titleFa}: ${ev.detailFa}", style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                    HorizontalDivider()
                                    Text("شواهد مخالف:", fontWeight = FontWeight.Bold)
                                    if (report.opposingEvidence.isEmpty()) {
                                        Text("شاهد مخالف معناداری ثبت نشده است.", style = MaterialTheme.typography.bodyMedium)
                                    } else {
                                        report.opposingEvidence.forEach { ev ->
                                            Text("• ${ev.titleFa}: ${ev.detailFa}", style = MaterialTheme.typography.bodyMedium, color = BearishRose)
                                        }
                                    }
                                    if (report.unavailableMethods.isNotEmpty()) {
                                        HorizontalDivider()
                                        Text("روش‌های غیرقابل‌استفاده به‌دلیل نبود داده:", fontWeight = FontWeight.Bold)
                                        report.unavailableMethods.forEach { ev ->
                                            Text("• ${ev.titleFa}: ${ev.detailFa}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }

                                ExpandableSectionCard(
                                    title = "تحلیل چندلایه: روند، ساختار، اندیکاتورها و حجم",
                                    subtitle = "فاز بازار: ${report.marketCondition.regime.labelFa} | قدرت روند: ${report.trendAnalysis.strengthScore0To100}٪",
                                    testTag = "section_indicators_structure"
                                ) {
                                    Text(report.structureAnalysis.summaryFa, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "روند کلان/میانی/کوتاه: ${report.trendAnalysis.macroTrend.labelFa} / ${report.trendAnalysis.mediumTrend.labelFa} / ${report.trendAnalysis.shortTrend.labelFa}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        "RSI(14): ${report.indicators.rsi14?.let { "%.1f".format(it) } ?: "—"} | ATR(14): ${formatPrice(report.indicators.atr14)} | Stoch(%K): ${report.indicators.stochK?.let { "%.1f".format(it) } ?: "—"}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        "EMA20: ${formatPrice(report.indicators.ema20)} | EMA50: ${formatPrice(report.indicators.ema50)} | EMA200: ${formatPrice(report.indicators.ema200)}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        "حجم و VWAP: ${report.volumeAnalysis.limitationNoteFa} (${report.indicators.vwap?.let { formatPrice(it) } ?: report.indicators.vwapLimitationNoteFa.orEmpty()})",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (report.zones.isNotEmpty()) {
                                        HorizontalDivider()
                                        Text("نواحی کلیدی حمایت/مقاومت و عرضه/تقاضا:", fontWeight = FontWeight.Bold)
                                        report.zones.forEach { z ->
                                            Text(
                                                "• ${z.type.labelFa}: ${formatPrice(z.lowPrice)} تا ${formatPrice(z.highPrice)} (${z.touchCount} برخورد، فاصله ${"%.2f".format(z.distanceFromPricePct)}٪)",
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }
                                    }
                                    HorizontalDivider()
                                    Text(report.supplementalTools.elliottWaveNoteFa, style = MaterialTheme.typography.bodyMedium)
                                    Text(report.supplementalTools.profileAvailabilityNoteFa, style = MaterialTheme.typography.bodyMedium)
                                }

                                ExpandableSectionCard(
                                    title = "چندتایم‌فریمی، ریسک‌ها، فرض‌ها و نسخه الگوریتم",
                                    subtitle = "نسخه ${report.algorithmVersion} | اعتبار تا ${formatEpoch(report.validUntilEpochMs, symbolSpec.marketType.timezoneId)}",
                                    testTag = "section_mtf_risks"
                                ) {
                                    Text(
                                        "تایم‌فریم اصلی: ${report.primaryTimeframe.labelFa} | تایم‌فریم‌های تأییدی: ${report.confirmatoryTimeframes.joinToString("، ") { it.labelFa }.ifBlank { "ندارد" }}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (report.mtfReport.conflicts.isNotEmpty()) {
                                        report.mtfReport.conflicts.forEach { c ->
                                            Text("• تعارض: $c", style = MaterialTheme.typography.bodyMedium, color = WarningAmber)
                                        }
                                    }
                                    HorizontalDivider()
                                    Text("ریسک‌ها و محدودیت‌های داده‌ای:", fontWeight = FontWeight.Bold)
                                    report.risksAndEventsFa.forEach { r ->
                                        Text("• $r", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    HorizontalDivider()
                                    Text("فرض‌های تحلیل:", fontWeight = FontWeight.Bold)
                                    report.assumptionsFa.forEach { a ->
                                        Text("• $a", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopSignalSummaryCard(
    report: SignalReport,
    aiEnabled: Boolean,
    onRequestAiExplanation: () -> Unit,
    onCreatePaperTrade: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("signal_summary_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SignalStatusBadge(status = report.outputStatus)
                FreshnessStatusBadge(status = report.dataStatus)
            }

            Text(
                text = "جهت سناریو: ${report.scenarioDirection.labelFa} | امتیاز کیفیت شواهد: ${report.qualityBreakdown.totalScore0To100} از ۱۰۰",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = report.qualityBreakdown.limitationExplanationFa,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Text(
                    text = "احتمال موفقیت: ${report.probabilityAssessment.displayTextFa}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(10.dp)
                )
            }

            if (report.outputStatus == SignalOutputStatus.NO_SIGNAL) {
                Text(
                    text = "دلایل عدم صدور سیگنال:",
                    style = MaterialTheme.typography.labelLarge,
                    color = WarningAmber
                )
                report.rejectionOrNoSignalReasonsFa.forEach { reason ->
                    Text("• $reason", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Text(
                    text = "محدوده ورود فرضی: ${formatPrice(report.hypotheticalEntryLow)} تا ${formatPrice(report.hypotheticalEntryHigh)}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "نقطه ابطال: ${formatPrice(report.invalidationPrice)} | حد زیان فرضی: ${formatPrice(report.hypotheticalStopLoss)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BearishRose
                )
                Text(
                    text = "اهداف احتمالی (شبیه‌سازی): ${formatPrice(report.hypotheticalTarget1)} / ${formatPrice(report.hypotheticalTarget2)} | R:R = 1:${report.riskToRewardRatio?.let { "%.2f".format(it) } ?: "—"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = BullishEmerald
                )
            }

            Text(
                text = "منابع: ${report.dataSourcesLabel} | آخرین داده: ${formatEpoch(report.lastDataUpdateEpochMs, report.marketType.timezoneId)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (aiEnabled) {
                    OutlinedButton(
                        onClick = onRequestAiExplanation,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_explain_button")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                        Text("توضیح هوشمند")
                    }
                }
                Button(
                    onClick = onCreatePaperTrade,
                    enabled = report.outputStatus != SignalOutputStatus.NO_SIGNAL,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("paper_trade_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("ثبت در شبیه‌سازی")
                }
            }
        }
    }
}

@Composable
private fun AiExplanationPanel(aiState: AiExplanationState) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_explanation_panel"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "توضیح انسانی هوش مصنوعی (خلاصه‌سازی داده‌های قطعی)",
                style = MaterialTheme.typography.titleMedium
            )
            when (aiState) {
                is AiExplanationState.Idle -> Unit
                is AiExplanationState.Loading -> Text("در حال دریافت توضیح از مدل...", style = MaterialTheme.typography.bodyMedium)
                is AiExplanationState.Streaming -> Text(aiState.text, style = MaterialTheme.typography.bodyMedium)
                is AiExplanationState.Success -> Text(aiState.text, style = MaterialTheme.typography.bodyMedium)
                is AiExplanationState.Error -> Text(
                    text = aiState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
