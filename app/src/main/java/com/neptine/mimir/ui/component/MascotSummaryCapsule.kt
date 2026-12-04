package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染页顶摘要胶囊（吉祥物 + 标题 + 副题 + 尾部槽）
 * 参数：expression 吉祥物表情；title 标题；subtitle 副题；modifier 修饰符；
 *       mascotSize 吉祥物边长；trailing 尾部内容（在线点 / 勾 / 计数）
 * 返回：无
 *
 * 任务 / 审计 / 记忆三页共用：把"引擎状态 / 高危摘要 / 知识库规模"放在第一屏，
 * 吉祥物是唯一的彩色来源，文字承担全部语义。
 */
@Composable
fun MascotSummaryCapsule(
    expression: MascotExpression,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    mascotSize: Dp = 48.dp,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
            .padding(MimirSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        Mascot(expression = expression, size = mascotSize)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        }
        if (trailing != null) trailing()
    }
}