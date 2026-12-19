package com.exchangerate.calculator.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.exchangerate.calculator.ConverterState
import com.exchangerate.calculator.R
import com.exchangerate.calculator.RatesUiState
import com.exchangerate.calculator.TrendState
import com.exchangerate.calculator.data.Currency
import com.exchangerate.calculator.data.CurrencyCatalog
import com.exchangerate.calculator.data.RateErrorKind
import com.exchangerate.calculator.data.TrendRange
import com.exchangerate.calculator.ui.components.CurrencyDropdown
import com.exchangerate.calculator.ui.components.SkeletonLine

/**
 * 换算页：金额输入 + 币种选择 + 互换 + 结果展示，底部附带同币种对的汇率走势
 * @param modifier 外层容器修饰符（平板双栏/单栏限宽等场景由调用方控制尺寸）
 */
@Composable
fun ConverterScreen(
    converter: ConverterState,
    ratesState: RatesUiState,
    trend: TrendState,
    onAmountChange: (String) -> Unit,
    onFromChange: (String) -> Unit,
    onToChange: (String) -> Unit,
    onSwap: () -> Unit,
    onRetry: () -> Unit,
    onTrendRangeChange: (TrendRange) -> Unit,
    onRetryTrend: () -> Unit,
    modifier: Modifier = Modifier,
    /** 由调用方持有，便于标题栏「点击回到顶部」控制滚动位置 */
    scrollState: ScrollState = rememberScrollState()
) {
    val fromCurrency = CurrencyCatalog.find(converter.fromCode)
    val toCurrency = CurrencyCatalog.find(converter.toCode)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---------- 输入卡片 ----------
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                OutlinedTextField(
                    value = converter.amountInput,
                    onValueChange = onAmountChange,
                    label = { Text(stringResource(R.string.label_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = MaterialTheme.typography.headlineMedium,
                    supportingText = { Text(stringResource(R.string.label_amount_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))

                // 快捷金额
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf("100", "500", "1000", "5000").forEach { quick ->
                        SuggestionChip(
                            onClick = { onAmountChange(quick) },
                            label = {
                                Text(
                                    text = quick,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // 币种选择 + 互换
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val options = CurrencyCatalog.availableIn(
                        (ratesState as? RatesUiState.Success)?.snapshot?.rates ?: emptyMap()
                    )
                    CurrencyDropdown(
                        label = stringResource(R.string.label_from),
                        selected = fromCurrency,
                        options = options,
                        onSelected = { onFromChange(it.code) },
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
                        selected = toCurrency,
                        options = options,
                        onSelected = { onToChange(it.code) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // ---------- 结果区域 ----------
        // 三态之间高度不同时用同一容器过渡，避免错误态切换时瞬跳
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        ) {
            when (ratesState) {
                is RatesUiState.Loading -> ResultSkeleton()

                is RatesUiState.Error -> ErrorCard(
                    kind = ratesState.kind,
                    onRetry = onRetry
                )

                is RatesUiState.Success -> ResultCard(
                    converter = converter,
                    fromCurrency = fromCurrency,
                    toCurrency = toCurrency,
                    ratesState = ratesState
                )
            }
        }

        // ---------- 汇率走势 ----------
        TrendSection(
            trend = trend,
            base = fromCurrency,
            quote = toCurrency,
            onRangeChange = onTrendRangeChange,
            onRetry = onRetryTrend
        )
    }
}

/**
 * 结果卡加载态：与结果卡同结构、同字号占位。
 * 数据到达时只替换内容，卡片高度不会变化。
 */
@Composable
private fun ResultSkeleton() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            SkeletonLine(56.dp, MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                SkeletonLine(168.dp, MaterialTheme.typography.displaySmall)
                Spacer(Modifier.width(10.dp))
                SkeletonLine(44.dp, MaterialTheme.typography.headlineMedium)
            }
            SkeletonLine(92.dp, MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
            Spacer(Modifier.height(16.dp))
            SkeletonLine(56.dp, MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            SkeletonLine(208.dp, MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            SkeletonLine(184.dp, MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ErrorCard(kind: RateErrorKind, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.msg_error),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(kind.messageRes()),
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

@Composable
private fun ResultCard(
    converter: ConverterState,
    fromCurrency: Currency,
    toCurrency: Currency,
    ratesState: RatesUiState.Success
) {
    val snapshot = ratesState.snapshot
    val rate = snapshot.rateBetween(converter.fromCode, converter.toCode)
    val amount = FormatUtils.parseAmount(converter.amountInput)
    val converted = if (rate != null) amount * rate else Double.NaN
    val convertedText = FormatUtils.formatAmount(converted, toCurrency.fractionDigits)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.label_result),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 金额位数不定（12 位整数 + 千分位 + 小数），按可用宽度自动缩放字号，避免溢出换行
                BasicText(
                    text = convertedText,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.displaySmall.copy(
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 18.sp,
                        maxFontSize = MaterialTheme.typography.displaySmall.fontSize,
                        stepSize = 1.sp
                    )
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = toCurrency.code,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            Text(
                text = "${toCurrency.nameZh} ${toCurrency.symbol}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))
            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.label_rate),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "1 ${fromCurrency.code} = ${FormatUtils.formatRate(rate ?: Double.NaN)} ${toCurrency.code}",
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.height(12.dp))

            // 数据来源与日期
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_data_date, snapshot.date),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (ratesState.stale) {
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
        }
    }
}
