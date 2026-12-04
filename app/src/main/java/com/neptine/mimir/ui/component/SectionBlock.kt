package com.neptine.mimir.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染一个页面分节（节标题 + 内容）
 * 参数：title 节标题；modifier 修饰符；trailing 标题右侧操作；
 *       emphasized 是否设置页式大标题（20/700），否则列表组式小灰标
 * 返回：无
 *
 * Duet 的分节不画分隔线：列表组靠小灰标 + 留白，设置页靠 bold 区块标题。
 */
@Composable
fun SectionBlock(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    emphasized: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(title = title, trailing = trailing, emphasized = emphasized)
        content()
    }
}

/**
 * 功能：渲染分节标题
 * 参数：title 节标题；modifier 修饰符；trailing 标题右侧操作；emphasized 大标题开关
 * 返回：无
 *
 * 单独暴露给 LazyColumn 使用：列表页要把标题作为 item、正文行作为 items 分开组合。
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    emphasized: Boolean = false,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                top = if (emphasized) MimirSpacing.xxl else MimirSpacing.lg,
                bottom = MimirSpacing.sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = if (emphasized) {
                MaterialTheme.typography.headlineSmall
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = if (emphasized) colors.ink else colors.bodyMuted,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            trailing()
        }
    }
}