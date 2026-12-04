package com.neptine.mimir.ui.component

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.LocalOpenDrawer
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirSpacing

/**
 * 功能：渲染模块页眉（圆形汉堡 + 左对齐标题 + 同行操作区）
 * 参数：title 主标题；modifier 修饰符；trailing 右侧操作区
 * 返回：无
 *
 * 标题左对齐 30/700：页面名字就是页眉的全部，副标题属于内容区。
 * 汉堡打开左抽屉；接管页不用本页眉（沉浸式自带返回）。
 */
@Composable
fun MimirPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalMimirColors.current
    val openDrawer = LocalOpenDrawer.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm, bottom = MimirSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        HeaderActionButton(
            icon = MimirIcons.Menu,
            contentDescription = "打开导航".t(),
            onClick = openDrawer,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}

/**
 * 功能：渲染二级页页眉（圆形返回 + 左对齐标题 + 同行操作区）
 * 参数：title 主标题；onBack 返回回调；modifier 修饰符；trailing 右侧操作区
 * 返回：无
 *
 * 二级页没有抽屉入口：返回是唯一导航动作，圆形灰底与一级页汉堡同形。
 */
@Composable
fun SubPageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm, bottom = MimirSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        HeaderActionButton(
            icon = MimirIcons.ArrowLeft,
            contentDescription = "返回".t(),
            onClick = onBack,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}

/**
 * 功能：渲染页眉的圆形动作按钮（汉堡或返回）
 * 参数：icon 图标；contentDescription 无障碍文案；onClick 点击回调
 * 返回：无
 *
 * 视觉仍是 40dp 圆，但外层给 48dp 触控区（Material 最小触控边长）；
 * 按下时缩到 0.92，让“返回/打开导航”有直接的触觉反馈。系统关闭动画时不做缩放。
 */
@Composable
internal fun HeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val motionEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val scale by animateFloatAsState(
        targetValue = if (motionEnabled && pressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 700f),
        label = "headerActionScale",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.canvasSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = colors.ink,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}