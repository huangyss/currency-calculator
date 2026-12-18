package com.exchangerate.calculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.exchangerate.calculator.data.AppSettings
import com.exchangerate.calculator.data.SettingsStore
import com.exchangerate.calculator.data.ThemeMode
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.ConverterScreen
import com.exchangerate.calculator.ui.RatesTableScreen
import com.exchangerate.calculator.ui.WindowWidthClass
import com.exchangerate.calculator.ui.currentWindowWidthClass
import com.exchangerate.calculator.ui.theme.CurrencyCalcTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.factory(applicationContext)
    }

    private lateinit var settingsStore: SettingsStore
    private var lastSettings: AppSettings? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settingsStore = SettingsStore.get(applicationContext)
        lastSettings = settingsStore.settings.value

        setContent {
            val settings by settingsStore.settings.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            CurrencyCalcTheme(
                darkTheme = darkTheme,
                dynamicColor = settings.dynamicColor
            ) {
                MainApp(
                    viewModel = viewModel,
                    onOpenSettings = {
                        startActivity(PageActivity.newIntent(this, PageKind.SETTINGS))
                    }
                )
            }
        }
    }

    /**
     * 设置页是独立 Activity，改完默认值返回主界面时在这里同步。
     * 只应用真正变化过的项——否则用户在主界面手动选的币种会被设置里的默认值覆盖。
     */
    override fun onResume() {
        super.onResume()
        val current = settingsStore.settings.value
        val previous = lastSettings ?: return
        lastSettings = current
        // 刚在设置里打开「保存输入金额」：把当前会话的金额立即补记一次，
        // 否则从设置页直接退出时，主界面不会再收到 onStop
        if (!previous.rememberAmount && current.rememberAmount) {
            viewModel.saveAmount()
        }
        // 跟随换算页：默认值以当前会话为准，把币种对写回设置
        if (current.followConverterPair) {
            viewModel.syncDefaultPairFromConverter()
            return
        }
        if (previous.defaultBase != current.defaultBase ||
            previous.defaultQuote != current.defaultQuote
        ) {
            viewModel.applyDefaultPair(current.defaultBase, current.defaultQuote)
        }
        if (previous.defaultRange != current.defaultRange) {
            viewModel.applyDefaultRange(current.defaultRange)
        }
        if (previous.defaultTableBase != current.defaultTableBase) {
            viewModel.applyDefaultTableBase(current.defaultTableBase)
        }
    }

    override fun onStop() {
        super.onStop()
        // 退出或切到后台时记下当前金额；设置里关闭「保存输入金额」时不写
        viewModel.saveAmount()
    }
}

