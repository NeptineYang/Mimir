package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing
import kotlin.math.roundToInt

/**
 * 功能：渲染虚线分段进度条（执行中任务 / 首装引导 / 存储占用）
 * 参数：progress 0..1 进度；modifier 修饰符；segments 段数；height 条高；
 *       fill 已完成段色（默认黑）；track 未完成段色（默认浅灰）
 * 返回：无
 *
 * 已完成段与未完成段只改颜色不改布局；黑卡上传 fill=白 / track=深灰。
 */
@Composable
fun SegmentedProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    segments: Int = 14,
    height: Dp = 3.dp,
    fill: Color? = null,
    track: Color? = null,
) {
    val colors = LocalMimirColors.current
    val filled = (progress.coerceIn(0f, 1f) * segments).roundToInt()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xs),
    ) {
        repeat(segments) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .clip(RoundedCornerShape(height / 2))
                    .background(
                        if (index < filled) fill ?: colors.ink else track ?: colors.pressed,
                    ),
            )
        }
    }
}

/**
 * 功能：渲染按权重分段的实心条（回放耗时构成 / 终态分布）
 * 参数：parts 各段（权重, 颜色）；modifier 修饰符；height 条高
 * 返回：无
 *
 * 权重归一化后按占比分配宽度；段间不留缝，读作一条完整的分布。
 */
@Composable
fun SegmentedBar(
    parts: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
) {
    val total = parts.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.0001f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2)),
    ) {
        parts.forEach { (weight, color) ->
            if (weight <= 0f) return@forEach
            Box(
                modifier = Modifier
                    .weight(weight / total)
                    .height(height)
                    .background(color),
            )
        }
    }
}