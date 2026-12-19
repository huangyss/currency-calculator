package com.exchangerate.calculator.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.exchangerate.calculator.R
import com.exchangerate.calculator.data.AppSettings
import com.exchangerate.calculator.data.CurrencyCatalog
import com.exchangerate.calculator.data.LicenseCatalog
import com.exchangerate.calculator.data.LicenseEntry
import com.exchangerate.calculator.data.ThemeMode
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.components.CurrencyDropdown
import kotlinx.coroutines.launch

/** 设置主页：外观 + 默认值 + 关于 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onFollowChange: (Boolean) -> Unit,
    onRememberAmountChange: (Boolean) -> Unit,
    onRangeChange: (TrendRange) -> Unit,
    onOpenPair: () -> Unit,
    onOpenTableBase: () -> Unit,
    onOpenAbout: () -> Unit,
    onBack: () -> Unit
) {
    var showThemeDialog by remember { mutableStateOf(false) }
    var showRangeDialog by remember { mutableStateOf(false) }

    PageScaffold(title = stringResource(R.string.settings_title), onBack = onBack) {
        SectionHeader(stringResource(R.string.settings_section_appearance))

        SettingGroup {
            SettingRow(
                title = stringResource(R.string.settings_theme),
                value = themeLabel(settings.themeMode),
                showChevron = true,
                onClick = { showThemeDialog = true }
            )
            RowDivider()

            val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            SettingRow(
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = if (dynamicSupported) {
                    stringResource(R.string.settings_dynamic_color_desc)
                } else {
                    stringResource(R.string.settings_dynamic_color_unsupported)
                },
                enabled = dynamicSupported
            ) {
                Switch(
                    checked = settings.dynamicColor && dynamicSupported,
                    enabled = dynamicSupported,
                    onCheckedChange = onDynamicColorChange
                )
            }
        }

        SectionHeader(stringResource(R.string.settings_section_defaults))

        SettingGroup {
            SettingRow(
                title = stringResource(R.string.settings_default_pair),
                value = "${settings.defaultBase} → ${settings.defaultQuote}",
                // 跟随时这一行由换算页决定，手动入口随之失效
                enabled = !settings.followConverterPair,
                showChevron = !settings.followConverterPair,
                onClick = if (settings.followConverterPair) null else onOpenPair
            )
            RowDivider()

            SettingRow(
                title = stringResource(R.string.settings_follow_pair),
                subtitle = stringResource(R.string.settings_follow_pair_desc)
            ) {
                Switch(
                    checked = settings.followConverterPair,
                    onCheckedChange = onFollowChange
                )
            }
            RowDivider()

            SettingRow(
                title = stringResource(R.string.settings_default_range),
                value = rangeLabel(settings.defaultRange),
                showChevron = true,
                onClick = { showRangeDialog = true }
            )
            RowDivider()

            SettingRow(
                title = stringResource(R.string.settings_default_table_base),
                value = settings.defaultTableBase,
                showChevron = true,
                onClick = onOpenTableBase
            )
        }

        SectionHeader(stringResource(R.string.settings_section_behavior))

        SettingGroup {
            SettingRow(
                title = stringResource(R.string.settings_remember_amount),
                subtitle = stringResource(R.string.settings_remember_amount_desc)
            ) {
                Switch(
                    checked = settings.rememberAmount,
                    onCheckedChange = onRememberAmountChange
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        SettingGroup {
            SettingRow(
                title = stringResource(R.string.settings_about),
                showChevron = true,
                onClick = onOpenAbout
            )
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showThemeDialog) {
        OptionDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries.map { it to themeLabel(it) },
            selected = settings.themeMode,
            onDismiss = { showThemeDialog = false },
            onSelect = {
                onThemeModeChange(it)
                showThemeDialog = false
            }
        )
    }

    if (showRangeDialog) {
        OptionDialog(
            title = stringResource(R.string.settings_default_range),
            options = TrendRange.entries.map { it to rangeLabel(it) },
            selected = settings.defaultRange,
            onDismiss = { showRangeDialog = false },
            onSelect = {
                onRangeChange(it)
                showRangeDialog = false
            }
        )
    }
}

/** 默认币种对：两个下拉，选到同一枚时自动对调 */
@Composable
fun DefaultPairScreen(
    base: String,
    quote: String,
    onApply: (String, String) -> Unit,
    onBack: () -> Unit
) {
    PageScaffold(title = stringResource(R.string.settings_pair_title), onBack = onBack) {
        Text(
            text = stringResource(R.string.settings_pair_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp, bottom = 12.dp)
        )

        SettingGroup {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CurrencyDropdown(
                    label = stringResource(R.string.label_from),
                    selected = CurrencyCatalog.find(base),
                    options = CurrencyCatalog.all,
                    onSelected = { picked ->
                        if (picked.code == quote) onApply(picked.code, base) else onApply(picked.code, quote)
                    }
                )
                CurrencyDropdown(
                    label = stringResource(R.string.label_to),
                    selected = CurrencyCatalog.find(quote),
                    options = CurrencyCatalog.all,
                    onSelected = { picked ->
                        if (picked.code == base) onApply(quote, picked.code) else onApply(base, picked.code)
                    }
                )
            }
        }
    }
}

