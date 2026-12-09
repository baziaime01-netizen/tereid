package com.example.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.engine.TechnicalIndicators
import com.example.domain.model.AnalysisStageProgress
import com.example.domain.model.Candle
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.PriceZone
import com.example.domain.model.SignalOutputStatus
import com.example.ui.theme.BearishRose
import com.example.ui.theme.BullishEmerald
import com.example.ui.theme.OfflineSlate
import com.example.ui.theme.WarningAmber
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min

private val TIME_FMT = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

fun formatEpoch(epochMs: Long?, timezoneId: String = "UTC"): String {
    if (epochMs == null || epochMs <= 0L) return "نامشخص"
    return runCatching {
        TIME_FMT.withZone(ZoneId.of(timezoneId)).format(Instant.ofEpochMilli(epochMs))
    }.getOrElse { "نامشخص" }
}

fun formatPrice(value: Double?): String {
    if (value == null) return "—"
    return when {
        value >= 1000.0 -> "%,.2f".format(value)
        value >= 1.0 -> "%.4f".format(value)
        else -> "%.6f".format(value)
    }
}

@Composable
fun FreshnessStatusBadge(
    status: DataFreshnessStatus,
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor) = when (status) {
        DataFreshnessStatus.LIVE -> BullishEmerald.copy(alpha = 0.16f) to BullishEmerald
        DataFreshnessStatus.DELAYED -> WarningAmber.copy(alpha = 0.16f) to WarningAmber
        DataFreshnessStatus.STALE -> BearishRose.copy(alpha = 0.14f) to BearishRose
        DataFreshnessStatus.SOURCE_OFFLINE -> OfflineSlate.copy(alpha = 0.18f) to OfflineSlate
        DataFreshnessStatus.UNAVAILABLE -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = bgColor
    ) {
        Text(
            text = status.labelFa,
            color = textColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SignalStatusBadge(
    status: SignalOutputStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (status) {
        SignalOutputStatus.SIMULATION_OPPORTUNITY -> BullishEmerald.copy(alpha = 0.18f) to BullishEmerald
        SignalOutputStatus.EDUCATIONAL_SCENARIO -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        SignalOutputStatus.NO_SIGNAL -> WarningAmber.copy(alpha = 0.18f) to WarningAmber
        SignalOutputStatus.EXPIRED -> OfflineSlate.copy(alpha = 0.18f) to OfflineSlate
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = bg
    ) {
        Text(
            text = status.labelFa,
            color = fg,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun RealProgressBanner(
    progress: AnalysisStageProgress,
    modifier: Modifier = Modifier
) {
    val ratio = if (progress.totalSteps > 0) {
        progress.currentStep.toFloat() / progress.totalSteps.toFloat()
    } else 0f

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("real_progress_banner"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = progress.stageLabelFa,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "مرحله ${progress.currentStep} از ${progress.totalSteps}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            LinearProgressIndicator(
                progress = { ratio.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ExpandableSectionCard(
    title: String,
    subtitle: String? = null,
    initiallyExpanded: Boolean = false,
    testTag: String,
    content: @Composable ColumnScope.() -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "بستن بخش $title" else "باز کردن بخش $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun CandlestickChartCanvas(
    candles: List<Candle>,
    zones: List<PriceZone>,
    invalidationPrice: Double?,
    targetPrice: Double?,
    modifier: Modifier = Modifier
) {
    val visible = remember(candles) { candles.takeLast(60) }
    if (visible.isEmpty()) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .height(200.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null)
                    Text(
                        text = "داده کندلی معتبر برای رسم نمودار در دسترس نیست.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        return
    }

    val ema20 = remember(candles) { TechnicalIndicators.emaSeries(candles.map { it.close }, 20).takeLast(visible.size) }
    val ema50 = remember(candles) { TechnicalIndicators.emaSeries(candles.map { it.close }, 50).takeLast(visible.size) }
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
    val ema20Color = MaterialTheme.colorScheme.tertiary
    val ema50Color = MaterialTheme.colorScheme.secondary

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("candlestick_chart_canvas"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val minPrice = remember(visible, invalidationPrice, targetPrice) {
                val baseMin = visible.minOf { it.low }
                listOfNotNull(baseMin, invalidationPrice, targetPrice).minOrNull() ?: baseMin
            }
            val maxPrice = remember(visible, invalidationPrice, targetPrice) {
                val baseMax = visible.maxOf { it.high }
                listOfNotNull(baseMax, invalidationPrice, targetPrice).maxOrNull() ?: baseMax
            }
            val range = (maxPrice - minPrice).coerceAtLeast(1e-9)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "سقف: ${formatPrice(maxPrice)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${visible.size} کندل اخیر (چپ به راست زمانی)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "کف: ${formatPrice(minPrice)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            ) {
                val w = size.width
                val h = size.height
                fun priceToY(p: Double): Float {
                    val norm = ((p - minPrice) / range).toFloat().coerceIn(0f, 1f)
                    return h - (norm * (h - 12f)) - 6f
                }

                // Subtle horizontal grid
                for (step in 1..3) {
                    val y = h * step / 4f
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                }

                // Highlight top 2 nearest zones
                zones.take(2).forEach { z ->
                    val topY = priceToY(z.highPrice)
                    val botY = priceToY(z.lowPrice)
                    val zColor = if (z.highPrice > visible.last().close) {
                        BearishRose.copy(alpha = 0.08f)
                    } else {
                        BullishEmerald.copy(alpha = 0.08f)
                    }
                    drawRect(
                        color = zColor,
                        topLeft = Offset(0f, min(topY, botY)),
                        size = Size(w, max(4f, kotlin.math.abs(botY - topY)))
                    )
                }

                // Invalidation & Target dashed lines
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                invalidationPrice?.let { inv ->
                    val y = priceToY(inv)
                    drawLine(BearishRose, Offset(0f, y), Offset(w, y), strokeWidth = 2f, pathEffect = dashEffect)
                }
                targetPrice?.let { tp ->
                    val y = priceToY(tp)
                    drawLine(BullishEmerald, Offset(0f, y), Offset(w, y), strokeWidth = 2f, pathEffect = dashEffect)
                }

                // Candles (strictly chronological left-to-right)
                val stepW = w / visible.size.coerceAtLeast(1)
                val bodyW = (stepW * 0.62f).coerceAtLeast(2f)

                visible.forEachIndexed { idx, c ->
                    val cx = idx * stepW + stepW / 2f
                    val yHigh = priceToY(c.high)
                    val yLow = priceToY(c.low)
                    val yOpen = priceToY(c.open)
                    val yClose = priceToY(c.close)
                    val color = if (c.close >= c.open) BullishEmerald else BearishRose
                    val alpha = if (c.isClosed) 1f else 0.45f

                    drawLine(
                        color = color.copy(alpha = alpha),
                        start = Offset(cx, yHigh),
                        end = Offset(cx, yLow),
                        strokeWidth = 1.6f
                    )
                    val top = min(yOpen, yClose)
                    val bodyH = max(2f, kotlin.math.abs(yClose - yOpen))
                    drawRect(
                        color = color.copy(alpha = alpha),
                        topLeft = Offset(cx - bodyW / 2f, top),
                        size = Size(bodyW, bodyH)
                    )
                }

                // EMA20 & EMA50 curves
                fun drawEmaPath(series: List<Double?>, color: Color) {
                    val path = Path()
                    var started = false
                    series.forEachIndexed { idx, v ->
                        if (v != null) {
                            val x = idx * stepW + stepW / 2f
                            val y = priceToY(v)
                            if (!started) {
                                path.moveTo(x, y)
                                started = true
                            } else {
                                path.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(path = path, color = color, style = Stroke(width = 2.2f))
                    }
                }
                drawEmaPath(ema20, ema20Color)
                drawEmaPath(ema50, ema50Color)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("— EMA20", style = MaterialTheme.typography.labelMedium, color = ema20Color)
                Text("— EMA50", style = MaterialTheme.typography.labelMedium, color = ema50Color)
                if (invalidationPrice != null) {
                    Text("--- ابطال", style = MaterialTheme.typography.labelMedium, color = BearishRose)
                }
                if (targetPrice != null) {
                    Text("--- هدف فرضی", style = MaterialTheme.typography.labelMedium, color = BullishEmerald)
                }
            }
        }
    }
}
