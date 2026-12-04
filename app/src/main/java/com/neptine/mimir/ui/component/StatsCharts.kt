package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/** 分布条的一段：标签 / 数值 / 颜色。 */
data class DistributionPart(val label: String, val value: Int, val color: Color)

/**
 * 功能：渲染终态分布堆叠条 + 图例（完成黑 / 挂起灰 / 失败红 / 取消浅灰）
 * 参数：parts 各段；modifier 修饰符
 * 返回：无
 *
 * 每段直接标数字，色相之外靠亮度与标签区分；全零时不画条。
 */
@Composable
fun DistributionBar(parts: List<DistributionPart>, modifier: Modifier = Modifier) {
    val colors = LocalMimirColors.current
    val total = parts.sumOf { it.value }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
        if (total > 0) {
            SegmentedBar(parts = parts.filter { it.value > 0 }.map { it.value.toFloat() to it.color })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.lg)) {
            parts.forEach { part ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xs),
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(part.color))
                    Text(
                        text = "${part.label} ${part.value}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bodyMuted,
                    )
                }
            }
        }
    }
}

/** 失败分类横条的一项：标签 / 数值 / 颜色。 */
data class FailureBar(val label: String, val value: Int, val color: Color)

/**
 * 功能：渲染失败分类横条列表（条宽按最大值归一，右侧标数字）
 * 参数：items 各项；modifier 修饰符
 * 返回：无
 *
 * 需本人完成黑条、元素定位失败红条、网络/模型超时红条；数值为 0 的项不画条只留标签。
 */
@Composable
fun FailureBars(items: List<FailureBar>, modifier: Modifier = Modifier) {
    val colors = LocalMimirColors.current
    val max = items.maxOfOrNull { it.value } ?: 0
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
        items.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.width(96.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp),
                ) {
                    if (max > 0 && item.value > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(item.value.toFloat() / max)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(item.color),
                        )
                    }
                }
                Text(
                    text = item.value.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.ink,
                )
            }
        }
    }
}