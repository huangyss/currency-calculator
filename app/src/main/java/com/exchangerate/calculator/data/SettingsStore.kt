package com.exchangerate.calculator.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 基于 SharedPreferences 的设置存储。
 *
 * 用单例而不是每次 new：Activity 重建后 Compose 会重新取实例，若各自持有一份
 * [MutableStateFlow]，设置页改了值主界面收不到通知。单例保证全进程只有一份状态。
 */
class SettingsStore private constructor(context: Context) : SettingsSource {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings {
        val base = prefs.getString(KEY_BASE, null).validCode() ?: DEFAULT_BASE
        val quote = prefs.getString(KEY_QUOTE, null).validCode() ?: DEFAULT_QUOTE
        val pair = if (base == quote) DEFAULT_BASE to DEFAULT_QUOTE else base to quote

        return AppSettings(
            themeMode = prefs.getString(KEY_THEME, null).toThemeMode(),
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, true),
            followConverterPair = prefs.getBoolean(KEY_FOLLOW_PAIR, false),
            rememberAmount = prefs.getBoolean(KEY_REMEMBER_AMOUNT, true),
            lastAmount = prefs.getString(KEY_LAST_AMOUNT, null)?.takeIf { it.isNotBlank() }
                ?: DEFAULT_AMOUNT,
            defaultBase = pair.first,
            defaultQuote = pair.second,
            defaultTableBase = prefs.getString(KEY_TABLE_BASE, null).validCode() ?: DEFAULT_BASE,
            lastRange = prefs.getString(KEY_RANGE, null).toTrendRange()
        )
    }

    private inline fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        prefs.edit {
            putString(KEY_THEME, next.themeMode.name)
            putBoolean(KEY_DYNAMIC_COLOR, next.dynamicColor)
            putBoolean(KEY_FOLLOW_PAIR, next.followConverterPair)
            putBoolean(KEY_REMEMBER_AMOUNT, next.rememberAmount)
            putString(KEY_LAST_AMOUNT, next.lastAmount)
            putString(KEY_BASE, next.defaultBase)
            putString(KEY_QUOTE, next.defaultQuote)
            putString(KEY_TABLE_BASE, next.defaultTableBase)
            putString(KEY_RANGE, next.lastRange.name)
        }
        _settings.value = next
    }

    override fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }

    override fun setDynamicColor(enabled: Boolean) = update { it.copy(dynamicColor = enabled) }

    override fun setFollowConverterPair(enabled: Boolean) =
        update { it.copy(followConverterPair = enabled) }

    override fun setRememberAmount(enabled: Boolean) {
        // 关闭时清掉上次金额，避免重新打开后恢复一个早已不用的旧值
        update {
            if (enabled) it.copy(rememberAmount = true)
            else it.copy(rememberAmount = false, lastAmount = DEFAULT_AMOUNT)
        }
    }

    override fun setLastAmount(amount: String) {
        if (amount.isBlank()) return
        val current = _settings.value
        if (!current.rememberAmount || current.lastAmount == amount) return
        update { it.copy(lastAmount = amount) }
    }

    override fun setDefaultPair(base: String, quote: String) {
        if (base == quote) return
        // 跟随时每次换币种都会走这里，值没变就不必再写盘、再推一次 flow
        val current = _settings.value
        if (current.defaultBase == base && current.defaultQuote == quote) return
        update { it.copy(defaultBase = base, defaultQuote = quote) }
    }

    override fun setDefaultTableBase(code: String) = update { it.copy(defaultTableBase = code) }

    override fun setLastRange(range: TrendRange) {
        if (_settings.value.lastRange == range) return
        update { it.copy(lastRange = range) }
    }

    private fun String?.validCode(): String? =
        this?.takeIf { code -> CurrencyCatalog.all.any { it.code == code } }

    private fun String?.toThemeMode(): ThemeMode =
        this?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM

    private fun String?.toTrendRange(): TrendRange =
        this?.let { runCatching { TrendRange.valueOf(it) }.getOrNull() } ?: TrendRange.MONTH

    companion object {
        private const val PREFS_NAME = "settings"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_FOLLOW_PAIR = "follow_converter_pair"
        private const val KEY_REMEMBER_AMOUNT = "remember_amount"
        private const val KEY_LAST_AMOUNT = "last_amount"
        private const val KEY_BASE = "default_base"
        private const val KEY_QUOTE = "default_quote"
        private const val KEY_TABLE_BASE = "default_table_base"

        /** 沿用旧版默认区间的存储键，升级后作为「上次选择区间」继续读取 */
        private const val KEY_RANGE = "default_range"

        private const val DEFAULT_BASE = "USD"
        private const val DEFAULT_QUOTE = "CNY"
        private const val DEFAULT_AMOUNT = "100"

        @Volatile
        private var instance: SettingsStore? = null

        fun get(context: Context): SettingsStore =
            instance ?: synchronized(this) {
                instance ?: SettingsStore(context.applicationContext).also { instance = it }
            }
    }
}
