package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.window.Dialog
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染居中白色确认卡（打断 / 删除等破坏性二次确认）
 * 参数：title 标题；body 说明；onDismiss 关闭回调；content 按钮区
 * 返回：无
 *
 * 不用 M3 AlertDialog：设计稿的确认层是圆角白卡 + 整宽胶囊按钮，
 * 标题左对齐、说明灰字，按钮纵向堆叠，误触成本最低。
 */
@Composable
fun ConfirmCard(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalMimirColors.current
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(MimirRadius.md))
                .background(colors.surface)
                .padding(MimirSpacing.xl),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.sm, bottom = MimirSpacing.lg),
            )
            content()
        }
    }
}