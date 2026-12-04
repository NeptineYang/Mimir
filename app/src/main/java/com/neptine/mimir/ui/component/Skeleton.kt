package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染加载态（吉祥物 thinking + 一句说明 + 骨架条）
 * 参数：label 加载说明；modifier 修饰符
 * 返回：无
 *
 * 只在首帧数据未到达时出现；骨架条不做 shimmer 动画，避免无意义的循环动效。
 */
@Composable
fun LoadingBlock(label: String, modifier: Modifier = Modifier) {
    val colors = LocalMimirColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = MimirSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            Mascot(expression = MascotExpression.Thinking, size = 48.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.bodyMuted,
            )
        }
        listOf(1f, 0.86f, 0.62f).forEach { fraction ->
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(12.dp)
                    .clip(RoundedCornerShape(MimirRadius.sm))
                    .background(colors.canvasSoft),
            )
        }
    }
}