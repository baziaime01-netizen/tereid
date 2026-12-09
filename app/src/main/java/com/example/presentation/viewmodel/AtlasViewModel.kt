package com.example.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiExplanationState
import com.example.data.ai.AtlasAiExplainer
import com.example.data.catalog.MarketCatalog
import com.example.data.repository.AtlasRepository
import com.example.domain.model.AnalysisStageProgress
import com.example.domain.model.AtlasUserSettings
import com.example.domain.model.BacktestConfig
import com.example.domain.model.BacktestMetrics
import com.example.domain.model.MarketDataSnapshot
import com.example.domain.model.MarketType
import com.example.domain.model.PaperPosition
import com.example.domain.model.SignalAuditRecord
import com.example.domain.model.SignalReport
import com.example.domain.model.SourceHealthStatus
import com.example.domain.model.SymbolSpec
import com.example.domain.model.Timeframe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SymbolAnalysisUiState {
    data object Idle : SymbolAnalysisUiState
    data class Loading(val progress: AnalysisStageProgress) : SymbolAnalysisUiState
    data class Ready(val snapshot: MarketDataSnapshot, val report: SignalReport?) : SymbolAnalysisUiState
    data class Error(val messageFa: String) : SymbolAnalysisUiState
}

sealed interface BacktestUiState {
    data object Idle : BacktestUiState
    data object Running : BacktestUiState
    data class Success(val metrics: BacktestMetrics) : BacktestUiState
    data class Error(val messageFa: String) : BacktestUiState
}

data class DashboardUiState(
    val isRefreshing: Boolean = false,
    val progress: AnalysisStageProgress? = null,
    val snapshots: Map<String, MarketDataSnapshot> = emptyMap(),
    val lastRefreshEpochMs: Long? = null,
    val errorMessageFa: String? = null
)

