package com.exchangerate.calculator.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.exchangerate.calculator.data.CurrencyCatalog
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.components.ChartAxisLabels
import com.exchangerate.calculator.ui.components.CurrencyDropdown
import com.exchangerate.calculator.ui.components.RateChart
import java.util.Locale

/**
 * 走势页：选币种与区间，查看欧洲央行历史汇率折线图与区间统计
 * @param offers 可选币种（受当前汇率快照支持范围限制）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrendScreen(
    trend: TrendState,
    offers: List<Currency>,
    onBaseChange: (String) -> Unit,
    onQuoteChange: (String) -> Unit,
    onRangeChange: (TrendRange) -> Unit,
    onSwap: () -> Unit,
    onRetry: () -> Unit,
    onEnsureLoaded: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { onEnsureLoaded() }

    val baseCurrency = CurrencyCatalog.find(trend.base)
    val quoteCurrency = CurrencyCatalog.find(trend.quote)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---------- 币种与区间 ----------
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CurrencyDropdown(
                        label = stringResource(R.string.label_from),
                        selected = baseCurrency,
                        options = offers,
                        onSelected = { onBaseChange(it.code) },
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(
                        onClick = onSwap,
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap),
                            contentDescription = stringResource(R.string.action_swap)
                        )
                    }
                    CurrencyDropdown(
                        label = stringResource(R.string.label_to),
                        selected = quoteCurrency,
                        options = offers,
                        onSelected = { onQuoteChange(it.code) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(12.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TrendRange.entries.forEach { range ->
                        FilterChip(
                            selected = trend.range == range,
                            onClick = { onRangeChange(range) },
                            label = { Text(stringResource(range.labelRes())) }
                        )
                    }
                }
            }
        }

        // ---------- 图表 / 状态 ----------
        val series = trend.series
        when {
            trend.error != null -> TrendError(message = trend.error, onRetry = onRetry)

            series == null -> TrendLoading()

            series.isEmpty -> TrendEmpty()

            else -> {
                TrendChartCard(
                    series = series,
                    base = baseCurrency,
                    quote = quoteCurrency,
                    stale = trend.stale
                )
                TrendStatCard(series = series)
            }
        }
    }
}

private fun TrendRange.labelRes(): Int = when (this) {
    TrendRange.WEEK -> R.string.range_week
    TrendRange.MONTH -> R.string.range_month
    TrendRange.QUARTER -> R.string.range_quarter
    TrendRange.YEAR -> R.string.range_year
}

@Composable
private fun TrendChartCard(
    series: RateSeries,
    base: Currency,
    quote: Currency,
    stale: Boolean
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${base.code} → ${quote.code}",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${base.nameZh}兑${quote.nameZh} · " +
                            stringResource(R.string.msg_trading_days, series.points.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (stale) {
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

            if (series.points.size < 2) {
                Text(
                    text = stringResource(R.string.msg_trend_too_few),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 32.dp)
                )
            } else {
                RateChart(series = series)
                ChartAxisLabels(series = series)
            }
        }
    }
}

@Composable
private fun TrendStatCard(series: RateSeries) {
    val dark = isSystemInDarkTheme()
    val upColor = if (dark) Color(0xFFEF9A9A) else Color(0xFFC62828)
    val downColor = if (dark) Color(0xFFA5D6A7) else Color(0xFF2E7D32)
    val ratio = series.changeRatio
    val changeColor = when {
        ratio == null -> MaterialTheme.colorScheme.onSurface
        ratio > 0 -> upColor
        ratio < 0 -> downColor
        else -> MaterialTheme.colorScheme.onSurface
    }
    val changeText = ratio?.let {
        val percent = it * 100
        val sign = if (percent > 0) "+" else ""
        sign + String.format(Locale.US, "%.2f%%", percent)
    } ?: "—"

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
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
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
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

            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.msg_trend_source),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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

@Composable
private fun TrendLoading() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.msg_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TrendEmpty() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.msg_trend_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun TrendError(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.msg_trend_error),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f),
                textAlign = TextAlign.Center
            )
            OutlinedButton(onClick = onRetry) {
                Text(stringResource(R.string.action_retry))
            }
        }
    }
}
