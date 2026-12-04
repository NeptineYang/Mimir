package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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

/** 提示条类型：信息 / 成功 / 错误 / 黑底行动条。 */
enum class BannerKind { Info, Success, Error, Action }

/**
 * 功能：渲染四型提示条
 * 参数：kind 类型；text 文案；modifier 修饰符；actionLabel 尾部动作文案；onAction 动作回调
 * 返回：无
 *
 * 错误条红 wash 底 + 信号红字 + 重试；行动条黑底白字 + 去处理；
 * 信息与成功条灰底黑字，不抢内容的注意力。
 */
@Composable
fun MimirBanner(
    kind: BannerKind,
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalMimirColors.current
    val container = when (kind) {
        BannerKind.Info, BannerKind.Success -> colors.canvasSofter
        BannerKind.Error -> colors.redWash
        BannerKind.Action -> colors.primary
    }
    val content = when (kind) {
        BannerKind.Error -> colors.error
        BannerKind.Action -> colors.onDark
        else -> colors.ink
    }
    val icon = when (kind) {
        BannerKind.Info -> MimirIcons.Info
        BannerKind.Success -> MimirIcons.CheckCircle
        BannerKind.Error -> MimirIcons.Close
        BannerKind.Action -> MimirIcons.TriangleAlert
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.banner))
            .background(container)
            .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = content,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = content,
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .clickable(onClick = onAction)
                    .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xs),
            )
        }
    }
}