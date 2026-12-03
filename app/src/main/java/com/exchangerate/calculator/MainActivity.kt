package com.exchangerate.calculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.exchangerate.calculator.ui.ConverterScreen
import com.exchangerate.calculator.ui.RatesTableScreen
import com.exchangerate.calculator.ui.WindowWidthClass
import com.exchangerate.calculator.ui.currentWindowWidthClass
import com.exchangerate.calculator.ui.theme.CurrencyCalcTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CurrencyCalcTheme {
                MainApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp(
    viewModel: MainViewModel = viewModel(
        factory = MainViewModel.factory(LocalContext.current)
    )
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

    val widthClass = currentWindowWidthClass()

    val refresh: () -> Unit = { viewModel.refresh(force = true) }

    // 换算页及其底部的走势卡
    val converterScreen: @Composable (Modifier) -> Unit = { m ->
        ConverterScreen(
            converter = converter,
            ratesState = uiState,
            trend = trend,
            onAmountChange = viewModel::onAmountChange,
            onFromChange = viewModel::onFromChange,
            onToChange = viewModel::onToChange,
            onSwap = viewModel::swap,
            onRetry = refresh,
            onTrendRangeChange = viewModel::onTrendRangeChange,
            onRetryTrend = viewModel::reloadTrend,
            modifier = m
        )
    }
    val ratesScreen: @Composable (Modifier) -> Unit = { m ->
        RatesTableScreen(
            ratesState = uiState,
            baseCode = tableBase,
            onBaseChange = viewModel::onTableBaseChange,
            onPickTarget = { code ->
                viewModel.onToChange(code)
                selectedTab = 0
            },
            onRetry = refresh,
            modifier = m
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    // 已有数据时的后台刷新：给一个轻量进度提示，不清空当前内容
                    if (isRefreshing && uiState is RatesUiState.Success) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    IconButton(onClick = refresh, enabled = !isRefreshing) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }
                },
                scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
            )
        }
    ) { innerPadding ->
        when (widthClass) {
            // ---------- 手机竖屏：顶部 Tab + 左右横滑 ----------
            WindowWidthClass.COMPACT -> {
                val pagerState = rememberPagerState(initialPage = selectedTab, pageCount = { 2 })

                // 手指翻页后同步标签
                LaunchedEffect(pagerState.currentPage) {
                    selectedTab = pagerState.currentPage
                }
                // 点标签，或从汇率表点选币种跳回换算页时，页面跟着走
                LaunchedEffect(selectedTab) {
                    if (pagerState.currentPage != selectedTab) {
                        pagerState.animateScrollToPage(selectedTab)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    PrimaryTabRow(selectedTabIndex = selectedTab) {
                        val labels = listOf(
                            R.string.tab_convert,
                            R.string.tab_rates
                        )
                        labels.forEachIndexed { index, labelRes ->
                            Tab(
                                selected = selectedTab == index,
                                onClick = { selectedTab = index },
                                text = { Text(stringResource(labelRes)) }
                            )
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp)

                    HorizontalPager(
                        state = pagerState,
                        // 在 Column 里必须用 weight：fillMaxSize 会按父约束算高度，导致下沿被裁
                        modifier = Modifier.weight(1f)
                    ) { page ->
                        when (page) {
                            0 -> converterScreen(Modifier.fillMaxSize())
                            else -> ratesScreen(Modifier.fillMaxSize())
                        }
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
                        onClick = { selectedTab = 0 },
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
                        onClick = { selectedTab = 1 },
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
