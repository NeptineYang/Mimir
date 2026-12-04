package com.neptine.mimir.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染空态（可选吉祥物 + 一句结论 + 一句原因 + 可选操作）
 * 参数：title 结论；hint 原因说明；modifier 修饰符；action 可选操作；
 *       mascot 吉祥物表情（空态 sleepy / 无信号 surprised）；mascotSize 边长
 * 返回：无
 *
 * 空态必须写清"为什么是空的"。带吉祥物时居中排布，吉祥物在文字上方；
 * 表情与文字状态同现，不做纯装饰插画。
 */
@Composable
fun EmptyState(
    title: String,
    hint: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    mascot: MascotExpression? = null,
    mascotSize: Dp = 96.dp,
) {
    val colors = LocalMimirColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = MimirSpacing.xxxl),
        verticalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        horizontalAlignment = if (mascot != null) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        if (mascot != null) {
            Mascot(expression = mascot, size = mascotSize)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
            textAlign = if (mascot != null) TextAlign.Center else TextAlign.Start,
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.bodyMuted,
            textAlign = if (mascot != null) TextAlign.Center else TextAlign.Start,
        )
        if (action != null) {
            Column(modifier = Modifier.padding(top = MimirSpacing.sm)) { action() }
        }
    }
}