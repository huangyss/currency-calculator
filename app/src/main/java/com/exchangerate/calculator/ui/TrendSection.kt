package com.exchangerate.calculator.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.exchangerate.calculator.R
import com.exchangerate.calculator.TrendState
import com.exchangerate.calculator.data.Currency
import com.exchangerate.calculator.data.RateErrorKind
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.theme.isDarkSurface
import com.exchangerate.calculator.ui.components.ChartAxisLabels
import com.exchangerate.calculator.ui.components.RateChart
import com.exchangerate.calculator.ui.components.SkeletonBox
import com.exchangerate.calculator.ui.components.SkeletonLine
import java.util.Locale

/**
 * 换算页底部的汇率走势卡：币种对跟随上方换算选择，只保留区间切换。
 * 加载、错误、空数据都在卡片内部就地展示，不挤占换算结果。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendSection(
    trend: TrendState,
    base: Currency,
    quote: Currency,
    onRangeChange: (TrendRange) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val series = trend.series
    val sameCurrency = trend.base == trend.quote

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // ---------- 标题与区间 ----------
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_trend),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.label_trend),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.label_trend_pair,
                            base.code,
                            quote.code,
                            base.nameZh,
                            quote.nameZh
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (trend.stale) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = stringResource(R.string.msg_cached),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TrendRange.entries.forEach { range ->
                    FilterChip(
                        selected = trend.range == range,
                        onClick = { onRangeChange(range) },
                        label = { Text(stringResource(range.labelRes())) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(12.dp))

            // ---------- 图表 / 状态 ----------
            when {
                sameCurrency -> HintText(stringResource(R.string.msg_trend_same_currency))

                series == null && trend.error != null -> TrendInlineError(
                    kind = trend.error,
                    onRetry = onRetry
                )

                series == null && trend.loading -> TrendSkeleton()

                series == null || series.isEmpty -> HintText(stringResource(R.string.msg_trend_empty))

                // 切换币种/区间后请求失败：手上的图属于上一个选择，不能再按当前选择展示
                trend.outdated && !trend.loading -> TrendInlineError(
                    kind = trend.error ?: RateErrorKind.UNKNOWN,
                    onRetry = onRetry
                )

                series.points.size < 2 -> HintText(stringResource(R.string.msg_trend_too_few))

                else -> TrendChartBlock(
                    series = series,
                    trend = trend,
                    base = base,
                    quote = quote,
                    onRetry = onRetry
                )
            }
        }
    }
}

/**
 * 图表主体。切换币种或区间时不清空内容，而是把旧图淡化后盖一层遮罩，
 * 新数据到达再整体替换——这样卡片高度始终不变，不会出现塌陷式的闪动。
 */