class AtlasViewModel(
    private val repository: AtlasRepository,
    private val aiExplainer: AtlasAiExplainer
) : ViewModel() {

    private val _dashboardState = MutableStateFlow(DashboardUiState())
    val dashboardState: StateFlow<DashboardUiState> = _dashboardState.asStateFlow()

    private val _selectedMarketFilter = MutableStateFlow<MarketType?>(null)
    val selectedMarketFilter: StateFlow<MarketType?> = _selectedMarketFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedSymbol = MutableStateFlow(MarketCatalog.symbols.first())
    val selectedSymbol: StateFlow<SymbolSpec> = _selectedSymbol.asStateFlow()

    private val _selectedTimeframe = MutableStateFlow(Timeframe.H4)
    val selectedTimeframe: StateFlow<Timeframe> = _selectedTimeframe.asStateFlow()

    private val _symbolAnalysisState = MutableStateFlow<SymbolAnalysisUiState>(SymbolAnalysisUiState.Idle)
    val symbolAnalysisState: StateFlow<SymbolAnalysisUiState> = _symbolAnalysisState.asStateFlow()

    private val _aiExplanationState = MutableStateFlow<AiExplanationState>(AiExplanationState.Idle)
    val aiExplanationState: StateFlow<AiExplanationState> = _aiExplanationState.asStateFlow()

    private val _backtestState = MutableStateFlow<BacktestUiState>(BacktestUiState.Idle)
    val backtestState: StateFlow<BacktestUiState> = _backtestState.asStateFlow()

    private val _actionFeedback = MutableStateFlow<String?>(null)
    val actionFeedback: StateFlow<String?> = _actionFeedback.asStateFlow()

    val sourceHealth: StateFlow<List<SourceHealthStatus>> = repository.sourceHealth

    val auditRecords: StateFlow<List<SignalAuditRecord>> = repository.auditRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paperPositions: StateFlow<List<PaperPosition>> = repository.paperPositions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentBacktests: StateFlow<List<BacktestMetrics>> = repository.recentBacktests
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userSettings: StateFlow<AtlasUserSettings> = repository.userSettings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AtlasUserSettings())

    private var refreshJob: Job? = null
    private var analysisJob: Job? = null
    private var aiJob: Job? = null

    init {
        refreshWatchlist()
    }

    fun setMarketFilter(marketType: MarketType?) {
        _selectedMarketFilter.value = marketType
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearFeedback() {
        _actionFeedback.value = null
    }

    fun refreshWatchlist() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val watchlist = MarketCatalog.symbols.filter { it.isPublicFeedSupported }.take(6)
            _dashboardState.value = _dashboardState.value.copy(
                isRefreshing = true,
                errorMessageFa = null,
                progress = AnalysisStageProgress(0, watchlist.size, "آماده‌سازی دریافت داده بازارهای فعال")
            )
            val updated = _dashboardState.value.snapshots.toMutableMap()
            try {
                watchlist.forEachIndexed { idx, spec ->
                    val tf = if (spec.marketType == MarketType.FOREX) Timeframe.D1 else Timeframe.H4
                    _dashboardState.value = _dashboardState.value.copy(
                        progress = AnalysisStageProgress(idx + 1, watchlist.size, "به‌روزرسانی ${spec.symbol}")
                    )
                    val snap = repository.fetchMarketSnapshot(spec, tf, limit = 120)
                    updated[spec.symbol] = snap
                    _dashboardState.value = _dashboardState.value.copy(snapshots = updated.toMap())
                }
                _dashboardState.value = _dashboardState.value.copy(
                    isRefreshing = false,
                    progress = null,
                    lastRefreshEpochMs = System.currentTimeMillis()
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dashboardState.value = _dashboardState.value.copy(
                    isRefreshing = false,
                    progress = null,
                    errorMessageFa = e.localizedMessage ?: "خطا در به‌روزرسانی داشبورد"
                )
            }
        }
    }

    fun openAndAnalyzeSymbol(symbol: String, timeframe: Timeframe? = null) {
        val spec = MarketCatalog.findSymbol(symbol) ?: return
        _selectedSymbol.value = spec
        val effectiveTf = when {
            timeframe != null && spec.marketType == MarketType.FOREX && timeframe != Timeframe.D1 && timeframe != Timeframe.W1 -> Timeframe.D1
            timeframe != null -> timeframe
            spec.marketType == MarketType.FOREX -> Timeframe.D1
            else -> userSettings.value.defaultTimeframe
        }
        _selectedTimeframe.value = effectiveTf
        _aiExplanationState.value = AiExplanationState.Idle

        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _symbolAnalysisState.value = SymbolAnalysisUiState.Loading(
                AnalysisStageProgress(1, 5, "شروع بررسی ${spec.symbol}...")
            )
            try {
                val (snap, report) = repository.runFullSymbolAnalysis(spec, effectiveTf) { progress ->
                    _symbolAnalysisState.value = SymbolAnalysisUiState.Loading(progress)
                }
                _symbolAnalysisState.value = SymbolAnalysisUiState.Ready(snap, report)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _symbolAnalysisState.value = SymbolAnalysisUiState.Error(
                    e.localizedMessage ?: "خطا در اجرای تحلیل نماد"
                )
            }
        }
    }

    fun requestAiExplanation(report: SignalReport) {
        aiJob?.cancel()
        aiJob = viewModelScope.launch {
            try {
                aiExplainer.explainReportStream(report).collect { state ->
                    _aiExplanationState.value = state
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiExplanationState.value = AiExplanationState.Error(
                    e.localizedMessage ?: "خطا در تولید توضیح هوشمند"
                )
            }
        }
    }

    fun runBacktest(symbol: String, timeframe: Timeframe, feeBps: Double, spreadBps: Double, slippageBps: Double) {
        val spec = MarketCatalog.findSymbol(symbol) ?: return
        viewModelScope.launch {
            _backtestState.value = BacktestUiState.Running
            try {
                val cfg = BacktestConfig(
                    symbol = spec.symbol,
                    timeframe = timeframe,
                    feeBpsPerSide = feeBps,
                    spreadBps = spreadBps,
                    slippageBps = slippageBps
                )
                val res = repository.runAndStoreBacktest(spec, cfg)
                if (res.isSuccess) {
                    _backtestState.value = BacktestUiState.Success(res.getOrThrow())
                } else {
                    _backtestState.value = BacktestUiState.Error(
                        res.exceptionOrNull()?.localizedMessage ?: "اجرای بک‌تست ناموفق بود"
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _backtestState.value = BacktestUiState.Error(e.localizedMessage ?: "خطا در بک‌تست")
            }
        }
    }

    fun createPaperTrade(report: SignalReport) {
        viewModelScope.launch {
            val res = repository.openPaperPositionFromReport(report)
            _actionFeedback.value = if (res.isSuccess) {
                "سناریو با موفقیت در دفتر شبیه‌سازی (Paper Trade) ثبت شد."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "امکان ثبت شبیه‌سازی وجود ندارد."
            }
        }
    }

    fun closePaperPosition(position: PaperPosition) {
        viewModelScope.launch {
            val currentSnap = _dashboardState.value.snapshots[position.symbol]
            val price = currentSnap?.candles?.lastOrNull()?.close ?: position.entryPrice
            repository.closePaperPositionManually(position, price)
            _actionFeedback.value = "موقعیت شبیه‌سازی ${position.symbol} بسته شد."
        }
    }

    fun updateSettings(settings: AtlasUserSettings) {
        viewModelScope.launch {
            repository.saveSettings(settings)
            _actionFeedback.value = "تنظیمات ذخیره شد."
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearCandleCache()
            _actionFeedback.value = "کش کندل‌های محلی پاک‌سازی شد."
        }
    }

    class Factory(
        private val repository: AtlasRepository,
        private val aiExplainer: AtlasAiExplainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AtlasViewModel(repository, aiExplainer) as T
        }
    }
}
