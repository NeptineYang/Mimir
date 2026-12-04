package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.theme.hairlineWidth

/** 胶囊按钮种类：主黑 / 次灰 / 描边 / 危险红 / 黑卡上的白 / 纯文字。 */
enum class PillKind { Primary, Secondary, Outline, Danger, White, Ghost }

/**
 * 功能：渲染胶囊按钮（Duet 六 kind × 三档高度 48/40/32）
 * 参数：text 文案；onClick 点击回调；modifier 修饰符；kind 种类；height 高度；enabled 是否可用
 * 返回：无
 *
 * 一屏最多一个黑色主胶囊；红色只给破坏性操作；Ghost 用于红字删除一类弱操作。
 * 描边档用白填充：灰卡（canvasSofter）上透明底几乎看不出边界，白底 + 发丝线才像按钮。
 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: PillKind = PillKind.Primary,
    height: Dp = MimirSpacing.buttonLg,
    enabled: Boolean = true,
) {
    val colors = LocalMimirColors.current
    val shape = RoundedCornerShape(MimirRadius.pill)
    val container = when {
        !enabled -> colors.canvasSoft
        kind == PillKind.Primary -> colors.primary
        kind == PillKind.Secondary -> colors.canvasSoft
        kind == PillKind.Danger -> colors.error
        kind == PillKind.White -> colors.onDark
        kind == PillKind.Outline -> colors.surface
        else -> Color.Transparent
    }
    val content = when {
        !enabled -> colors.muted
        kind == PillKind.Primary || kind == PillKind.Danger -> colors.onDark
        kind == PillKind.White -> colors.black
        kind == PillKind.Ghost -> colors.ink
        else -> colors.ink
    }
    val outline = when {
        kind == PillKind.Outline && enabled -> colors.pressed
        else -> Color.Transparent
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(container)
            .border(width = hairlineWidth(), color = outline, shape = shape)
            .clickable(enabled = enabled, onClick = onClick)
            .height(height)
            .padding(horizontal = MimirSpacing.xl),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
        )
    }
}

/**
 * 功能：渲染主操作按钮（黑胶囊 48dp，兼容旧调用点）
 * 参数：text 按钮文案；onClick 点击回调；modifier 修饰符；enabled 是否可用；
 *       disabledHint 不可用时的原因说明，紧贴按钮下方显示
 * 返回：无
 *
 * 禁用态不隐藏原因：把原因写在旁边，比让按钮静默灰着更有用。
 */
@Composable
fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabledHint: String? = null,
) {
    val colors = LocalMimirColors.current
    Column(modifier = modifier) {
        PillButton(
            text = text,
            onClick = onClick,
            kind = PillKind.Primary,
            enabled = enabled,
        )
        if (!enabled && disabledHint != null) {
            Text(
                text = disabledHint,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
    }
}

/**
 * 功能：渲染次级操作按钮（兼容旧调用点：默认描边胶囊 32dp）
 * 参数：text 文案；onClick 点击回调；modifier 修饰符；enabled 是否可用；
 *       emphasis 是否黑填充；color 指定文字色（破坏性红字走这里）
 * 返回：无
 */
@Composable
fun TextActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    emphasis: Boolean = false,
    color: Color? = null,
) {
    val colors = LocalMimirColors.current
    val shape = RoundedCornerShape(MimirRadius.pill)
    val kind = when {
        emphasis && color == null -> PillKind.Primary
        color != null -> PillKind.Ghost
        else -> PillKind.Outline
    }
    val content = when {
        !enabled -> colors.muted
        color != null -> color
        kind == PillKind.Primary -> colors.onDark
        else -> colors.ink
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (kind == PillKind.Primary && enabled) colors.primary else Color.Transparent)
            .border(
                width = hairlineWidth(),
                color = if (kind == PillKind.Outline && enabled) colors.pressed else Color.Transparent,
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .height(MimirSpacing.buttonSm)
            .padding(horizontal = MimirSpacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
        )
    }
}