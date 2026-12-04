package com.neptine.mimir.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Toast 宿主状态；message 非空即显示。 */
class ToastHostState {
    var message: String? by mutableStateOf(null)

    /** 功能：显示一条 Toast；参数：text 文案；返回：无。 */
    fun show(text: String) {
        message = text
    }
}

/** 功能：记住 Toast 宿主状态；参数：无；返回：宿主状态。 */
@Composable
fun rememberToastHostState(): ToastHostState = remember { ToastHostState() }

/** 全局 Toast 入口；组件通过 LocalShowToast.current("…") 触发。 */
val LocalShowToast = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * 功能：渲染黑色胶囊 Toast（根层底部居中，2 秒自动消失）
 * 参数：state 宿主状态；modifier 修饰符
 * 返回：无
 *
 * 挂在 MimirApp 根 Box 内，不新开窗口，避免与抽屉 / Sheet 的窗口层级打架。
 */
@Composable
fun ToastHost(state: ToastHostState, modifier: Modifier = Modifier) {
    val colors = LocalMimirColors.current
    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(2000)
            state.message = null
        }
    }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = state.message != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .padding(bottom = MimirSpacing.xxxl)
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .background(colors.primary)
                    .padding(horizontal = MimirSpacing.xl, vertical = MimirSpacing.md),
            ) {
                Text(
                    text = state.message ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onDark,
                )
            }
        }
    }
}