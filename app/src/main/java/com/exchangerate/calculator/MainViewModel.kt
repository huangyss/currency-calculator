package com.exchangerate.calculator

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.exchangerate.calculator.data.HistoryRepository
import com.exchangerate.calculator.data.HistoryStore
import com.exchangerate.calculator.data.RateFreshness
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.data.RateSnapshot
import com.exchangerate.calculator.data.RateSource
import com.exchangerate.calculator.data.RatesRepository
import com.exchangerate.calculator.data.RatesStore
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
    /** 正在请求（可能是首次加载，也可能是刷新时保留旧图的静默刷新） */
    val loading: Boolean = false,
    val series: RateSeries? = null,
    val stale: Boolean = false,
    val error: String? = null
)

/**
 * 主界面 ViewModel：持有换算输入与汇率数据，负责拉取/缓存/互换逻辑。
 *
 * 数据来源通过 [RatesStore] / [HistoryStore] 注入，单元测试用内存假实现替换；
 * 输入与币种存入 [SavedStateHandle]，进程被回收后重建仍能恢复上次的换算。
 */
class MainViewModel(
    private val ratesStore: RatesStore,
    private val historyStore: HistoryStore,
    private val savedState: SavedStateHandle
) : ViewModel() {

    private val _uiState = MutableStateFlow<RatesUiState>(RatesUiState.Loading)
    val uiState: StateFlow<RatesUiState> = _uiState.asStateFlow()

    private val _converter = MutableStateFlow(
        ConverterState(
            amountInput = savedState.get<String>(KEY_AMOUNT) ?: DEFAULT_AMOUNT,
            fromCode = savedState.get<String>(KEY_FROM) ?: DEFAULT_BASE,
            toCode = savedState.get<String>(KEY_TO) ?: DEFAULT_QUOTE
        )
    )
    val converter: StateFlow<ConverterState> = _converter.asStateFlow()

    /** 已有数据时的后台刷新标记（用于顶部进度指示，不打断当前内容） */
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var refreshJob: Job? = null

    /** 刷新序号：取消旧任务时旧任务的收尾不得清掉新任务的刷新标记 */
    private var refreshSeq = 0

    // 走势状态需在 init 之前初始化：init 会立即按换算页币种对拉取一次走势
    private val _trend = MutableStateFlow(
        TrendState(range = savedState.get<String>(KEY_RANGE).toTrendRange())
    )
    val trend: StateFlow<TrendState> = _trend.asStateFlow()

    private var trendJob: Job? = null

    /** 与实时汇率同理：新查询取代旧查询，序号防止旧任务的收尾覆盖新状态 */
    private var trendSeq = 0

    init {
        refresh(force = false)
        syncTrendWithConverter()
    }

    /**
     * 回到前台时调用：只有跨过了央行发布时刻（或数据日期落后）才重新拉取，
     * 避免每次切回来都打一次网络。
     */
    fun refreshIfStale() {
        val state = _uiState.value
        if (state !is RatesUiState.Success) return
        if (_isRefreshing.value) return
        if (!RateFreshness.isFresh(state.snapshot.fetchedAt, state.snapshot.dataDate)) {
            refresh(force = true)
        }
    }

    fun refresh(force: Boolean = true) {
        // 新请求取代旧请求，避免慢的旧响应覆盖新数据
        refreshJob?.cancel()
        val seq = ++refreshSeq
        _isRefreshing.value = true

        // 手动刷新时走势一并更新：已有图形就保留旧图，新数据到位后替换
        if (force) {
            val converter = _converter.value
            if (converter.fromCode != converter.toCode && _trend.value.series != null) {
                loadTrend(converter.fromCode, converter.toCode, force = true, keepSeries = true)
            }
        }

        refreshJob = viewModelScope.launch {
            // 已有数据时保留旧数据直到新数据到达（避免闪屏），否则先显示加载态
            if (_uiState.value !is RatesUiState.Success) {
                _uiState.value = RatesUiState.Loading
            }
            try {
                val result = ratesStore.getRates(forceRefresh = force)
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
            savedState[KEY_AMOUNT] = sanitized
        }
    }

    fun onFromChange(code: String) {
        _converter.update { it.copy(fromCode = code) }
        savedState[KEY_FROM] = code
        syncTrendWithConverter()
    }

    fun onToChange(code: String) {
        _converter.update { it.copy(toCode = code) }
        savedState[KEY_TO] = code
        syncTrendWithConverter()
    }

    /** 互换源币种与目标币种，走势随之切换 */
    fun swap() {
        _converter.update { it.copy(fromCode = it.toCode, toCode = it.fromCode) }
        val current = _converter.value
        savedState[KEY_FROM] = current.fromCode
        savedState[KEY_TO] = current.toCode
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
        savedState[KEY_RANGE] = range.name
        val converter = _converter.value
        if (converter.fromCode == converter.toCode) return
        // 区间变了，旧序列不再对应，必须清空
        loadTrend(converter.fromCode, converter.toCode, force = false)
    }

    fun reloadTrend() {
        val converter = _converter.value
        if (converter.fromCode == converter.toCode) return
        loadTrend(converter.fromCode, converter.toCode, force = true, keepSeries = true)
    }

    /**
     * @param keepSeries 刷新同一币种对/区间时保留旧序列，避免图表闪成空白；
     *   切换币种或区间时旧序列已经不对应，必须传 false
     */
    private fun loadTrend(
        base: String,
        quote: String,
        force: Boolean,
        keepSeries: Boolean = false
    ) {
        trendJob?.cancel()
        val seq = ++trendSeq
        val range = _trend.value.range
        _trend.update {
            it.copy(
                base = base,
                quote = quote,
                loading = true,
                series = if (keepSeries) it.series else null,
                stale = if (keepSeries) it.stale else false,
                error = null
            )
        }

        trendJob = viewModelScope.launch {
            try {
                val result = historyStore.getSeries(base, quote, range, force)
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
                    // 保留已有序列：刷新失败时继续显示上一次的图，错误信息在图上方提示
                    _trend.update {
                        it.copy(loading = false, error = e.message ?: "获取历史汇率失败")
                    }
                }
            }
        }
    }

    companion object {
        const val DEFAULT_AMOUNT = "100"
        const val DEFAULT_BASE = "USD"
        const val DEFAULT_QUOTE = "CNY"

        internal const val KEY_AMOUNT = "amount"
        internal const val KEY_FROM = "from"
        internal const val KEY_TO = "to"
        internal const val KEY_RANGE = "range"

        /** 供 Compose 使用：把 Application 数据源与 SavedStateHandle 注入 ViewModel */
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                MainViewModel(
                    ratesStore = RatesRepository(app),
                    historyStore = HistoryRepository(app),
                    savedState = createSavedStateHandle()
                )
            }
        }

        private fun String?.toTrendRange(): TrendRange =
            this?.let { runCatching { TrendRange.valueOf(it) }.getOrNull() } ?: TrendRange.MONTH
    }
}
