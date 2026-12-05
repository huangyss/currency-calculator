package com.exchangerate.calculator.data

import kotlinx.coroutines.flow.StateFlow

/** 主题模式：跟随系统 / 固定浅色 / 固定深色 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * 用户偏好。默认值与历史行为一致，升级后老用户不会感到界面突变。
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** 默认币种对跟随换算页：换算页换币种时自动记为默认值 */
    val followConverterPair: Boolean = false,
    val defaultBase: String = "USD",
    val defaultQuote: String = "CNY",
    val defaultRange: TrendRange = TrendRange.MONTH,
    val defaultTableBase: String = "USD"
)

/**
 * 设置读写接口。界面与 ViewModel 只依赖它，单元测试可用内存实现替换。
 */
interface SettingsSource {
    val settings: StateFlow<AppSettings>

    fun setThemeMode(mode: ThemeMode)

    fun setDynamicColor(enabled: Boolean)

    /** 默认币种对是否跟随换算页 */
    fun setFollowConverterPair(enabled: Boolean)

    /** 默认换算币种对；两枚相同时忽略，避免出现「自己兑自己」 */
    fun setDefaultPair(base: String, quote: String)

    fun setDefaultRange(range: TrendRange)

    fun setDefaultTableBase(code: String)
}
