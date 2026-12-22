package com.exchangerate.calculator

import androidx.lifecycle.SavedStateHandle
import com.exchangerate.calculator.data.AppSettings
import com.exchangerate.calculator.data.HistoryResult
import com.exchangerate.calculator.data.HistoryStore
import com.exchangerate.calculator.data.RateErrorKind
import com.exchangerate.calculator.data.RatePoint
import com.exchangerate.calculator.data.RateResult
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.data.RateSnapshot
import com.exchangerate.calculator.data.RateSource
import com.exchangerate.calculator.data.RatesStore
import com.exchangerate.calculator.data.SettingsSource
import com.exchangerate.calculator.data.ThemeMode
import com.exchangerate.calculator.data.TrendRange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * ViewModel 行为：初始化、币种联动、同币种短路、刷新失败保留旧序列、状态恢复
 */
class MainViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val snapshot = RateSnapshot(
        base = "USD",
        date = "2026-11-27",
        rates = mapOf("USD" to 1.0, "CNY" to 7.1, "EUR" to 0.92),
        fetchedAt = 1_000L
    )

    private fun seriesOf(base: String, quote: String) = RateSeries(
        base = base,
        quote = quote,
        points = listOf(
            RatePoint(LocalDate.parse("2026-11-26"), 7.05),
            RatePoint(LocalDate.parse("2026-11-27"), 7.1)
        )
    )

    private class FakeRatesStore(var block: () -> RateResult) : RatesStore {
        var calls = 0
        var lastForce: Boolean? = null

        override suspend fun getRates(forceRefresh: Boolean): RateResult {
            calls++
            lastForce = forceRefresh
            return block()
        }
    }

    private class FakeHistoryStore(
        var block: (String, String, TrendRange) -> HistoryResult = { b, q, _ ->
            HistoryResult(
                RateSeries(b, q, listOf(RatePoint(LocalDate.parse("2026-11-27"), 7.0))),
                RateSource.NETWORK
            )
        }
    ) : HistoryStore {
        val calls = mutableListOf<String>()

        override suspend fun getSeries(
            base: String,
            quote: String,
            range: TrendRange,
            forceRefresh: Boolean
        ): HistoryResult {
            calls += "$base/$quote/$range"
            return block(base, quote, range)
        }
    }

    private class FakeSettings(initial: AppSettings = AppSettings()) : SettingsSource {
        private val _settings = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

        override fun setThemeMode(mode: ThemeMode) = _settings.update { it.copy(themeMode = mode) }

        override fun setDynamicColor(enabled: Boolean) =
            _settings.update { it.copy(dynamicColor = enabled) }

        override fun setFollowConverterPair(enabled: Boolean) =
            _settings.update { it.copy(followConverterPair = enabled) }

        override fun setRememberAmount(enabled: Boolean) =
            _settings.update {
                if (enabled) it.copy(rememberAmount = true)
                else it.copy(rememberAmount = false, lastAmount = "100")
            }

        override fun setLastAmount(amount: String) {
            if (amount.isNotBlank()) _settings.update { it.copy(lastAmount = amount) }
        }

        override fun setDefaultPair(base: String, quote: String) {
            if (base != quote) _settings.update { it.copy(defaultBase = base, defaultQuote = quote) }
        }

        override fun setDefaultTableBase(code: String) =
            _settings.update { it.copy(defaultTableBase = code) }

        override fun setLastRange(range: TrendRange) =
            _settings.update { it.copy(lastRange = range) }
    }

    private fun viewModel(
        rates: FakeRatesStore = FakeRatesStore { RateResult(snapshot, RateSource.NETWORK) },
        history: FakeHistoryStore = FakeHistoryStore(),
        savedState: SavedStateHandle = SavedStateHandle(),
        settings: FakeSettings = FakeSettings()
    ) = MainViewModel(rates, history, savedState, settings)

    @Test
    fun `没有保存状态时使用设置默认值且走势区间默认 30 天`() {
        val settings = FakeSettings(
            AppSettings(
                defaultBase = "EUR",
                defaultQuote = "JPY",
                defaultTableBase = "EUR"
            )
        )
        val vm = viewModel(settings = settings)

        assertEquals("EUR", vm.converter.value.fromCode)
        assertEquals("JPY", vm.converter.value.toCode)
        assertEquals(TrendRange.MONTH, vm.trend.value.range)
        assertEquals("EUR", vm.tableBase.value)
    }

    @Test
    fun `保存状态优先于设置默认值`() {
        val saved = SavedStateHandle(
            mapOf(
                MainViewModel.KEY_FROM to "GBP",
                MainViewModel.KEY_TO to "HKD",
                MainViewModel.KEY_RANGE to TrendRange.QUARTER.name,
                MainViewModel.KEY_TABLE_BASE to "GBP"
            )
        )
        val settings = FakeSettings(
            AppSettings(defaultBase = "EUR", defaultQuote = "JPY", lastRange = TrendRange.YEAR)
        )
        val vm = viewModel(savedState = saved, settings = settings)

        assertEquals("GBP", vm.converter.value.fromCode)
        assertEquals("HKD", vm.converter.value.toCode)
        assertEquals(TrendRange.QUARTER, vm.trend.value.range)
        assertEquals("GBP", vm.tableBase.value)
    }

    @Test
    fun `冷启动恢复上次选择的走势区间`() {
        val vm = viewModel(settings = FakeSettings(AppSettings(lastRange = TrendRange.YEAR)))

        assertEquals(TrendRange.YEAR, vm.trend.value.range)
    }

    @Test
    fun `换算页切换走势区间会保存下来`() {
        val settings = FakeSettings()
        val vm = viewModel(settings = settings)

        vm.onTrendRangeChange(TrendRange.FIVE_YEARS)

        assertEquals(TrendRange.FIVE_YEARS, settings.settings.value.lastRange)
    }

    @Test
    fun `开启保存金额时冷启动恢复上次金额`() {
        val vm = viewModel(settings = FakeSettings(AppSettings(lastAmount = "250")))

        assertEquals("250", vm.converter.value.amountInput)
    }

    @Test
    fun `关闭保存金额时忽略上次金额`() {
        val vm = viewModel(
            settings = FakeSettings(AppSettings(rememberAmount = false, lastAmount = "250"))
        )

        assertEquals(MainViewModel.DEFAULT_AMOUNT, vm.converter.value.amountInput)
    }

    @Test
    fun `保存状态里的金额优先于设置上次金额`() {
        val saved = SavedStateHandle(mapOf(MainViewModel.KEY_AMOUNT to "42"))
        val vm = viewModel(savedState = saved, settings = FakeSettings(AppSettings(lastAmount = "250")))

        assertEquals("42", vm.converter.value.amountInput)
    }

    @Test
    fun `进入后台时保存当前金额`() {
        val settings = FakeSettings()
        val vm = viewModel(settings = settings)

        vm.onAmountChange("88.5")
        vm.saveAmount()

        assertEquals("88.5", settings.settings.value.lastAmount)
    }

    @Test
    fun `关闭保存金额后进入后台不写入`() {
        val settings = FakeSettings(AppSettings(rememberAmount = false))
        val vm = viewModel(settings = settings)

        vm.onAmountChange("88.5")
        vm.saveAmount()

        assertEquals("100", settings.settings.value.lastAmount)
    }

    @Test
    fun `设置里改默认币种对后换算与走势一起切换`() {
        val history = FakeHistoryStore { b, q, _ -> HistoryResult(seriesOf(b, q), RateSource.NETWORK) }
        val vm = viewModel(history = history)

        vm.applyDefaultPair("EUR", "JPY")

        assertEquals("EUR", vm.converter.value.fromCode)
        assertEquals("JPY", vm.converter.value.toCode)
        assertEquals("EUR", vm.trend.value.base)
        assertEquals("JPY", vm.trend.value.quote)
        assertTrue(history.calls.any { it.startsWith("EUR/JPY") })
    }

    @Test
    fun `初始化后加载汇率并按换算币种拉取走势`() {
        val rates = FakeRatesStore { RateResult(snapshot, RateSource.NETWORK) }
        val history = FakeHistoryStore { b, q, _ -> HistoryResult(seriesOf(b, q), RateSource.NETWORK) }
        val vm = viewModel(rates, history)

        val state = vm.uiState.value
        assertTrue(state is RatesUiState.Success)
        assertEquals(7.1, (state as RatesUiState.Success).snapshot.rateBetween("USD", "CNY")!!, 1e-9)
        assertEquals(listOf("USD/CNY/MONTH"), history.calls)
        assertEquals(7.1, vm.trend.value.series!!.latest!!.rate, 1e-9)
    }

    @Test
    fun `初始化失败时展示错误`() {
        val rates = FakeRatesStore { throw IllegalStateException("网络不可用") }
        val vm = viewModel(rates)
        assertTrue(vm.uiState.value is RatesUiState.Error)
        assertEquals(
            RateErrorKind.UNKNOWN,
            (vm.uiState.value as RatesUiState.Error).kind
        )
    }

    @Test
    fun `汇率表基准与换算源币种解耦`() {
        val history = FakeHistoryStore()
        val vm = viewModel(history = history)
        val before = history.calls.size

        vm.onTableBaseChange("EUR")

        assertEquals("EUR", vm.tableBase.value)
        assertEquals("USD", vm.converter.value.fromCode)
        assertEquals(before, history.calls.size)
    }

    @Test
    fun `回前台的后台刷新失败时不污染走势状态`() {
        var failHistory = false
        val history = FakeHistoryStore { b, q, _ ->
            if (failHistory) throw IllegalStateException("offline")
            HistoryResult(seriesOf(b, q), RateSource.NETWORK)
        }
        val vm = viewModel(history = history)
        val old = vm.trend.value.series
        assertNotNull(old)

        failHistory = true
        vm.refreshIfStale()

        val trend = vm.trend.value
        assertSame(old, trend.series)
        assertNull(trend.error)      // 静默失败不弹提示
        assertFalse(trend.loading)   // 不点亮遮罩
    }

    @Test
    fun `自动刷新失败后冷却期内不重复请求`() {
        val rates = FakeRatesStore { RateResult(snapshot, RateSource.FALLBACK) }
        val vm = viewModel(rates)
        val callsAfterInit = rates.calls

        // 初始化拿到兜底缓存，已记录一次失败：立即回前台不应再请求
        vm.refreshIfStale()
        assertEquals(callsAfterInit, rates.calls)

        // 越过 15 分钟冷却后才允许重试
        vm.nowMillis = {
            System.currentTimeMillis() + MainViewModel.AUTO_REFRESH_COOLDOWN_MS + 1_000
        }
        vm.refreshIfStale()
        assertEquals(callsAfterInit + 1, rates.calls)
    }

    @Test
    fun `无缓存启动失败后，回前台冷却结束会重试并恢复`() {
        var failing = true
        val rates = FakeRatesStore {
            if (failing) throw IllegalStateException("offline")
            RateResult(snapshot, RateSource.NETWORK)
        }
        val vm = viewModel(rates)
        assertTrue(vm.uiState.value is RatesUiState.Error)
        val callsAfterInit = rates.calls

        // 冷却期内回前台：不重试，仍停在错误卡
        vm.refreshIfStale()
        assertEquals(callsAfterInit, rates.calls)
        assertTrue(vm.uiState.value is RatesUiState.Error)

        // 网络恢复且冷却结束：无需手动点重试即可自己恢复
        failing = false
        vm.nowMillis = {
            System.currentTimeMillis() + MainViewModel.AUTO_REFRESH_COOLDOWN_MS + 1_000
        }
        vm.refreshIfStale()

        assertEquals(callsAfterInit + 1, rates.calls)
        assertTrue(vm.uiState.value is RatesUiState.Success)
    }

    @Test
    fun `错误态静默重试失败时仍停在错误卡`() {
        val rates = FakeRatesStore { throw IllegalStateException("offline") }
        val vm = viewModel(rates)
        val callsAfterInit = rates.calls

        vm.nowMillis = {
            System.currentTimeMillis() + MainViewModel.AUTO_REFRESH_COOLDOWN_MS + 1_000
        }
        vm.refreshIfStale()

        assertEquals(callsAfterInit + 1, rates.calls)
        assertTrue(vm.uiState.value is RatesUiState.Error)
    }

    @Test
    fun `换成同一币种时清空走势且不再请求`() {
        val history = FakeHistoryStore()
        val vm = viewModel(history = history)
        val before = history.calls.size

        vm.onToChange("USD")

        assertEquals(before, history.calls.size)
        assertNull(vm.trend.value.series)
        assertFalse(vm.trend.value.loading)
    }

    @Test
    fun `切换目标币种触发新的走势请求`() {
        val history = FakeHistoryStore()
        val vm = viewModel(history = history)

        vm.onToChange("EUR")

        assertEquals("USD/EUR/MONTH", history.calls.last())
    }

    @Test
    fun `切换区间触发新的走势请求并记住选择`() {
        val history = FakeHistoryStore()
        val vm = viewModel(history = history)

        vm.onTrendRangeChange(TrendRange.YEAR)

        assertEquals("USD/CNY/YEAR", history.calls.last())
        assertEquals(TrendRange.YEAR, vm.trend.value.range)
    }

    @Test
    fun `刷新走势失败时保留上一次的序列`() {
        var failing = false
        val history = FakeHistoryStore { b, q, _ ->
            if (failing) throw IllegalStateException("网络不可用")
            HistoryResult(seriesOf(b, q), RateSource.NETWORK)
        }
        val vm = viewModel(history = history)
        assertNotNull(vm.trend.value.series)

        failing = true
        vm.reloadTrend()

        val trend = vm.trend.value
        assertNotNull(trend.series)
        assertNotNull(trend.error)
        assertFalse(trend.loading)
    }

    @Test
    fun `手动刷新会同时更新走势`() {
        val history = FakeHistoryStore()
        val rates = FakeRatesStore { RateResult(snapshot, RateSource.NETWORK) }
        val vm = viewModel(rates, history)
        val before = history.calls.size

        vm.refresh(force = true)

        assertEquals(before + 1, history.calls.size)
        assertEquals(true, rates.lastForce)
    }

    @Test
    fun `切换区间不会先把旧图清空`() {
        var failAfterInit = false
        val history = FakeHistoryStore { b, q, _ ->
            if (failAfterInit) throw IllegalStateException("网络不可用")
            HistoryResult(seriesOf(b, q), RateSource.NETWORK)
        }
        val vm = viewModel(history = history)
        val old = vm.trend.value.series
        assertNotNull(old)

        failAfterInit = true
        vm.onTrendRangeChange(TrendRange.YEAR)

        val trend = vm.trend.value
        assertSame(old, trend.series)                   // 图仍在原位，没有被清成 null
        assertEquals(TrendRange.YEAR, trend.range)
        assertEquals(TrendRange.MONTH, trend.loadedKey!!.range)
        assertTrue(trend.outdated)                      // 界面据此判断为旧数据、盖遮罩
        assertNotNull(trend.error)
    }

    @Test
    fun `切换区间成功后数据的身份跟着更新`() {
        val vm = viewModel()

        vm.onTrendRangeChange(TrendRange.FIVE_YEARS)

        val trend = vm.trend.value
        assertEquals(TrendRange.FIVE_YEARS, trend.loadedKey!!.range)
        assertFalse(trend.loading)
        assertFalse(trend.outdated)
    }

    @Test
    fun `输入会被规范化后保存`() {
        val vm = viewModel()

        vm.onAmountChange("１２,５")

        assertEquals("12.5", vm.converter.value.amountInput)
    }

    @Test
    fun `输入与币种从SavedStateHandle恢复`() {
        val saved = SavedStateHandle(
            mapOf(
                MainViewModel.KEY_AMOUNT to "250",
                MainViewModel.KEY_FROM to "EUR",
                MainViewModel.KEY_TO to "JPY",
                MainViewModel.KEY_RANGE to TrendRange.YEAR.name
            )
        )
        val history = FakeHistoryStore()

        val vm = viewModel(history = history, savedState = saved)

        assertEquals("250", vm.converter.value.amountInput)
        assertEquals("EUR", vm.converter.value.fromCode)
        assertEquals("JPY", vm.converter.value.toCode)
        assertEquals(TrendRange.YEAR, vm.trend.value.range)
        assertEquals(listOf("EUR/JPY/YEAR"), history.calls)
    }

    @Test
    fun `同币种时刷新不发起走势请求`() {
        val history = FakeHistoryStore()
        val vm = viewModel(history = history)
        vm.onToChange("USD")
        val before = history.calls.size

        vm.refresh(force = true)

        assertEquals(before, history.calls.size)
    }

    @Test
    fun `开启跟随后换币种会写回默认值`() {
        val settings = FakeSettings(AppSettings(followConverterPair = true))
        val vm = viewModel(settings = settings)

        vm.onFromChange("EUR")
        vm.onToChange("JPY")

        assertEquals("EUR", settings.settings.value.defaultBase)
        assertEquals("JPY", settings.settings.value.defaultQuote)
    }

    @Test
    fun `关闭跟随时换币种不改默认值`() {
        val settings = FakeSettings(AppSettings(followConverterPair = false))
        val vm = viewModel(settings = settings)

        vm.onFromChange("EUR")
        vm.onToChange("JPY")

        assertEquals("USD", settings.settings.value.defaultBase)
        assertEquals("CNY", settings.settings.value.defaultQuote)
    }

    @Test
    fun `跟随开启时互换也会写回默认值`() {
        val settings = FakeSettings(AppSettings(followConverterPair = true))
        val vm = viewModel(settings = settings)

        vm.swap()

        assertEquals("CNY", settings.settings.value.defaultBase)
        assertEquals("USD", settings.settings.value.defaultQuote)
    }

    @Test
    fun `设置里改默认币种对立即同步换算页与走势`() {
        val history = FakeHistoryStore()
        val settings = FakeSettings()
        val vm = viewModel(history = history, settings = settings)

        settings.setDefaultPair("EUR", "JPY")

        assertEquals("EUR", vm.converter.value.fromCode)
        assertEquals("JPY", vm.converter.value.toCode)
        assertEquals("EUR", vm.trend.value.base)
        assertEquals("JPY", vm.trend.value.quote)
        assertTrue(history.calls.any { it.startsWith("EUR/JPY/") })
    }

    @Test
    fun `设置里改汇率表基准立即生效`() {
        val settings = FakeSettings()
        val vm = viewModel(settings = settings)

        settings.setDefaultTableBase("EUR")

        assertEquals("EUR", vm.tableBase.value)
    }

    @Test
    fun `开启跟随后立即把当前换算页币种对写为默认值`() {
        val settings = FakeSettings(AppSettings(followConverterPair = false))
        val vm = viewModel(settings = settings)
        vm.onFromChange("EUR")
        vm.onToChange("JPY")

        settings.setFollowConverterPair(true)

        assertEquals("EUR", settings.settings.value.defaultBase)
        assertEquals("JPY", settings.settings.value.defaultQuote)
    }

    @Test
    fun `跟随开启时设置里改默认币种对不会覆盖当前换算页`() {
        val settings = FakeSettings(AppSettings(followConverterPair = true))
        val vm = viewModel(settings = settings)

        settings.setDefaultPair("EUR", "JPY")

        assertEquals("USD", vm.converter.value.fromCode)
        assertEquals("CNY", vm.converter.value.toCode)
        assertEquals("USD", settings.settings.value.defaultBase)
        assertEquals("CNY", settings.settings.value.defaultQuote)
    }

    @Test
    fun `跟随开启时改汇率表基准仍立即生效`() {
        val settings = FakeSettings(AppSettings(followConverterPair = true))
        val vm = viewModel(settings = settings)

        settings.setDefaultTableBase("EUR")

        assertEquals("EUR", vm.tableBase.value)
    }

    @Test
    fun `设置里重新开启保存输入金额时立即记录当前金额`() {
        val settings = FakeSettings(AppSettings(rememberAmount = false))
        val vm = viewModel(settings = settings)
        vm.onAmountChange("250")

        settings.setRememberAmount(true)

        assertEquals("250", settings.settings.value.lastAmount)
    }

    @Test
    fun `默认币种对与当前会话相同时不重复拉走势`() {
        val history = FakeHistoryStore()
        val vm = viewModel(history = history)
        val before = history.calls.size

        vm.applyDefaultPair("USD", "CNY")

        assertEquals(before, history.calls.size)
    }
}
