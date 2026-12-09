package com.example.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CandlestickChart
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.catalog.MarketCatalog
import com.example.presentation.navigation.BacktestRoute
import com.example.presentation.navigation.DashboardRoute
import com.example.presentation.navigation.MarketsRoute
import com.example.presentation.navigation.SimulationHistoryRoute
import com.example.presentation.navigation.SymbolDetailRoute
import com.example.presentation.navigation.SystemHubRoute
import com.example.presentation.screens.BacktestScreen
import com.example.presentation.screens.DashboardScreen
import com.example.presentation.screens.MarketsScreen
import com.example.presentation.screens.SimulationAndHistoryScreen
import com.example.presentation.screens.SymbolDetailScreen
import com.example.presentation.screens.SystemHubScreen
import com.example.presentation.viewmodel.AtlasViewModel

private data class NavTab(
    val route: Any,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@Composable
fun AtlasRootApp(viewModel: AtlasViewModel) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val dashboardState by viewModel.dashboardState.collectAsStateWithLifecycle()
    val marketFilter by viewModel.selectedMarketFilter.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedSymbol by viewModel.selectedSymbol.collectAsStateWithLifecycle()
    val selectedTimeframe by viewModel.selectedTimeframe.collectAsStateWithLifecycle()
    val analysisState by viewModel.symbolAnalysisState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiExplanationState.collectAsStateWithLifecycle()
    val backtestState by viewModel.backtestState.collectAsStateWithLifecycle()
    val auditRecords by viewModel.auditRecords.collectAsStateWithLifecycle()
    val paperPositions by viewModel.paperPositions.collectAsStateWithLifecycle()
    val recentBacktests by viewModel.recentBacktests.collectAsStateWithLifecycle()
    val sourceHealth by viewModel.sourceHealth.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val feedback by viewModel.actionFeedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        feedback?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearFeedback()
        }
    }

    val tabs = remember {
        listOf(
            NavTab(DashboardRoute, "داشبورد", Icons.Outlined.Dashboard, "nav_dashboard"),
            NavTab(MarketsRoute, "بازارها", Icons.Outlined.CandlestickChart, "nav_markets"),
            NavTab(BacktestRoute, "بک‌تست", Icons.Outlined.Analytics, "nav_backtest"),
            NavTab(SimulationHistoryRoute, "شبیه‌سازی", Icons.Outlined.History, "nav_simulation"),
            NavTab(SystemHubRoute, "سیستم", Icons.Outlined.Settings, "nav_system")
        )
    }

    val isDetailRoute = currentDest?.hasRoute<SymbolDetailRoute>() == true

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && !isDetailRoute) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(DashboardRoute) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !isDetailRoute) {
                    NavigationRail {
                        tabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(DashboardRoute) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = DashboardRoute
                    ) {
                        composable<DashboardRoute> {
                            DashboardScreen(
                                state = dashboardState,
                                auditRecords = auditRecords,
                                onRefresh = { viewModel.refreshWatchlist() },
                                onOpenSymbol = { symbol ->
                                    viewModel.openAndAnalyzeSymbol(symbol)
                                    navController.navigate(SymbolDetailRoute(symbol))
                                },
                                onNavigateToMarkets = {
                                    navController.navigate(MarketsRoute) {
                                        popUpTo(DashboardRoute) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                        composable<MarketsRoute> {
                            MarketsScreen(
                                selectedFilter = marketFilter,
                                searchQuery = searchQuery,
                                snapshots = dashboardState.snapshots,
                                onFilterChange = viewModel::setMarketFilter,
                                onSearchChange = viewModel::setSearchQuery,
                                onOpenSymbol = { symbol ->
                                    viewModel.openAndAnalyzeSymbol(symbol)
                                    navController.navigate(SymbolDetailRoute(symbol))
                                }
                            )
                        }
                        composable<SymbolDetailRoute> { entry ->
                            val route = entry.toRoute<SymbolDetailRoute>()
                            val spec = MarketCatalog.findSymbol(route.symbol) ?: selectedSymbol
                            SymbolDetailScreen(
                                symbolSpec = spec,
                                selectedTimeframe = selectedTimeframe,
                                analysisState = analysisState,
                                aiState = aiState,
                                aiEnabled = settings.enableAiExplanation,
                                onBack = { navController.popBackStack() },
                                onSelectTimeframe = { tf -> viewModel.openAndAnalyzeSymbol(spec.symbol, tf) },
                                onRefreshAnalysis = { viewModel.openAndAnalyzeSymbol(spec.symbol, selectedTimeframe) },
                                onRequestAiExplanation = { report -> viewModel.requestAiExplanation(report) },
                                onCreatePaperTrade = { report -> viewModel.createPaperTrade(report) }
                            )
                        }
                        composable<BacktestRoute> {
                            BacktestScreen(
                                state = backtestState,
                                recentRuns = recentBacktests,
                                settings = settings,
                                onRunBacktest = viewModel::runBacktest
                            )
                        }
                        composable<SimulationHistoryRoute> {
                            SimulationAndHistoryScreen(
                                paperPositions = paperPositions,
                                auditRecords = auditRecords,
                                onClosePaperPosition = viewModel::closePaperPosition
                            )
                        }
                        composable<SystemHubRoute> {
                            SystemHubScreen(
                                sourceHealth = sourceHealth,
                                settings = settings,
                                onSaveSettings = viewModel::updateSettings,
                                onClearCache = viewModel::clearCache
                            )
                        }
                    }
                }
            }
        }
    }
}
