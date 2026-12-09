package com.example.presentation.screens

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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.MarketType
import com.example.domain.model.SourceHealthStatus
import com.example.presentation.components.FreshnessStatusBadge
import com.example.presentation.components.formatEpoch

@Composable
fun SystemHubScreen(
    sourceHealth: List<SourceHealthStatus>,
    settings: AtlasUserSettings,
    onSaveSettings: (AtlasUserSettings) -> Unit,
    onClearCache: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("system_hub_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("منابع داده، کتابخانه روش‌ها و تنظیمات", style = MaterialTheme.typography.headlineSmall)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        modifier = Modifier.testTag("tab_source_health")
                    ) { Text("سلامت منابع") }
                    SegmentedButton(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        modifier = Modifier.testTag("tab_methods_lib")
                    ) { Text("روش‌ها و منابع") }
                    SegmentedButton(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        modifier = Modifier.testTag("tab_settings")
                    ) { Text("تنظیمات") }
                }
            }
        }

        when (selectedTab) {
            0 -> {
                items(sourceHealth, key = { it.sourceId }) { src ->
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
                                Text(src.sourceName, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                FreshnessStatusBadge(status = src.status)
                            }
                            Text("سیاست محدودیت نرخ: ${src.rateLimitNoteFa}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "آخرین موفقیت: ${formatEpoch(src.lastSuccessEpochMs)} | تأخیر: ${src.lastLatencyMs?.let { "$it ms" } ?: "—"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            src.lastErrorSafe?.let { err ->
                                Text("توضیح وضعیت: $err", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            1 -> {
                item {
                    Card(
                        modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("کتابخانه روش‌ها، قوانین گیت و شفافیت محدودیت‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "• گروه‌بندی شواهد هم‌بسته: اسیلاتورهای RSI، Stochastic و MACD در یک گروه واحد شمارش می‌شوند تا امتیاز تأیید به‌طور مصنوعی چند برابر نشود.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "• شکست ساختار (BOS/CHoCH): تنها با بسته‌شدن قطعی کندل بالای سقف یا پایین کف معتبر تأیید می‌شود و کندل جاری باز در نتیجه قطعی دخالت داده نمی‌شود.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "• جداسازی امتیاز و احتمال: امتیاز ۰ تا ۱۰۰ کیفیت شواهد، هرگز به‌معنای درصد موفقیت نیست. احتمال موفقیت تا زمان وجود حداقل ۳۰ نمونه خارج از نمونه و کالیبراسیون معتبر نمایش داده نمی‌شود.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            HorizontalDivider()
                            Text("مشخصات بازارها:", fontWeight = FontWeight.Bold)
                            MarketType.entries.forEach { mt ->
                                Text(
                                    "• ${mt.titleFa}: ${mt.tradingHoursFa} | ${mt.holidayRuleFa} | منطقه زمانی: ${mt.timezoneId}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
            2 -> {
                item {
                    SettingsPanel(
                        settings = settings,
                        onSave = onSaveSettings,
                        onClearCache = onClearCache,
                        modifier = Modifier.widthIn(max = 780.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsPanel(
    settings: AtlasUserSettings,
    onSave: (AtlasUserSettings) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var aiEnabled by remember(settings) { mutableStateOf(settings.enableAiExplanation) }
    var minScore by remember(settings) { mutableIntStateOf(settings.minQualityScoreThreshold) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("تنظیمات موتور تصمیم‌گیری و هزینه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("توضیح هوشمند (Firebase AI Logic)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "خلاصه‌سازی انسانی گزارش تحلیلی بدون تولید اعداد ساختگی",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = aiEnabled,
                    onCheckedChange = { aiEnabled = it },
                    modifier = Modifier.testTag("settings_ai_switch")
                )
            }

            HorizontalDivider()
            Text("حداقل آستانه امتیاز کیفیت برای صدور سناریو: $minScore از ۱۰۰", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(55, 60, 70, 75).forEach { threshold ->
                    OutlinedButton(
                        onClick = { minScore = threshold },
                        modifier = Modifier.testTag("threshold_btn_$threshold")
                    ) {
                        Text("$threshold")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onSave(
                            settings.copy(
                                enableAiExplanation = aiEnabled,
                                minQualityScoreThreshold = minScore
                            )
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_save_button")
                ) {
                    Text("ذخیره تنظیمات")
                }
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_clear_cache_button")
                ) {
                    Text("پاک‌کردن کش")
                }
            }
        }
    }
}
