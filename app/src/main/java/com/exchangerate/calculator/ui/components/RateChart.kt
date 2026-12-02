package com.exchangerate.calculator.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.exchangerate.calculator.data.RateSeries
import com.exchangerate.calculator.ui.FormatUtils

/**
 * 汇率走势折线图：单条曲线 + 渐变填充 + 纵轴刻度。
 *
 * 横轴按数据点索引等距排列（欧洲央行只发布工作日数据，按日期线性排布会让周末留出空档），
 * 纵轴在极值上下各留 12% 余量，避免曲线贴边。
 */
@Composable
fun RateChart(
    series: RateSeries,
    modifier: Modifier = Modifier,
    height: Dp = 196.dp,
    /** 读屏用的整体描述（Canvas 内的曲线对无障碍服务不可见，必须由调用方概括） */
    contentDescription: String? = null
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    // 末点外圈取卡片底色，形成描边（Card 默认容器色即 surfaceContainerLow）
    val chartBackground = MaterialTheme.colorScheme.surfaceContainerLow
    val textMeasurer = rememberTextMeasurer()
    val chartDescription = contentDescription

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                if (chartDescription != null) this.contentDescription = chartDescription
            }
    ) {
        val points = series.points
        if (points.size < 2) return@Canvas

        val chartLeft = 46.dp.toPx()
        val chartRight = size.width - 6.dp.toPx()
        val chartTop = 10.dp.toPx()
        val chartBottom = size.height - 6.dp.toPx()
        if (chartRight <= chartLeft || chartBottom <= chartTop) return@Canvas

        val minRate = points.minOf { it.rate }
        val maxRate = points.maxOf { it.rate }
        val rawSpan = maxRate - minRate
        val span = if (rawSpan <= 0.0) maxOf(maxRate * 0.01, 1e-6) else rawSpan
        val padding = span * 0.12
        val low = minRate - padding
        val high = maxRate + padding
        val range = high - low

        fun xAt(index: Int): Float =
            chartLeft + (chartRight - chartLeft) * index / (points.size - 1).toFloat()

        fun yAt(rate: Double): Float =
            chartBottom - ((rate - low) / range * (chartBottom - chartTop)).toFloat()

        // 横向网格 + 纵轴刻度
        val gridCount = 4
        for (i in 0 until gridCount) {
            val ratio = i / (gridCount - 1).toFloat()
            val value = high - range * ratio
            val y = chartTop + (chartBottom - chartTop) * ratio
            drawLine(
                color = gridColor,
                start = Offset(chartLeft, y),
                end = Offset(chartRight, y),
                strokeWidth = 1.dp.toPx(),
                alpha = 0.5f
            )
            val layout = textMeasurer.measure(
                text = FormatUtils.formatAxis(value, range),
                style = labelStyle
            )
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(
                    x = chartLeft - 6.dp.toPx() - layout.size.width,
                    y = y - layout.size.height / 2f
                )
            )
        }

        // 折线
        val path = Path()
        points.forEachIndexed { index, point ->
            val x = xAt(index)
            val y = yAt(point.rate)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        // 曲线下方渐变
        val fillPath = Path().apply {
            addPath(path)
            lineTo(xAt(points.lastIndex), chartBottom)
            lineTo(xAt(0), chartBottom)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.26f), lineColor.copy(alpha = 0.02f)),
                startY = chartTop,
                endY = chartBottom
            )
        )

        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // 末点：外圈取卡片底色形成描边，便于在曲线上辨认当前位置
        val lastX = xAt(points.lastIndex)
        val lastY = yAt(points.last().rate)
        drawCircle(color = chartBackground, radius = 5.dp.toPx(), center = Offset(lastX, lastY))
        drawCircle(color = lineColor, radius = 3.dp.toPx(), center = Offset(lastX, lastY))
    }
}

/** 图表下方的横轴说明：首日与末日 */
@Composable
fun ChartAxisLabels(series: RateSeries, modifier: Modifier = Modifier) {
    val first = series.first?.date ?: return
    val last = series.latest?.date ?: return
    val style = MaterialTheme.typography.labelSmall.copy(
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = first.toString(), style = style)
        Text(text = last.toString(), style = style)
    }
}
