package com.neptine.mimir.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.ui.component.Mascot
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.theme.MimirType
import com.neptine.mimir.ui.viewmodel.DrawerViewModel
import androidx.compose.runtime.getValue

/** 侧边栏宽度；容纳四个汉字标签 + 计数徽章 + 品牌区。 */
private val DrawerWidth = 280.dp

/**
 * 功能：渲染侧边栏（吉祥物品牌区 + 七个一级页 + 版本脚注）
 * 参数：currentTab 当前页，用于高亮；onSelect 选择一级页的回调
 * 返回：无
 *
 * 导航项是纯文字横排行：选中 = 黑胶囊白字 + 计数，审计另挂红 badge。
 * 图标不进抽屉——Duet 的导航靠文字与选中态，图标留给页内控件。
 */
@Composable
fun MimirDrawerContent(
    currentTab: MimirTab?,
    onSelect: (MimirTab) -> Unit,
) {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val viewModel: DrawerViewModel = hiltViewModel()
    val badges by viewModel.badges.collectAsStateWithLifecycle()
    val version = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "v${info.versionName} · build ${info.longVersionCode}"
        }.getOrNull().orEmpty()
    }

    ModalDrawerSheet(
        modifier = Modifier.width(DrawerWidth),
        drawerShape = RoundedCornerShape(0.dp),
        drawerContainerColor = colors.canvas,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = MimirSpacing.lg),
        ) {
            Spacer(modifier = Modifier.height(MimirSpacing.xxl))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
            ) {
                Mascot(expression = MascotExpression.Master, size = 48.dp)
                Column {
                    Text(
                        text = "Mimir",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = if (badges?.online == true) "在线 · 副屏待机".t() else "引擎离线".t(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bodyMuted,
                    )
                }
            }
            Spacer(modifier = Modifier.height(MimirSpacing.xxl))

            MimirTab.entries.forEach { tab ->
                SidebarNavItem(
                    tab = tab,
                    selected = tab == currentTab,
                    count = when (tab) {
                        MimirTab.TASK -> badges?.activeCount ?: 0
                        else -> 0
                    },
                    alertCount = if (tab == MimirTab.AUDIT) badges?.auditAttention ?: 0 else 0,
                    onClick = { onSelect(tab) },
                )
                Spacer(modifier = Modifier.height(MimirSpacing.xxs))
            }

            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = version,
                style = MimirType.Brand,
                color = colors.muted,
            )
            Spacer(modifier = Modifier.height(MimirSpacing.xl))
        }
    }
}

/**
 * 功能：渲染一个侧边栏导航项（纯文字 + 选中黑胶囊 + 计数 / 红 badge）
 * 参数：tab 目标页；selected 是否选中；count 右侧普通计数；alertCount 红 badge 计数；onClick 点击回调
 * 返回：无
 */
@Composable
private fun SidebarNavItem(
    tab: MimirTab,
    selected: Boolean,
    count: Int,
    alertCount: Int,
    onClick: () -> Unit,
) {
    val colors = LocalMimirColors.current
    // 选中胶囊不是瞬间跳变：150ms 颜色过渡让“当前页”跟着手走。
    val background by animateColorAsState(
        targetValue = if (selected) colors.primary else Color.Transparent,
        animationSpec = tween(150),
        label = "drawerItemBackground",
    )
    val foreground by animateColorAsState(
        targetValue = if (selected) colors.onDark else colors.ink,
        animationSpec = tween(150),
        label = "drawerItemForeground",
    )
    // semantics 的 lambda 不是可组合作用域，文案必须先在组合里取好
    val description = tab.description.t()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.pill))
            .background(background)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = description }
            .height(44.dp)
            .padding(horizontal = MimirSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = tab.label.t(),
            style = MaterialTheme.typography.titleMedium,
            color = foreground,
            modifier = Modifier.weight(1f),
        )
        if (alertCount > 0) {
            // 未读可能上百：固定 18dp 圆形装不下三位数，改成带最小宽度的胶囊并封顶 99+
            Box(
                modifier = Modifier
                    .height(18.dp)
                    .widthIn(min = 18.dp)
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .background(colors.error)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (alertCount > 99) "99+" else alertCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onDark,
                    maxLines = 1,
                )
            }
        } else if (count > 0) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.onDark else colors.bodyMuted,
            )
        }
    }
}