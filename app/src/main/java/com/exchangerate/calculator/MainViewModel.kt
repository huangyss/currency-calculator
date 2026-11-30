package com.exchangerate.calculator

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.exchangerate.calculator.data.HistoryRepository
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.data.RateSnapshot
import com.exchangerate.calculator.data.RateSource
import com.exchangerate.calculator.data.RatesRepository
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.AmountInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 页面加载状态 */
sealed interface RatesUiState {
    data object Loading : RatesUiState

    /**
     * @param stale true 表示网络失败、当前展示的是兜底缓存，可能已过期
     */
    data class Success(val snapshot: RateSnapshot, val stale: Boolean = false) : RatesUiState

    data class Error(val message: String) : RatesUiState
}

/** 换算页输入状态 */
data class ConverterState(
    val amountInput: String = "100",
    val fromCode: String = "USD",
    val toCode: String = "CNY"
)

/** 走势页状态：币种、区间与已加载的序列 */
data class TrendState(
    val base: String = "USD",
    val quote: String = "CNY",
    val range: TrendRange = TrendRange.MONTH,
    val loading: Boolean = false,
    val series: RateSeries? = null,
    val stale: Boolean = false,
    val error: String? = null
)

/**
 * 主界面 ViewModel：持有换算输入与汇率数据，负责拉取/缓存/互换逻辑
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = RatesRepository(application)
    private val historyRepository = HistoryRepository(application)

    private val _uiState = MutableStateFlow<RatesUiState>(RatesUiState.Loading)
    val uiState: StateFlow<RatesUiState> = _uiState.asStateFlow()

    private val _converter = MutableStateFlow(ConverterState())
    val converter: StateFlow<ConverterState> = _converter.asStateFlow()

    /** 已有数据时的后台刷新标记（用于顶部进度指示，不打断当前内容） */
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var refreshJob: Job? = null

    /** 刷新序号：取消旧任务时旧任务的收尾不得清掉新任务的刷新标记 */
    private var refreshSeq = 0

    init {
        refresh(force = false)
    }

    fun refresh(force: Boolean = true) {
        // 新请求取代旧请求，避免慢的旧响应覆盖新数据
        refreshJob?.cancel()
        val seq = ++refreshSeq
        _isRefreshing.value = true

        refreshJob = viewModelScope.launch {
            // 已有数据时保留旧数据直到新数据到达（避免闪屏），否则先显示加载态
            if (_uiState.value !is RatesUiState.Success) {
                _uiState.value = RatesUiState.Loading
            }
            try {
                val result = repository.getRates(forceRefresh = force)
                _uiState.value = RatesUiState.Success(
                    snapshot = result.snapshot,
                    stale = result.source == RateSource.FALLBACK
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = RatesUiState.Error(e.message ?: "获取汇率失败")
            } finally {
                if (seq == refreshSeq) {
                    _isRefreshing.value = false
                }
            }
        }
    }

    fun onAmountChange(input: String) {
        AmountInput.sanitize(input)?.let { sanitized ->
            _converter.update { it.copy(amountInput = sanitized) }
        }
    }

    fun onFromChange(code: String) = _converter.update { it.copy(fromCode = code) }

    fun onToChange(code: String) = _converter.update { it.copy(toCode = code) }

    /** 互换源币种与目标币种 */
    fun swap() = _converter.update {
        it.copy(fromCode = it.toCode, toCode = it.fromCode)
    }

    // ---------------- 走势页 ----------------

    private val _trend = MutableStateFlow(TrendState())
    val trend: StateFlow<TrendState> = _trend.asStateFlow()

    private var trendJob: Job? = null

    /** 与实时汇率同理：新查询取代旧查询，序号防止旧任务的收尾覆盖新状态 */
    private var trendSeq = 0

    /** 首次进入走势页时用换算页的币种对初始化，仅生效一次 */
    private var trendInitialized = false

    /**
     * 走势页首次显示时调用：先用换算页当前的币种对初始化（更符合预期），
     * 之后用户在走势页单独切换币种与区间不再受换算页影响。
     */
    fun ensureTrendLoaded(base: String, quote: String) {
        if (!trendInitialized) {
            trendInitialized = true
            if (base != quote && (base != _trend.value.base || quote != _trend.value.quote)) {
                _trend.update { it.copy(base = base, quote = quote, series = null) }
            }
        }
        val state = _trend.value
        if (state.series == null && !state.loading && state.error == null) {
            loadTrend(force = false)
        }
    }

    // 与另一侧选中同一币种时直接互换，避免"同币种对同币种"的空走势
    fun onTrendBaseChange(code: String) {
        val state = _trend.value
        if (code == state.base) return
        _trend.update {
            if (code == it.quote) it.copy(base = code, quote = it.base, series = null)
            else it.copy(base = code, series = null)
        }
        loadTrend(force = false)
    }

    fun onTrendQuoteChange(code: String) {
        val state = _trend.value
        if (code == state.quote) return
        _trend.update {
            if (code == it.base) it.copy(quote = code, base = it.quote, series = null)
            else it.copy(quote = code, series = null)
        }
        loadTrend(force = false)
    }

    fun onTrendRangeChange(range: TrendRange) {
        if (range == _trend.value.range) return
        _trend.update { it.copy(range = range, series = null) }
        loadTrend(force = false)
    }

    /** 互换走势页的基准与目标币种 */
    fun swapTrend() {
        _trend.update { it.copy(base = it.quote, quote = it.base, series = null) }
        loadTrend(force = false)
    }

    fun reloadTrend() = loadTrend(force = true)

    private fun loadTrend(force: Boolean) {
        trendJob?.cancel()
        val seq = ++trendSeq
        val state = _trend.value
        _trend.update { it.copy(loading = true, error = null) }

        trendJob = viewModelScope.launch {
            try {
                val result = historyRepository.getSeries(state.base, state.quote, state.range, force)
                if (seq == trendSeq) {
                    _trend.update {
                        it.copy(
                            series = result.series,
                            stale = result.source == RateSource.FALLBACK,
                            loading = false
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq == trendSeq) {
                    _trend.update {
                        it.copy(loading = false, series = null, error = e.message ?: "获取历史汇率失败")
                    }
                }
            }
        }
    }
}
