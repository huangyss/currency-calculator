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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.exchangerate.calculator.data.CurrencyCatalog
import com.exchangerate.calculator.ui.ConverterScreen
import com.exchangerate.calculator.ui.RatesTableScreen
import com.exchangerate.calculator.ui.TrendScreen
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
fun MainApp(viewModel: MainViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val converter by viewModel.converter.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val trend by viewModel.trend.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // 平板双栏时右侧在「汇率表 / 走势」之间切换，与左栏的换算固定并排
    var rightTab by rememberSaveable { mutableIntStateOf(0) }
    val widthClass = currentWindowWidthClass()

    val refresh: () -> Unit = { viewModel.refresh(force = true) }

    // 走势页的可选币种与实时汇率保持一致（只列出 ECB 支持且当前快照里有的币种）
    val availableCurrencies = CurrencyCatalog.availableIn(
        (uiState as? RatesUiState.Success)?.snapshot?.rates ?: emptyMap()
    )

    // 三个功能屏内容（各布局按需携带尺寸修饰符）
    val converterScreen: @Composable (Modifier) -> Unit = { m ->
        ConverterScreen(
            converter = converter,
            ratesState = uiState,
            onAmountChange = viewModel::onAmountChange,
            onFromChange = viewModel::onFromChange,
            onToChange = viewModel::onToChange,
            onSwap = viewModel::swap,
            onRetry = refresh,
            modifier = m
        )
    }
    val ratesScreen: @Composable (Modifier) -> Unit = { m ->
        RatesTableScreen(
            ratesState = uiState,
            baseCode = converter.fromCode,
            onBaseChange = viewModel::onFromChange,
            onPickTarget = { code ->
                viewModel.onToChange(code)
                selectedTab = 0
            },
            onRetry = refresh,
            modifier = m
        )
    }
    val trendScreen: @Composable (Modifier) -> Unit = { m ->
        TrendScreen(
            trend = trend,
            offers = availableCurrencies,
            onBaseChange = viewModel::onTrendBaseChange,
            onQuoteChange = viewModel::onTrendQuoteChange,
            onRangeChange = viewModel::onTrendRangeChange,
            onSwap = viewModel::swapTrend,
            onRetry = viewModel::reloadTrend,
            onEnsureLoaded = { viewModel.ensureTrendLoaded(converter.fromCode, converter.toCode) },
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
            // ---------- 手机竖屏：顶部 Tab + 单栏 ----------
            WindowWidthClass.COMPACT -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    val labels = listOf(
                        R.string.tab_convert,
                        R.string.tab_rates,
                        R.string.tab_trend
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

                when (selectedTab) {
                    0 -> converterScreen(Modifier.fillMaxSize())
                    1 -> ratesScreen(Modifier.fillMaxSize())
                    else -> trendScreen(Modifier.fillMaxSize())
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
                    NavigationRailItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_trend),
                                contentDescription = null
                            )
                        },
                        label = { Text(stringResource(R.string.tab_trend)) }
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
                        1 -> ratesScreen(contentModifier)
                        else -> trendScreen(contentModifier)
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
                // 右栏：汇率表 / 走势 二选一（弹性宽度，独立滚动）
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    PrimaryTabRow(selectedTabIndex = rightTab) {
                        Tab(
                            selected = rightTab == 0,
                            onClick = { rightTab = 0 },
                            text = { Text(stringResource(R.string.tab_rates)) }
                        )
                        Tab(
                            selected = rightTab == 1,
                            onClick = { rightTab = 1 },
                            text = { Text(stringResource(R.string.tab_trend)) }
                        )
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                    when (rightTab) {
                        0 -> ratesScreen(Modifier.fillMaxSize())
                        else -> trendScreen(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
