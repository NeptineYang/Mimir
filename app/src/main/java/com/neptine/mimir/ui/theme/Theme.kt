package com.neptine.mimir.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * 功能：提供应用统一配色、排版与圆角
 * 参数：content 承载页面内容的可组合函数
 * 返回：无
 *
 * v1 只有浅色主题：Duet 的深色是"黑卡"与接管页沉浸底，不是整套 dark theme，
 * 接管页用 TakeoverDarkColors 局部覆盖，其余页面保持纯白画布。
 */
@Composable
fun MimirTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMimirColors provides LightMimirColors) {
        MaterialTheme(
            colorScheme = MimirLightColorScheme,
            typography = MimirTypography,
            shapes = MimirShapes,
            content = content,
        )
    }
}
