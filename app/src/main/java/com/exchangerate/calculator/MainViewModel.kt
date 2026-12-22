package com.exchangerate.calculator

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.exchangerate.calculator.data.AppSettings
import com.exchangerate.calculator.data.HistoryRepository
import com.exchangerate.calculator.data.HistoryStore
import com.exchangerate.calculator.data.RateErrorKind
import com.exchangerate.calculator.data.RateException
import com.exchangerate.calculator.data.RateFreshness
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.data.RateSnapshot
import com.exchangerate.calculator.data.RateSource
import com.exchangerate.calculator.data.RatesRepository
import com.exchangerate.calculator.data.RatesStore
import com.exchangerate.calculator.data.SettingsSource
import com.exchangerate.calculator.data.SettingsStore
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.AmountInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 页面加载状态 */
sealed interface RatesUiState {
    data object Loading : RatesUiState

    /**
     * @param stale true 表示网络失败、当前展示的是兜底缓存，可能已过期
     */
    data class Success(val snapshot: RateSnapshot, val stale: Boolean = false) : RatesUiState

    data class Error(val kind: RateErrorKind) : RatesUiState
}

/** 换算页输入状态 */
data class ConverterState(
    val amountInput: String = "100",
    val fromCode: String = "USD",
    val toCode: String = "CNY"
)

/** 一组走势数据的身份：币种对 + 区间 */
data class TrendKey(val base: String, val quote: String, val range: TrendRange)

/** 走势区状态：币种对跟随换算页，这里只保存区间与已加载的序列 */
data class TrendState(
    val base: String = "USD",
    val quote: String = "CNY",
    val range: TrendRange = TrendRange.MONTH,
    /** 正在请求（可能是首次加载，也可能是刷新时保留旧图的静默刷新） */
    val loading: Boolean = false,
    val series: RateSeries? = null,
    /**
     * [series] 实际对应的币种对与区间。
     * 切换币种或区间后新数据还没到，这个值仍指向上一次的结果，界面据此判断
     * 「图是旧的」，用遮罩过渡而不是先把图清空——清空会让卡片高度塌陷，看起来就是闪。
     */
    val loadedKey: TrendKey? = null,
    val stale: Boolean = false,
    val error: RateErrorKind? = null
) {
    /** 当前选择对应的身份 */
    val key: TrendKey get() = TrendKey(base, quote, range)

    /** 已有图，但它不属于当前选择（切换中或切换后失败） */
    val outdated: Boolean
        get() = series != null && loadedKey != null && loadedKey != key
}

/** 需要同步到当前会话的设置项快照，用来分辨设置流里「哪一项真的变了」 */
private data class ObservedSettings(
    val defaultBase: String,
    val defaultQuote: String,
    val defaultRange: TrendRange,
    val defaultTableBase: String,
    val followConverterPair: Boolean,
    val rememberAmount: Boolean
) {
    constructor(s: AppSettings) : this(
        s.defaultBase,
        s.defaultQuote,
        s.defaultRange,
        s.defaultTableBase,
        s.followConverterPair,
        s.rememberAmount
    )
}

/**
 * 主界面 ViewModel：持有换算输入与汇率数据，负责拉取/缓存/互换逻辑。
 *
 * 数据来源通过 [RatesStore] / [HistoryStore] 注入，单元测试用内存假实现替换；
 * 输入与币种存入 [SavedStateHandle]，进程被回收后重建仍能恢复上次的换算。
 */
