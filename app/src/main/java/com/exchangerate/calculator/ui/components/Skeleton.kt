package com.exchangerate.calculator.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val PlaceholderShape = RoundedCornerShape(4.dp)

/**
 * 骨架行：用同字号的透明文字撑出真实行高。
 * 这样系统字体放大时占位块会跟着变高，加载态与终态不会错位。
 */
@Composable
fun SkeletonLine(
    width: Dp,
    style: TextStyle,
    modifier: Modifier = Modifier
) {
    Text(
        text = "0000",
        style = style,
        color = Color.Transparent,
        maxLines = 1,
        modifier = modifier
            .width(width)
            .clip(PlaceholderShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            // 占位块对读屏无意义，别让它念出 "0000"
            .clearAndSetSemantics { }
    )
}

/** 固定高度的骨架块（图表这类尺寸本来就固定的区域） */
@Composable
fun SkeletonBox(
    height: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clearAndSetSemantics { }
    )
}
