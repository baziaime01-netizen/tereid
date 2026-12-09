package com.example.presentation.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.catalog.MarketCatalog
import com.example.domain.model.DataFreshnessStatus
import com.example.domain.model.MarketDataSnapshot
import com.example.domain.model.MarketType
import com.example.domain.model.SignalAuditRecord
import com.example.domain.model.SymbolSpec
import com.example.presentation.components.FreshnessStatusBadge
import com.example.presentation.components.RealProgressBanner
import com.example.presentation.components.formatEpoch
import com.example.presentation.components.formatPrice
import com.example.presentation.viewmodel.DashboardUiState

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    auditRecords: List<SignalAuditRecord>,
    onRefresh: () -> Unit,
    onOpenSymbol: (String) -> Unit,
    onNavigateToMarkets: () -> Unit
) {
    val activeSymbols = remember { MarketCatalog.symbols.filter { it.isPublicFeedSupported } }
    val unavailableCount = remember { MarketCatalog.symbols.count { !it.isPublicFeedSupported } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "ATLAS AI TRADER",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "آخرین به‌روزرسانی: ${formatEpoch(state.lastRefreshEpochMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("dashboard_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "به‌روزرسانی داده‌های بازار"
                        )
                    }
                }

                // Educational / Non-execution disclaimer banner
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "نسخه تحلیل، بک‌تست و شبیه‌سازی: هیچ سفارش واقعی، اتصال کارگزاری یا وعده سود تضمینی وجود ندارد.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                state.progress?.let { prog ->
                    RealProgressBanner(progress = prog)
                }

                state.errorMessageFa?.let { err ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Quick Overview Counters
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryStatTile(
                        title = "نمادهای دارای فید عمومی",
                        value = "${activeSymbols.size}",
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatTile(
                        title = "بازارهای نیازمند لایسنس",
                        value = "$unavailableCount",
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatTile(
                        title = "گزارش‌های ثبت‌شده",
                        value = "${auditRecords.size}",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "پایش بازارهای دارای منبع معتبر",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    FilledTonalButton(
                        onClick = onNavigateToMarkets,
                        modifier = Modifier.testTag("dashboard_all_markets_btn")
                    ) {
                        Text("همه بازارها")
                    }
                }
            }
        }

        items(activeSymbols, key = { it.symbol }) { spec ->
            val snap = state.snapshots[spec.symbol]
            SymbolWatchlistCard(
                spec = spec,
                snapshot = snap,
                onClick = { onOpenSymbol(spec.symbol) },
                modifier = Modifier.widthIn(max = 760.dp)
            )
        }
    }
}

@Composable
private fun SummaryStatTile(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MarketsScreen(
    selectedFilter: MarketType?,
    searchQuery: String,
    snapshots: Map<String, MarketDataSnapshot>,
    onFilterChange: (MarketType?) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenSymbol: (String) -> Unit
) {
    val filteredSymbols = remember(selectedFilter, searchQuery) {
        MarketCatalog.symbols.filter { spec ->
            val matchesMarket = selectedFilter == null || spec.marketType == selectedFilter
            val matchesQuery = searchQuery.isBlank() ||
                spec.symbol.contains(searchQuery, ignoreCase = true) ||
                spec.displayNameFa.contains(searchQuery, ignoreCase = true)
            matchesMarket && matchesQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("markets_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Column(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "فهرست بازارها و نمادها",
                    style = MaterialTheme.typography.headlineSmall
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("markets_search_input"),
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    label = { Text("جست‌وجوی نماد یا نام (مثلاً BTCUSDT یا EURUSD)") },
                    singleLine = true
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedFilter == null,
                        onClick = { onFilterChange(null) },
                        label = { Text("همه") },
                        modifier = Modifier.testTag("filter_all")
                    )
                    MarketType.entries.forEach { mt ->
                        FilterChip(
                            selected = selectedFilter == mt,
                            onClick = { onFilterChange(mt) },
                            label = { Text(mt.titleFa) },
                            modifier = Modifier.testTag("filter_${mt.name.lowercase()}")
                        )
                    }
                }
            }
        }

        items(filteredSymbols, key = { it.symbol }) { spec ->
            SymbolWatchlistCard(
                spec = spec,
                snapshot = snapshots[spec.symbol],
                onClick = { onOpenSymbol(spec.symbol) },
                modifier = Modifier.widthIn(max = 760.dp)
            )
        }
    }
}

@Composable
private fun SymbolWatchlistCard(
    spec: SymbolSpec,
    snapshot: MarketDataSnapshot?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = when {
        !spec.isPublicFeedSupported -> DataFreshnessStatus.UNAVAILABLE
        snapshot != null -> snapshot.freshnessStatus
        else -> DataFreshnessStatus.DELAYED
    }
    val lastClosed = snapshot?.candles?.lastOrNull { it.isClosed }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("symbol_card_${spec.symbol}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (spec.isPublicFeedSupported) Icons.Outlined.CandlestickChart else Icons.Outlined.WarningAmber,
                        contentDescription = null,
                        tint = if (spec.isPublicFeedSupported) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = "${spec.symbol} — ${spec.displayNameFa}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${spec.marketType.titleFa} • ${spec.primarySourceName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FreshnessStatusBadge(status = status)
            }

            if (!spec.isPublicFeedSupported) {
                Text(
                    text = spec.unavailableReasonFa ?: "داده در دسترس نیست",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (lastClosed != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "آخرین بسته: ${formatPrice(lastClosed.close)} ${spec.priceUnit}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = formatEpoch(snapshot?.lastUpdatedEpochMs, spec.marketType.timezoneId),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                snapshot?.anomalyWarningFa?.let { warn ->
                    Text(
                        text = warn,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "برای دریافت داده واقعی و تحلیل چندتایم‌فریمی لمس کنید.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