class MainViewModel(
    private val ratesStore: RatesStore,
    private val historyStore: HistoryStore,
    private val savedState: SavedStateHandle,
    private val settings: SettingsSource
) : ViewModel() {

    /** 启动时的用户默认值；之后设置页的改动由设置流监听同步到当前会话 */
    private val defaults = settings.settings.value

    /** 上一次已同步的设置快照，只在某项真的变化时才应用到当前会话 */
    private var observed = ObservedSettings(defaults)

    private val _uiState = MutableStateFlow<RatesUiState>(RatesUiState.Loading)
    val uiState: StateFlow<RatesUiState> = _uiState.asStateFlow()

    private val _converter = MutableStateFlow(
        ConverterState(
            amountInput = savedState.get<String>(KEY_AMOUNT)
                ?: if (defaults.rememberAmount) defaults.lastAmount else DEFAULT_AMOUNT,
            fromCode = savedState.get<String>(KEY_FROM) ?: defaults.defaultBase,
            toCode = savedState.get<String>(KEY_TO) ?: defaults.defaultQuote
        )
    )
    val converter: StateFlow<ConverterState> = _converter.asStateFlow()

    /** 汇率表自己的基准币种：与换算页的 fromCode 解耦，改基准不再影响换算 */
    private val _tableBase = MutableStateFlow(
        savedState.get<String>(KEY_TABLE_BASE) ?: defaults.defaultTableBase
    )
    val tableBase: StateFlow<String> = _tableBase.asStateFlow()

    /** 已有数据时的后台刷新标记（用于顶部进度指示，不打断当前内容） */
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var refreshJob: Job? = null

    /** 刷新序号：取消旧任务时旧任务的收尾不得清掉新任务的刷新标记 */
    private var refreshSeq = 0

    /** 最近一次自动刷新失败的时间；用于离线时避免每次回前台都重试 */
    private var lastFailedRefreshAt = 0L

    /** 时间源，单元测试可替换 */
    internal var nowMillis: () -> Long = System::currentTimeMillis

    // 走势状态需在 init 之前初始化：init 会立即按换算页币种对拉取一次走势
    private val _trend = MutableStateFlow(
        TrendState(range = savedState.get<String>(KEY_RANGE).toTrendRange() ?: defaults.defaultRange)
    )
    val trend: StateFlow<TrendState> = _trend.asStateFlow()

    private var trendJob: Job? = null

    /** 与实时汇率同理：新查询取代旧查询，序号防止旧任务的收尾覆盖新状态 */
    private var trendSeq = 0

    init {
        viewModelScope.launch {
            // 设置页的改动（包括分屏同时可见时）立即应用到当前会话，不依赖返回主界面的回调
            settings.settings.collect { onSettingsChanged(it) }
        }
        refresh(force = false)
        syncTrendWithConverter()
    }

    /**
     * 设置流每次变化时同步到当前会话：
     * - 默认币种对 / 默认走势区间 / 汇率表基准 变化立即应用；
     * - 「跟随换算页」开启时反过来以换算页为准，把当前币种对写回默认值；
     * - 重新开启「保存输入金额」时把当前输入金额立即补记一次，避免从设置页退出时丢失。
     */
    private fun onSettingsChanged(current: AppSettings) {
        val previous = observed
        observed = ObservedSettings(current)

        if (current.followConverterPair) {
            val converter = _converter.value
            if (converter.fromCode != converter.toCode &&
                (current.defaultBase != converter.fromCode || current.defaultQuote != converter.toCode)
            ) {
                settings.setDefaultPair(converter.fromCode, converter.toCode)
            }
        } else if (previous.defaultBase != current.defaultBase ||
            previous.defaultQuote != current.defaultQuote
        ) {
            applyDefaultPair(current.defaultBase, current.defaultQuote)
        }

        if (previous.defaultRange != current.defaultRange) {
            applyDefaultRange(current.defaultRange)
        }
        if (previous.defaultTableBase != current.defaultTableBase) {
            applyDefaultTableBase(current.defaultTableBase)
        }
        if (!previous.rememberAmount && current.rememberAmount) {
            saveAmount()
        }
    }

    /**
     * 回到前台时调用：只有跨过了央行发布时刻（或数据日期落后）才重新拉取，
     * 避免每次切回来都打一次网络。
     */
    fun refreshIfStale(now: Long = nowMillis()) {
        if (_isRefreshing.value) return
        // 刚失败过就等冷却结束：离线时每次回前台都重试只会白等超时
        if (now - lastFailedRefreshAt < AUTO_REFRESH_COOLDOWN_MS) return
        when (val state = _uiState.value) {
            is RatesUiState.Success ->
                if (!RateFreshness.isFresh(state.snapshot.fetchedAt, state.snapshot.dataDate)) {
                    refresh(force = true, silent = true)
                }

            // 首次启动就没网且无缓存兜底时会停在错误卡：恢复网络后要能自己重试，
            // 否则用户只能手动点一次重试才能继续用
            is RatesUiState.Error -> refresh(force = true, silent = true)

            RatesUiState.Loading -> Unit
        }
    }

    /**
     * @param silent 后台自动刷新：不点亮走势遮罩，失败也不在卡片上弹提示
     */
    fun refresh(force: Boolean = true, silent: Boolean = false) {
        // 新请求取代旧请求，避免慢的旧响应覆盖新数据
        refreshJob?.cancel()
        val seq = ++refreshSeq
        _isRefreshing.value = true

        // 刷新时走势一并更新：已有图形就保留旧图，新数据到位后替换
        if (force) {
            val converter = _converter.value
            if (converter.fromCode != converter.toCode && _trend.value.series != null) {
                loadTrend(converter.fromCode, converter.toCode, force = true, silent = silent)
            }
        }

        refreshJob = viewModelScope.launch {
            // 已有数据时保留旧数据直到新数据到达（避免闪屏），否则先显示加载态。
            // 静默刷新不动现有界面：错误卡不换成骨架，用户只是切了个后台，不该看到闪动
            if (!silent && _uiState.value !is RatesUiState.Success) {
                _uiState.value = RatesUiState.Loading
            }
            try {
                val result = ratesStore.getRates(forceRefresh = force)
                val fellBack = result.source == RateSource.FALLBACK
                lastFailedRefreshAt = if (fellBack) nowMillis() else 0L
                _uiState.value = RatesUiState.Success(
                    snapshot = result.snapshot,
                    stale = fellBack
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastFailedRefreshAt = nowMillis()
                _uiState.value = RatesUiState.Error(e.toRateErrorKind())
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

    /**
     * 主界面进入后台时由 Activity 调用：把当前金额写进设置。
     * 不放在 [onAmountChange] 里逐字写盘，输入过程中每敲一个数字都落一次没有意义。
     */
    fun saveAmount() {
        if (!settings.settings.value.rememberAmount) return
        val amount = _converter.value.amountInput
        if (amount.isNotBlank()) settings.setLastAmount(amount)
    }

    fun onFromChange(code: String) {
        _converter.update { it.copy(fromCode = code) }
        savedState[KEY_FROM] = code
        syncTrendWithConverter()
        persistPairIfFollowing()
    }

    fun onToChange(code: String) {
        _converter.update { it.copy(toCode = code) }
        savedState[KEY_TO] = code
        syncTrendWithConverter()
        persistPairIfFollowing()
    }

    /** 互换源币种与目标币种，走势随之切换 */
    fun swap() {
        _converter.update { it.copy(fromCode = it.toCode, toCode = it.fromCode) }
        val current = _converter.value
        savedState[KEY_FROM] = current.fromCode
        savedState[KEY_TO] = current.toCode
        syncTrendWithConverter()
        persistPairIfFollowing()
    }

    /**
     * 开启了「跟随换算页」时，把当前币种对写成默认值。
     * 关掉开关后默认值停在最后一次使用的那一对，不会被重置。
     */
    private fun persistPairIfFollowing() {
        if (!settings.settings.value.followConverterPair) return
        val current = _converter.value
        settings.setDefaultPair(current.fromCode, current.toCode)
    }

    /** 汇率表切换基准：只改表格自己的状态，不影响换算页与走势 */
    fun onTableBaseChange(code: String) {
        _tableBase.value = code
        savedState[KEY_TABLE_BASE] = code
    }

    // ---------------- 设置页的默认值 ----------------
    // 由 onSettingsChanged 在设置变化时立即调用；平时在换算页手动改币种不会反向写入设置，
    // 只有「跟随换算页」开启时才反过来由换算页决定默认值。

    fun applyDefaultPair(base: String, quote: String) {
        if (base == quote) return
        // 已经在这对币种上时不必重设：跟随模式下这个调用可能由自己刚写入的默认值触发
        val current = _converter.value
        if (current.fromCode == base && current.toCode == quote) return
        _converter.update { it.copy(fromCode = base, toCode = quote) }
        savedState[KEY_FROM] = base
        savedState[KEY_TO] = quote
        syncTrendWithConverter()
    }

    fun applyDefaultRange(range: TrendRange) = onTrendRangeChange(range)

    fun applyDefaultTableBase(code: String) = onTableBaseChange(code)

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
                loadedKey = null,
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
        // 旧图先留在原位，新数据到了再整体替换：先清空会让卡片高度塌陷，看起来像闪一下
        loadTrend(converter.fromCode, converter.toCode, force = false)
    }

    fun reloadTrend() {
        val converter = _converter.value
        if (converter.fromCode == converter.toCode) return
        loadTrend(converter.fromCode, converter.toCode, force = true)
    }

    /**
     * 加载走势。无论刷新、换币种还是切区间，都**保留当前图**直到新数据到达，
     * 由界面用 [TrendState.outdated] 判断这份图是否还对应得上，决定是否盖一层遮罩。
     */
    private fun loadTrend(
        base: String,
        quote: String,
        force: Boolean,
        silent: Boolean = false
    ) {
        trendJob?.cancel()
        val seq = ++trendSeq
        val range = _trend.value.range
        _trend.update {
            it.copy(
                base = base,
                quote = quote,
                // 静默刷新不动加载态：界面不会盖遮罩
                loading = if (silent) it.loading else true,
                error = if (silent) it.error else null
            )
        }

        trendJob = viewModelScope.launch {
            try {
                val result = historyStore.getSeries(base, quote, range, force)
                if (seq == trendSeq) {
                    _trend.update {
                        it.copy(
                            series = result.series,
                            loadedKey = TrendKey(base, quote, range),
                            stale = result.source == RateSource.FALLBACK,
                            loading = false,
                            error = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (seq == trendSeq) {
                    // 失败时不清图：同区间刷新继续显示原曲线，换区间失败则由界面判定为过期、改报错
                    _trend.update {
                        it.copy(
                            loading = false,
                            // 后台静默刷新失败不打扰用户，保留原数据与已有提示
                            error = if (silent) it.error else e.toRateErrorKind()
                        )
                    }
                }
            }
        }
    }

    private fun Throwable.toRateErrorKind(): RateErrorKind =
        (this as? RateException)?.kind ?: RateErrorKind.UNKNOWN

    companion object {
        const val DEFAULT_AMOUNT = "100"
        const val DEFAULT_BASE = "USD"
        const val DEFAULT_QUOTE = "CNY"

        /** 自动刷新失败后的冷却时长：离线时避免每次回前台都重试 */
        internal const val AUTO_REFRESH_COOLDOWN_MS = 15 * 60 * 1000L

        internal const val KEY_AMOUNT = "amount"
        internal const val KEY_FROM = "from"
        internal const val KEY_TO = "to"
        internal const val KEY_RANGE = "range"
        internal const val KEY_TABLE_BASE = "table_base"

        /** 供 Compose 使用：把 Application 数据源与 SavedStateHandle 注入 ViewModel */
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = context.applicationContext
                MainViewModel(
                    ratesStore = RatesRepository(app),
                    historyStore = HistoryRepository(app),
                    savedState = createSavedStateHandle(),
                    settings = SettingsStore.get(app)
                )
            }
        }

        private fun String?.toTrendRange(): TrendRange? =
            this?.let { runCatching { TrendRange.valueOf(it) }.getOrNull() }
    }
}
