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

/** 走势区状态：币种对跟随换算页，这里只保存区间与已加载的序列 */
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

    // 走势状态需在 init 之前初始化：init 会立即按换算页币种对拉取一次走势
    private val _trend = MutableStateFlow(TrendState())
    val trend: StateFlow<TrendState> = _trend.asStateFlow()

    private var trendJob: Job? = null

    /** 与实时汇率同理：新查询取代旧查询，序号防止旧任务的收尾覆盖新状态 */
    private var trendSeq = 0

    init {
        refresh(force = false)
        syncTrendWithConverter()
    }

    fun refresh(force: Boolean = true) {
        // 新请求取代旧请求，避免慢的旧响应覆盖新数据
        refreshJob?.cancel()
        val seq = ++refreshSeq
        _isRefreshing.value = true

        // 用户手动刷新时走势一并更新；首次加载由 syncTrendWithConverter 负责，避免重复请求
        if (force && _trend.value.series != null) {
            reloadTrend()
        }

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

    fun onFromChange(code: String) {
        _converter.update { it.copy(fromCode = code) }
        syncTrendWithConverter()
    }

    fun onToChange(code: String) {
        _converter.update { it.copy(toCode = code) }
        syncTrendWithConverter()
    }

    /** 互换源币种与目标币种，走势随之切换 */
    fun swap() {
        _converter.update { it.copy(fromCode = it.toCode, toCode = it.fromCode) }
        syncTrendWithConverter()
    }

    // ---------------- 汇率走势（嵌入换算页） ----------------

    /** 换算页币种变化后，走势跟着换成同一币种对 */
    private fun syncTrendWithConverter() {
        val converter = _converter.value
        val state = _trend.value

        // 同一币种没有汇率走势，直接清空并给出提示
        if (converter.fromCode == converter.toCode) {
            trendJob?.cancel()
            trendSeq++
            _trend.value = state.copy(
                base = converter.fromCode,
                quote = converter.toCode,
                loading = false,
                series = null,
                stale = false,
                error = null
            )
            return
        }

        if (state.base == converter.fromCode &&
            state.quote == converter.toCode &&
            (state.series != null || state.loading)
        ) {
            return
        }
        loadTrend(converter.fromCode, converter.toCode, force = false)
    }

    fun onTrendRangeChange(range: TrendRange) {
        if (range == _trend.value.range) return
        _trend.update { it.copy(range = range) }
        val converter = _converter.value
        if (converter.fromCode == converter.toCode) return
        loadTrend(converter.fromCode, converter.toCode, force = false)
    }

    fun reloadTrend() {
        val converter = _converter.value
        if (converter.fromCode == converter.toCode) return
        loadTrend(converter.fromCode, converter.toCode, force = true)
    }

    private fun loadTrend(base: String, quote: String, force: Boolean) {
        trendJob?.cancel()
        val seq = ++trendSeq
        val range = _trend.value.range
        _trend.update {
            it.copy(
                base = base,
                quote = quote,
                loading = true,
                series = null,
                stale = false,
                error = null
            )
        }

        trendJob = viewModelScope.launch {
            try {
                val result = historyRepository.getSeries(base, quote, range, force)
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
