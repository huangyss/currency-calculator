package com.exchangerate.calculator.data

import kotlinx.coroutines.flow.StateFlow

/** 主题模式：跟随系统 / 固定浅色 / 固定深色 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * 用户偏好。默认币种对等沿用历史默认值；「保存输入金额」默认开启，
 * 让升级后的用户也能直接保留上次输入。
 */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** 默认币种对跟随换算页：换算页换币种时自动记为默认值 */
    val followConverterPair: Boolean = false,
    /** 退出应用后保留上次输入的金额 */
    val rememberAmount: Boolean = true,
    /** 上次输入的金额；[rememberAmount] 关闭时忽略 */
    val lastAmount: String = "100",
    val defaultBase: String = "USD",
    val defaultQuote: String = "CNY",
    val defaultTableBase: String = "USD",
    /** 换算页走势卡上次选择的区间，冷启动恢复；不在设置页展示 */
    val lastRange: TrendRange = TrendRange.MONTH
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

    /** 是否在退出应用后保留上次输入的金额 */
    fun setRememberAmount(enabled: Boolean)

    /** 记录上次输入的金额；关闭保存时不写入 */
    fun setLastAmount(amount: String)

    /** 默认换算币种对；两枚相同时忽略，避免出现「自己兑自己」 */
    fun setDefaultPair(base: String, quote: String)

    fun setDefaultTableBase(code: String)

    /** 记录走势卡上次选择的区间；与 [AppSettings.lastRange] 相同则忽略 */
    fun setLastRange(range: TrendRange)
}