/** 汇率表默认基准：单选列表 */
@Composable
fun TableBaseScreen(base: String, onPick: (String) -> Unit, onBack: () -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    PageScaffold(
        title = stringResource(R.string.settings_table_base_title),
        onBack = onBack,
        scrollable = false,
        // 列表由这里持有，标题栏的回顶动作转给它
        onScrollToTop = { scope.launch { listState.animateScrollToItem(0) } }
    ) {
        Text(
            text = stringResource(R.string.settings_table_base_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 12.dp)
        )
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState
            ) {
                itemsIndexed(CurrencyCatalog.all, key = { _, c -> c.code }) { index, currency ->
                    val selected = currency.code == base
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(currency.code) }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = currency.nameZh,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (selected) FontWeight.SemiBold else null
                            )
                            Text(
                                text = "${currency.code} · ${currency.symbol}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Text(
                                text = "✓",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (index != CurrencyCatalog.all.lastIndex) RowDivider()
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** 关于：图标、版本、项目主页、开源许可、数据来源 */
@Composable
fun AboutScreen(onOpenLicenses: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull() ?: "—"
    }

    PageScaffold(title = stringResource(R.string.about_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AppIcon(size = 76.dp)
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 14.dp)
            )
            Text(
                text = stringResource(R.string.about_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                text = stringResource(R.string.about_version, versionName),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(Modifier.height(24.dp))

        SettingGroup {
            SettingRow(
                title = stringResource(R.string.about_github),
                subtitle = "github.com/huangyss/currency-calculator",
                showChevron = true,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                "https://github.com/huangyss/currency-calculator".toUri()
                            )
                        )
                    }
                }
            )
            RowDivider()
            SettingRow(
                title = stringResource(R.string.about_license),
                subtitle = stringResource(R.string.about_license_desc),
                showChevron = true,
                onClick = onOpenLicenses
            )
            RowDivider()
            SettingRow(
                title = stringResource(R.string.about_data_source),
                subtitle = stringResource(R.string.about_data_source_body)
            )
        }

        Text(
            text = "© 2026 Horizon · 非商业开源项目",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 28.dp, bottom = 12.dp)
        )
    }
}

/** 开源许可总览：本应用 + 第三方组件，点进任一条看全文 */
@Composable
fun LicensesScreen(onOpen: (Int) -> Unit, onBack: () -> Unit) {
    PageScaffold(title = stringResource(R.string.settings_license_title), onBack = onBack) {
        Text(
            text = stringResource(R.string.settings_license_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 12.dp)
        )
        SettingGroup {
            LicenseCatalog.all.forEachIndexed { index, entry ->
                SettingRow(
                    title = entry.name,
                    subtitle = entry.licenseName,
                    showChevron = true,
                    onClick = { onOpen(index) }
                )
                if (index != LicenseCatalog.all.lastIndex) RowDivider()
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** 单条许可全文，从 raw 读取，避免把十几 KB 的法律文本编进字符串表 */
@Composable
fun LicenseDetailScreen(entry: LicenseEntry, onBack: () -> Unit) {
    // 用 LocalResources 而不是 context.resources：配置变化时会随 Composition 一起更新
    val resources = LocalResources.current
    val body = remember(entry.fullTextRes) {
        runCatching {
            resources.openRawResource(entry.fullTextRes)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
        }.getOrDefault("")
    }

    PageScaffold(title = entry.licenseName, onBack = onBack) {
        Text(
            text = entry.name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 16.dp, bottom = 8.dp)
        )
        Text(
            text = body.trim(),
            style = MaterialTheme.typography.bodySmall,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, bottom = 24.dp)
        )
    }
}

// ---------------- 通用组件 ----------------

/** 应用图标：把自适应图标的前景与背景叠在一起，裁成圆角，避免直接用 mipmap 时画成方角 */
@Composable
private fun AppIcon(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 23))
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .fillMaxSize()
                .scale(1.35f)
        )
    }
}

/**
 * 二级页通用骨架：居中标题栏 + 内容列，主 Activity 外的 [PageActivity] 也用它。
 *
 * 标题栏按钮以外的区域可点击回到顶部。内容自己管理滚动时（如 [TableBaseScreen]
 * 的 LazyColumn），通过 [onScrollToTop] 把回顶动作交给调用方。
 */
@Composable
internal fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    scrollable: Boolean = true,
    onScrollToTop: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val scrollToTop: () -> Unit = onScrollToTop ?: {
        scope.launch { scrollState.animateScrollTo(0) }
    }

    Scaffold(
        topBar = {
            PageTopBar(title = title, onBack = onBack, onTitleClick = scrollToTop)
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .then(
                        if (scrollable) {
                            Modifier.verticalScroll(scrollState)
                        } else {
                            Modifier.fillMaxSize()
                        }
                    )
            ) {
                content()
            }
        }
    }
}

/**
 * 二级页标题栏（64dp）：返回键 + 居中标题。
 *
 * 与主界面一致，标题层铺满整行、返回键叠在上面，标题两侧的空白也能点。
 */
@Composable
private fun PageTopBar(
    title: String,
    onBack: () -> Unit,
    onTitleClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .height(64.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onTitleClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                // 左右留出返回键的宽度，长标题不会被图标压住
                modifier = Modifier.padding(horizontal = 56.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left),
                    contentDescription = stringResource(R.string.action_back)
                )
            }
        }
    }
}

/** 分组容器：圆角卡片，组内行用 [RowDivider] 分隔 */
@Composable
private fun SettingGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(content = content)
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                }
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.let {
                    if (enabled) it else it.copy(alpha = 0.38f)
                },
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
        if (showChevron) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(18.dp)
            )
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun <T> OptionDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = value == selected,
                                role = Role.RadioButton,
                                onClick = { onSelect(value) }
                            )
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    }
)

@Composable
private fun rangeLabel(range: TrendRange): String = stringResource(
    when (range) {
        TrendRange.MONTH -> R.string.range_month
        TrendRange.QUARTER -> R.string.range_quarter
        TrendRange.YEAR -> R.string.range_year
        TrendRange.FIVE_YEARS -> R.string.range_5y
    }
)
