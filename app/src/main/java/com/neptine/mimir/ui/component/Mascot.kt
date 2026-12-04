package com.neptine.mimir.ui.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neptine.mimir.R

/** 吉祥物表情；资源为透明 PNG，底板不动只有脸在变。 */
enum class MascotExpression(val resId: Int) {
    Idle(R.drawable.mimir_idle),
    Thinking(R.drawable.mimir_thinking),
    Working(R.drawable.mimir_working),
    Listening(R.drawable.mimir_listening),
    Happy(R.drawable.mimir_happy),
    NeedHuman(R.drawable.mimir_need_human),
    Failed(R.drawable.mimir_failed),
    Sleepy(R.drawable.mimir_sleepy),
    Surprised(R.drawable.mimir_surprised),
    ElderVerify(R.drawable.mimir_elder_verify),
    ElderAudit(R.drawable.mimir_elder_audit),
    ElderMemory(R.drawable.mimir_elder_memory),
    Master(R.drawable.mimir_master),
}

/**
 * 功能：渲染吉祥物头像，表情切换时交叉淡入
 * 参数：expression 表情；size 边长；modifier 修饰符
 * 返回：无
 *
 * 不加描边 / 阴影 / 光晕，黑底上直接放置。表情永远与文字状态同时出现，
 * 所以这里 contentDescription 置空，语义由并列的文字承担。
 * 大于等于 72dp 的空态 / 无信号场景自动换 512 大图，避免 256 放大发糊。
 */
@Composable
fun Mascot(
    expression: MascotExpression,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Crossfade(
        targetState = expression,
        animationSpec = tween(durationMillis = 180),
        label = "mascot",
    ) { expr ->
        val resId = when {
            expr == MascotExpression.Sleepy && size >= 72.dp -> R.drawable.mimir_sleepy_large
            expr == MascotExpression.Surprised && size >= 72.dp -> R.drawable.mimir_surprised_large
            else -> expr.resId
        }
        Image(
            painter = painterResource(resId),
            contentDescription = null,
            modifier = modifier.size(size),
        )
    }
}