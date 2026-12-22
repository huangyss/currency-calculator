package com.exchangerate.calculator

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.graphics.drawable.toDrawable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.exchangerate.calculator.data.AppSettings
import com.exchangerate.calculator.data.LicenseCatalog
import com.exchangerate.calculator.data.SettingsStore
import com.exchangerate.calculator.data.ThemeMode
import com.exchangerate.calculator.ui.AboutScreen
import com.exchangerate.calculator.ui.DefaultPairScreen
import com.exchangerate.calculator.ui.LicenseDetailScreen
import com.exchangerate.calculator.ui.LicensesScreen
import com.exchangerate.calculator.ui.SettingsScreen
import com.exchangerate.calculator.ui.TableBaseScreen
import com.exchangerate.calculator.ui.theme.CurrencyCalcTheme

/** 二级页面类型，随 Intent 一起传进 [PageActivity] */
enum class PageKind { SETTINGS, PAIR, TABLE_BASE, ABOUT, LICENSES, LICENSE_DETAIL }

/**
 * 二级页面宿主。
 *
 * 每个页面是一个独立的 Activity 实例，转场由系统 WindowManager 接管——用的是
 * `android:Theme.Material` 自带的 `activityOpenEnter/Exit` 动画，因此和系统设置、
 * 各 ROM 定制过的进入/返回动画保持一致，而不是应用内自己画。
 *
 * 只用一个 Activity 类、靠 Intent extra 区分页面：系统转场只关心「是否启动了新
 * Activity」，与类名无关，所以没必要为六个页面写六个子类。
 */
class PageActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val store = SettingsStore.get(applicationContext)
        // 系统在转场时会先画窗口底色。这里按当前主题设成与 Compose background 同色，
        // 否则深色模式下每次进二级页都会闪一下白色（themes.xml 只覆盖了跟随系统的情况）。
        val dark = store.settings.value.isDark(resources.configuration)
        window.setBackgroundDrawable(
            (if (dark) WINDOW_BG_DARK else WINDOW_BG_LIGHT).toDrawable()
        )
        enableEdgeToEdge()

        val kind = intent.getStringExtra(EXTRA_PAGE)
            ?.let { runCatching { PageKind.valueOf(it) }.getOrNull() }
            ?: PageKind.SETTINGS
        val licenseIndex = intent.getIntExtra(EXTRA_LICENSE, 0)

        setContent {
            val settings by store.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            CurrencyCalcTheme(darkTheme = darkTheme, dynamicColor = settings.dynamicColor) {
                when (kind) {
                    PageKind.SETTINGS -> SettingsScreen(
                        settings = settings,
                        onThemeModeChange = store::setThemeMode,
                        onDynamicColorChange = store::setDynamicColor,
                        onRememberAmountChange = store::setRememberAmount,
                        onRangeChange = store::setDefaultRange,
                        onOpenPair = { open(PageKind.PAIR) },
                        onOpenTableBase = { open(PageKind.TABLE_BASE) },
                        onOpenAbout = { open(PageKind.ABOUT) },
                        onBack = { finish() }
                    )

                    PageKind.PAIR -> DefaultPairScreen(
                        base = settings.defaultBase,
                        quote = settings.defaultQuote,
                        follow = settings.followConverterPair,
                        onFollowChange = store::setFollowConverterPair,
                        onApply = store::setDefaultPair,
                        onBack = { finish() }
                    )

                    PageKind.TABLE_BASE -> TableBaseScreen(
                        base = settings.defaultTableBase,
                        onPick = {
                            store.setDefaultTableBase(it)
                            finish()
                        },
                        onBack = { finish() }
                    )

                    PageKind.ABOUT -> AboutScreen(
                        onOpenLicenses = { open(PageKind.LICENSES) },
                        onBack = { finish() }
                    )

                    PageKind.LICENSES -> LicensesScreen(
                        onOpen = { open(PageKind.LICENSE_DETAIL, it) },
                        onBack = { finish() }
                    )

                    PageKind.LICENSE_DETAIL -> LicenseDetailScreen(
                        entry = LicenseCatalog.all.getOrElse(licenseIndex) {
                            LicenseCatalog.all.first()
                        },
                        onBack = { finish() }
                    )
                }
            }
        }
    }

    private fun open(kind: PageKind, licenseIndex: Int = 0) {
        startActivity(newIntent(this, kind, licenseIndex))
    }

    companion object {
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_LICENSE = "license_index"

        /** 与 ui/theme/Color.kt 的 BackgroundLight / BackgroundDark 保持一致 */
        private val WINDOW_BG_LIGHT = 0xFFF5FAFA.toInt()
        private val WINDOW_BG_DARK = 0xFF101413.toInt()

        fun newIntent(context: Context, kind: PageKind, licenseIndex: Int = 0): Intent =
            Intent(context, PageActivity::class.java)
                .putExtra(EXTRA_PAGE, kind.name)
                .putExtra(EXTRA_LICENSE, licenseIndex)
    }
}

/** 窗口底色判断：只用于 Activity 启动那一刻，早于 Compose 取到设置 */
private fun AppSettings.isDark(configuration: Configuration): Boolean = when (themeMode) {
    ThemeMode.SYSTEM ->
        (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