@Composable
fun MainApp(
    viewModel: MainViewModel,
    onOpenSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val converter by viewModel.converter.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val trend by viewModel.trend.collectAsStateWithLifecycle()
    val tableBase by viewModel.tableBase.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // 从后台回来时按发布时刻复检：数据跨过央行发布周期才重新拉取
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshIfStale()
    }

    MainScaffold(
        widthClass = currentWindowWidthClass(),
        selectedTab = selectedTab,
        onSelectTab = { selectedTab = it },
        uiState = uiState,
        converter = converter,
        isRefreshing = isRefreshing,
        trend = trend,
        tableBase = tableBase,
        onRefresh = { viewModel.refresh(force = true) },
        onOpenSettings = onOpenSettings,
        onAmountChange = viewModel::onAmountChange,
        onFromChange = viewModel::onFromChange,
        onToChange = viewModel::onToChange,
        onSwap = viewModel::swap,
        onTableBaseChange = viewModel::onTableBaseChange,
        onPickTarget = { code ->
            viewModel.onToChange(code)
            selectedTab = 0
        },
        onTrendRangeChange = viewModel::onTrendRangeChange,
        onRetryTrend = viewModel::reloadTrend
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(
    widthClass: WindowWidthClass,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    uiState: RatesUiState,
    converter: ConverterState,
    isRefreshing: Boolean,
    trend: TrendState,
    tableBase: String,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onAmountChange: (String) -> Unit,
    onFromChange: (String) -> Unit,
    onToChange: (String) -> Unit,
    onSwap: () -> Unit,
    onTableBaseChange: (String) -> Unit,
    onPickTarget: (String) -> Unit,
    onTrendRangeChange: (TrendRange) -> Unit,
    onRetryTrend: () -> Unit
) {
    // 点标题栏回到顶部。安卓的状态栏是 SystemUI 的独立窗口，那条区域里的触摸
    // 不会分发给应用（iOS 的 scrollsToTop 在 Android 没有对应实现），
    // 所以把入口放在紧贴状态栏的标题栏上，按钮以外的区域都可点。
    val converterScroll = rememberScrollState()
    val tableListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val scrollToTop: () -> Unit = {
        when {
            // 双栏各自独立滚动，两栏一起回顶
            widthClass == WindowWidthClass.EXPANDED -> {
                scope.launch { converterScroll.animateScrollTo(0) }
                scope.launch { tableListState.animateScrollToItem(0) }
            }
            selectedTab == 1 -> scope.launch { tableListState.animateScrollToItem(0) }
            else -> scope.launch { converterScroll.animateScrollTo(0) }
        }
    }

    // 换算页及其底部的走势卡
    val converterScreen: @Composable (Modifier) -> Unit = { m ->
        ConverterScreen(
            converter = converter,
            ratesState = uiState,
            trend = trend,
            onAmountChange = onAmountChange,
            onFromChange = onFromChange,
            onToChange = onToChange,
            onSwap = onSwap,
            onRetry = onRefresh,
            onTrendRangeChange = onTrendRangeChange,
            onRetryTrend = onRetryTrend,
            modifier = m,
            scrollState = converterScroll
        )
    }
    val ratesScreen: @Composable (Modifier) -> Unit = { m ->
        RatesTableScreen(
            ratesState = uiState,
            baseCode = tableBase,
            onBaseChange = onTableBaseChange,
            onPickTarget = onPickTarget,
            onRetry = onRefresh,
            modifier = m,
            listState = tableListState
        )
    }

    val actions: @Composable RowScope.() -> Unit = {
        // 已有数据时的后台刷新：给一个轻量进度提示，不清空当前内容
        if (isRefreshing && uiState is RatesUiState.Success) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
        }
        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
            Icon(
                painter = painterResource(R.drawable.ic_refresh),
                contentDescription = stringResource(R.string.action_refresh)
            )
        }
        IconButton(onClick = onOpenSettings) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.action_settings)
            )
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (widthClass == WindowWidthClass.COMPACT) {
                MainTopBar(
                    title = stringResource(R.string.app_name),
                    onTitleClick = scrollToTop,
                    actions = actions
                )
            } else {
                // 横屏/平板改用 48dp 紧凑标题栏：原来 64dp 的栏在横屏里占掉太多垂直空间
                CompactTopBar(
                    title = stringResource(R.string.app_name),
                    onTitleClick = scrollToTop,
                    actions = actions
                )
            }
        },
        // 手机竖屏的导航栏放在底部；横屏与平板走侧边栏，不受影响
        bottomBar = {
            if (widthClass == WindowWidthClass.COMPACT) {
                MainBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = onSelectTab
                )
            }
        }
    ) { innerPadding ->
        when (widthClass) {
            // ---------- 手机竖屏：底部导航 + 左右横滑 ----------
            WindowWidthClass.COMPACT -> {
                val pagerState = rememberPagerState(initialPage = selectedTab, pageCount = { 2 })

                // 手指翻页后同步标签
                LaunchedEffect(pagerState.currentPage) {
                    onSelectTab(pagerState.currentPage)
                }
                // 点导航项，或从汇率表点选币种跳回换算页时，页面跟着走
                LaunchedEffect(selectedTab) {
                    if (pagerState.currentPage != selectedTab) {
                        pagerState.animateScrollToPage(selectedTab)
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) { page ->
                    when (page) {
                        0 -> converterScreen(Modifier.fillMaxSize())
                        else -> ratesScreen(Modifier.fillMaxSize())
                    }
                }
            }

            // ---------- 手机横屏 / 平板竖屏：侧边导航栏 + 单栏居中 ----------
            WindowWidthClass.MEDIUM -> Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                NavigationRail {
                    NavigationRailItem(
                        selected = selectedTab == 0,
                        onClick = { onSelectTab(0) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_swap),
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.tab_convert)) }
                    )
                    NavigationRailItem(
                        selected = selectedTab == 1,
                        onClick = { onSelectTab(1) },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_list),
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.tab_rates)) }
                    )
                }
                VerticalDivider(thickness = 0.5.dp)

                // 内容居中限宽，避免超宽屏上控件被拉伸
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                    when (selectedTab) {
                        0 -> converterScreen(contentModifier)
                        else -> ratesScreen(contentModifier)
                    }
                }
            }

            // ---------- 平板横屏 / 折叠屏展开：双栏并排 ----------
            WindowWidthClass.EXPANDED -> Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // 左栏：换算（固定宽度，独立滚动）
                converterScreen(
                    Modifier
                        .width(440.dp)
                        .fillMaxHeight()
                )
                VerticalDivider(thickness = 1.dp)
                // 右栏：汇率表（走势已并入左栏换算页底部）
                ratesScreen(Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * 主界面标题栏（64dp）：标题居中，右侧动作区。
 *
 * 标题层铺满整行、动作区叠在上面。这样按钮以外的地方（包括标题两侧的空白）
 * 都能点击回到顶部，按钮自身的点击不受影响。
 */
@Composable
private fun MainTopBar(
    title: String,
    onTitleClick: () -> Unit,
    actions: @Composable RowScope.() -> Unit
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
                    // 不显示水波纹：整行泛起的涟漪太抢眼，滚动动画本身就是反馈
                    indication = null,
                    onClick = onTitleClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

/**
 * 手机竖屏的底部导航栏。
 *
 * 没有直接用 M3 的 NavigationBar：它固定 80dp 高，竖屏手机上占得偏多。
 * 这里是 60dp 的紧凑版——图标放在 56×28 的胶囊指示器里，标签在下，
 * 手势条安全区单独补在栏下，总高比标准矮 20dp。
 *
 * 背景用 surface 而不是 surfaceContainer：内置配色没有定义 surfaceContainer，
 * 回落值带一层偏紫的底色，和青绿主题不搭。
 */
@Composable
private fun MainBottomBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        HorizontalDivider(thickness = 0.5.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomBarItem(
                selected = selectedTab == 0,
                onClick = { onSelectTab(0) },
                iconRes = R.drawable.ic_swap,
                labelRes = R.string.tab_convert
            )
            BottomBarItem(
                selected = selectedTab == 1,
                onClick = { onSelectTab(1) },
                iconRes = R.drawable.ic_list,
                labelRes = R.string.tab_rates
            )
        }
    }
}

/** 底部导航的一项：胶囊指示器 + 图标 + 标签，选中时指示器与文字同时提亮 */
@Composable
private fun RowScope.BottomBarItem(
    selected: Boolean,
    onClick: () -> Unit,
    @DrawableRes iconRes: Int,
    @StringRes labelRes: Int
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(28.dp)
                .background(
                    color = if (selected) colors.secondaryContainer else Color.Transparent,
                    shape = RoundedCornerShape(14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant
        )
    }
}

/**
 * 紧凑标题栏：48dp 内容高度 + 状态栏/刘海安全区。
 *
 * 用 insets padding 而不是写死总高：隐藏状态栏时 inset 归零，标题栏自然贴顶；
 * 分屏等系统强制显示状态栏的场景下又会自动让开，不会压到系统图标上。
 */
@Composable
private fun CompactTopBar(
    title: String,
    onTitleClick: () -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onTitleClick
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            actions()
        }
        HorizontalDivider(thickness = 0.5.dp)
    }
}