@Composable
private fun TrendChartBlock(
    series: RateSeries,
    trend: TrendState,
    base: Currency,
    quote: Currency,
    onRetry: () -> Unit
) {
    val switching = trend.loading
    val dim by animateFloatAsState(
        targetValue = if (switching) 0.25f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "trendDim"
    )

    Box {
        Column(modifier = Modifier.alpha(dim)) {
            // 同区间刷新失败但旧图还在：留着图，上面加一行提示，不让整块内容消失
            trend.error?.let { kind ->
                TrendRefreshError(kind = kind, onRetry = onRetry)
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = stringResource(R.string.msg_trading_days, series.points.size),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            RateChart(
                series = series,
                height = 176.dp,
                contentDescription = stringResource(
                    R.string.desc_trend_chart,
                    base.code,
                    quote.code,
                    stringResource(trend.range.labelRes()),
                    FormatUtils.formatRate(series.latest?.rate ?: Double.NaN),
                    changePercentText(series)
                )
            )
            ChartAxisLabels(series = series)
            Spacer(Modifier.height(16.dp))
            TrendStats(series = series)
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.msg_trend_source),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (switching) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shadowElevation = 2.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(
                                R.string.msg_trend_switching,
                                stringResource(trend.range.labelRes())
                            ),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

private fun TrendRange.labelRes(): Int = when (this) {
    TrendRange.MONTH -> R.string.range_month
    TrendRange.QUARTER -> R.string.range_quarter
    TrendRange.YEAR -> R.string.range_year
    TrendRange.FIVE_YEARS -> R.string.range_5y
}

/** 区间涨跌的百分比文本；数据不足两个点时返回短横线 */
private fun changePercentText(series: RateSeries): String {
    val ratio = series.changeRatio ?: return "—"
    val percent = ratio * 100
    val sign = if (percent > 0) "+" else ""
    return sign + String.format(Locale.US, "%.2f%%", percent)
}

@Composable
private fun TrendRefreshError(kind: RateErrorKind, onRetry: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(
                R.string.msg_trend_refresh_failed,
                stringResource(kind.messageRes())
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetry) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun TrendStats(series: RateSeries) {
    // 涨跌配色随应用主题（而非系统深浅）：应用主题固定浅色 / 深色时视觉保持一致
    val dark = MaterialTheme.colorScheme.isDarkSurface()
    val upColor = if (dark) Color(0xFFEF9A9A) else Color(0xFFC62828)
    val downColor = if (dark) Color(0xFFA5D6A7) else Color(0xFF2E7D32)
    val ratio = series.changeRatio
    val changeColor = when {
        ratio == null -> MaterialTheme.colorScheme.onSurface
        ratio > 0 -> upColor
        ratio < 0 -> downColor
        else -> MaterialTheme.colorScheme.onSurface
    }
    val changeText = changePercentText(series)

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatItem(
            label = stringResource(R.string.label_latest),
            value = FormatUtils.formatRate(series.latest?.rate ?: Double.NaN),
            caption = series.latest?.date?.toString(),
            modifier = Modifier.weight(1f)
        )
        StatItem(
            label = stringResource(R.string.label_change),
            value = changeText,
            caption = stringResource(R.string.label_change_caption),
            valueColor = changeColor,
            modifier = Modifier.weight(1f)
        )
    }

    Spacer(Modifier.height(12.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatItem(
            label = stringResource(R.string.label_high),
            value = FormatUtils.formatRate(series.highest?.rate ?: Double.NaN),
            caption = series.highest?.date?.toString(),
            modifier = Modifier.weight(1f)
        )
        StatItem(
            label = stringResource(R.string.label_low),
            value = FormatUtils.formatRate(series.lowest?.rate ?: Double.NaN),
            caption = series.lowest?.date?.toString(),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatItem(
    label: String,
    value: String,
    caption: String?,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (caption != null) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 走势卡加载态：图表位与统计行都按终态尺寸占位，
 * 数据到达后高度不塌陷；用真实字号的透明文字撑高，放大字体也不裁切。
 */
@Composable
private fun TrendSkeleton() {
    Column {
        SkeletonLine(72.dp, MaterialTheme.typography.labelMedium)
        Spacer(Modifier.height(8.dp))
        SkeletonBox(height = 176.dp, modifier = Modifier.fillMaxWidth())
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            SkeletonLine(64.dp, MaterialTheme.typography.labelSmall)
            SkeletonLine(64.dp, MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatSkeleton(Modifier.weight(1f))
            StatSkeleton(Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatSkeleton(Modifier.weight(1f))
            StatSkeleton(Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        SkeletonLine(188.dp, MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun StatSkeleton(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        SkeletonLine(40.dp, MaterialTheme.typography.labelMedium)
        SkeletonLine(72.dp, MaterialTheme.typography.titleLarge)
        SkeletonLine(56.dp, MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TrendInlineError(kind: RateErrorKind, onRetry: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.msg_trend_error),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.error
        )
        Text(
            text = stringResource(kind.messageRes()),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(
            onClick = onRetry,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Text(stringResource(R.string.action_retry))
        }
    }
}

@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp)
    )
}
