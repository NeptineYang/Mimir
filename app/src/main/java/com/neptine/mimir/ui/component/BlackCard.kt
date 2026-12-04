package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染黑卡容器（need-human 处置卡 / 凭据锁卡 / 定时黑 banner / 首装引导）
 * 参数：modifier 修饰符；content 内容（文字用 onDark / muted 灰阶）
 * 返回：无
 *
 * 纯黑底 + 16dp 圆角；一屏最多一张 need-human 黑卡由页面布局保证。
 * 黑卡上的次级按钮用 elevated 灰，主操作用白胶囊。
 */
@Composable
fun BlackCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalMimirColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.black)
            .padding(MimirSpacing.lg),
        content = content,
    )
}