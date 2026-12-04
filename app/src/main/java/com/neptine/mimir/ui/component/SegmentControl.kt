package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染两段分段控件（记忆页配方/偏好、接管页查看档/接管档）
 * 参数：options 两段文案；selected 选中下标；onSelect 选中回调；modifier 修饰符；
 *       emphasized 选中段是否黑底白字（否则白底黑字）
 * 返回：无
 */
@Composable
fun SegmentControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.pill))
            .background(colors.canvasSoft)
            .padding(MimirSpacing.xs),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            val container = when {
                !active -> androidx.compose.ui.graphics.Color.Transparent
                emphasized -> colors.primary
                else -> colors.canvas
            }
            val content = when {
                active && emphasized -> colors.onDark
                else -> colors.ink
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .background(container)
                    .clickable { onSelect(index) }
                    .padding(vertical = MimirSpacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = content,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}