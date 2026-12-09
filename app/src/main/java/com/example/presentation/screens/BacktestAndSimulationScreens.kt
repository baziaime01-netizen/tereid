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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.catalog.MarketCatalog
import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.AuditOutcomeStatus
import com.example.domain.model.BacktestMetrics
import com.example.domain.model.MarketType
import com.example.domain.model.PaperPosition
import com.example.domain.model.PaperPositionStatus
import com.example.domain.model.SignalAuditRecord
import com.example.domain.model.Timeframe
import com.example.presentation.components.SignalStatusBadge
import com.example.presentation.components.formatEpoch
import com.example.presentation.components.formatPrice
import com.example.presentation.viewmodel.BacktestUiState
import com.example.ui.theme.BearishRose
import com.example.ui.theme.BullishEmerald

@Composable
fun BacktestScreen(
    state: BacktestUiState,
    recentRuns: List<BacktestMetrics>,
    settings: AtlasUserSettings,
    onRunBacktest: (String, Timeframe, Double, Double, Double) -> Unit
) {
    val supportedSymbols = remember { MarketCatalog.symbols.filter { it.isPublicFeedSupported } }
    var selectedSymbol by rememberSaveable { mutableStateOf(supportedSymbols.first().symbol) }
    var selectedTimeframe by rememberSaveable { mutableStateOf(Timeframe.H4) }

    val activeSpec = MarketCatalog.findSymbol(selectedSymbol)
    val allowedTimeframes = if (activeSpec?.marketType == MarketType.FOREX) {
        listOf(Timeframe.D1, Timeframe.W1)
    } else {
        listOf(Timeframe.M15, Timeframe.H1, Timeframe.H4, Timeframe.D1)
    }
    if (selectedTimeframe !in allowedTimeframes) {
        selectedTimeframe = allowedTimeframes.first()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("backtest_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Card(
                modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("بک‌تست علمی و اعتبارسنجی Walk-Forward", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "اجرای علیتی (Causal) کندل‌به‌کندل بدون Look-ahead Bias، با تفکیک آموزش/اعتبارسنجی/آزمون و کسر کارمزد (${settings.feeBpsPerSide} bps دوطرفه)، اسپرد (${settings.spreadBps} bps) و لغزش (${settings.slippageBps} bps).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        supportedSymbols.forEach { spec ->
                            FilterChip(
                                selected = spec.symbol == selectedSymbol,
                                onClick = { selectedSymbol = spec.symbol },
                                label = { Text(spec.symbol) },
                                modifier = Modifier.testTag("bt_symbol_${spec.symbol}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        allowedTimeframes.forEach { tf ->
                            FilterChip(
                                selected = tf == selectedTimeframe,
                                onClick = { selectedTimeframe = tf },
                                label = { Text(tf.labelFa) },
                                modifier = Modifier.testTag("bt_tf_${tf.code}")
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onRunBacktest(
                                selectedSymbol,
                                selectedTimeframe,
                                settings.feeBpsPerSide,
                                settings.spreadBps,
                                settings.slippageBps
                            )
                        },
                        enabled = state !is BacktestUiState.Running,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_backtest_button")
                    ) {
                        Text(if (state is BacktestUiState.Running) "در حال اجرای شبیه‌سازی تاریخی..." else "اجرای بک‌تست روی داده واقعی")
                    }

                    if (state is BacktestUiState.Running) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (state is BacktestUiState.Error) {
                        Text(state.messageFa, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (state is BacktestUiState.Success) {
            item {
                BacktestMetricsCard(metrics = state.metrics, modifier = Modifier.widthIn(max = 780.dp))
            }
        }

        if (recentRuns.isNotEmpty()) {
            item {
                Text(
                    text = "بک‌تست‌های ذخیره‌شده اخیر",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth()
                )
            }
            items(recentRuns.take(5)) { run ->
                BacktestMetricsCard(metrics = run, modifier = Modifier.widthIn(max = 780.dp))
            }
        }
    }
}

@Composable
private fun BacktestMetricsCard(metrics: BacktestMetrics, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("backtest_metrics_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "${metrics.symbol} (${metrics.timeframe.labelFa}) — ${metrics.algorithmVersion}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "بازه و نمونه: ${metrics.testRangeLabel}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "تعریف برد: ${metrics.winDefinitionFa}",
                style = MaterialTheme.typography.bodyMedium
            )
            HorizontalDivider()
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("کل سیگنال‌ها: ${metrics.totalSignals}", style = MaterialTheme.typography.bodyMedium)
                Text("درصد برد: ${"%.1f".format(metrics.winRatePct)}٪", style = MaterialTheme.typography.bodyMedium)
                Text("Profit Factor: ${"%.2f".format(metrics.profitFactor)}", style = MaterialTheme.typography.bodyMedium)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Expectancy: ${"%.2f".format(metrics.expectancyPct)}٪", style = MaterialTheme.typography.bodyMedium)
                Text("Max DD: ${"%.2f".format(metrics.maxDrawdownPct)}٪", style = MaterialTheme.typography.bodyMedium, color = BearishRose)
                Text(
                    text = "بازده خالص: ${"%.2f".format(metrics.netReturnAfterCostsPct)}٪",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (metrics.netReturnAfterCostsPct >= 0) BullishEmerald else BearishRose
                )
            }
            Text(
                text = "میانگین سود: ${"%.2f".format(metrics.avgWinPct)}٪ | میانگین زیان: ${"%.2f".format(metrics.avgLossPct)}٪ | میانگین نگهداری: ${"%.1f".format(metrics.avgHoldingHours)} ساعت",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (metrics.foldSummaries.isNotEmpty()) {
                HorizontalDivider()
                Text("خلاصه Walk-Forward:", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                metrics.foldSummaries.forEach { fold ->
                    Text(
                        text = "• Fold ${fold.foldIndex}: ${fold.testTrades} معامله | برد ${"%.1f".format(fold.testWinRatePct)}٪ | خالص ${"%.2f".format(fold.testNetReturnPct)}٪",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Text(
                text = "کنترل Look-ahead Bias: ${if (metrics.lookAheadBiasPrevented) "فعال" else "خیر"} | ${metrics.survivorshipNoteFa}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun SimulationAndHistoryScreen(
    paperPositions: List<PaperPosition>,
    auditRecords: List<SignalAuditRecord>,
    onClosePaperPosition: (PaperPosition) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("simulation_history_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("شبیه‌سازی معاملاتی و دفتر خودارزیابی", style = MaterialTheme.typography.headlineSmall)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.testTag("tab_paper_trading")
                    ) {
                        Text("شبیه‌سازی (${paperPositions.size})")
                    }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.testTag("tab_audit_history")
                    ) {
                        Text("تاریخچه و عملکرد (${auditRecords.size})")
                    }
                }
            }
        }

        if (selectedTab == 0) {
            if (paperPositions.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        text = "هنوز هیچ موقعیت شبیه‌سازی (Paper Trade) ثبت نشده است. از صفحه جزئیات نماد و گزارش تحلیل معتبر می‌توانید سناریو را شبیه‌سازی کنید."
                    )
                }
            } else {
                items(paperPositions, key = { it.id }) { pos ->
                    Card(
                        modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${pos.symbol} (${pos.direction.labelFa})", fontWeight = FontWeight.Bold)
                                Text(pos.status.labelFa, style = MaterialTheme.typography.labelLarge)
                            }
                            Text(
                                text = "ورود فرضی: ${formatPrice(pos.entryPrice)} | حد زیان: ${formatPrice(pos.stopLoss)} | هدف: ${formatPrice(pos.targetPrice)}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "${pos.noteFa} | نسخه: ${pos.algorithmVersion}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            pos.realizedPnlPct?.let { pnl ->
                                Text(
                                    text = "نتیجه شبیه‌سازی: ${"%.2f".format(pnl)}٪",
                                    color = if (pnl >= 0) BullishEmerald else BearishRose,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (pos.status == PaperPositionStatus.OPEN) {
                                OutlinedButton(
                                    onClick = { onClosePaperPosition(pos) },
                                    modifier = Modifier.testTag("close_paper_${pos.id}")
                                ) {
                                    Text("بستن دستی شبیه‌سازی")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (auditRecords.isEmpty()) {
                item {
                    EmptyLedgerCard(
                        text = "دفتر کل خودارزیابی (Audit Log) هنوز خالی است. تمام تحلیل‌ها شامل «عدم صدور سیگنال» به‌صورت غیرقابل‌حذف در این بخش ثبت می‌شوند."
                    )
                }
            } else {
                item {
                    val total = auditRecords.size
                    val noSignals = auditRecords.count { it.outcomeStatus == AuditOutcomeStatus.NO_SIGNAL_RECORDED }
                    val targets = auditRecords.count { it.outcomeStatus == AuditOutcomeStatus.TARGET_REACHED }
                    val stops = auditRecords.count { it.outcomeStatus == AuditOutcomeStatus.STOP_HIT }
                    Surface(
                        modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = "خلاصه ثبت‌شده (غیرقابل بازنویسی): کل $total | عدم صدور سیگنال $noSignals | هدف $targets | حد زیان $stops",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                items(auditRecords, key = { it.signalId }) { rec ->
                    Card(
                        modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${rec.symbol} (${rec.timeframe.labelFa})", fontWeight = FontWeight.Bold)
                                SignalStatusBadge(status = rec.outputStatus)
                            }
                            Text(
                                text = "وضعیت خودارزیابی: ${rec.outcomeStatus.labelFa} | امتیاز کیفیت: ${rec.qualityScore}/100",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "شناسه: ${rec.signalId} | زمان: ${formatEpoch(rec.createdAtEpochMs)} | نسخه: ${rec.algorithmVersion}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyLedgerCard(text: String) {
    Card(
        modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(18.dp))
    }
}
