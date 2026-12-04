package com.neptine.mimir.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：渲染可折叠的灰底卡片节（标题 + 一行摘要 + 折叠箭头，点开展开内容）
 * 参数：title 节标题；modifier 修饰符；summary 收起时显示的一行摘要；
 *       initiallyExpanded 初始是否展开；content 展开后的内容
 * 返回：无
 *
 * 展开状态放在组件内部并用 rememberSaveable 保持：切页回来不该自己合上。
 * 摘要行是关键：收起后仍能读到"成功率 86% · 首次 71%"这类结论。
 */
@Composable
fun ExpandableSection(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalMimirColors.current
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "sectionArrow",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(MimirSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.weight(1f),
                )
            } else {
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
            }
            Icon(
                imageVector = MimirIcons.ChevronDown,
                contentDescription = if (expanded) "收起 $title" else "展开 $title",
                tint = colors.ink,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(arrowRotation),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = tween(220), expandFrom = Alignment.Top) +
                fadeIn(animationSpec = tween(180)),
            exit = shrinkVertically(animationSpec = tween(200), shrinkTowards = Alignment.Top) +
                fadeOut(animationSpec = tween(120)),
        ) {
            Column(
                modifier = Modifier.padding(
                    start = MimirSpacing.lg,
                    end = MimirSpacing.lg,
                    bottom = MimirSpacing.lg,
                ),
                content = content,
            )
        }
    }
}