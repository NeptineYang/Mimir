package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.AppEntry
import com.neptine.mimir.ui.appLabelOf
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.launchableApps
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：应用选择字段（灰底值盒 +  chevron，点开底部 Sheet 选择）
 * 参数：packageName 当前绑定的应用 ID；onPick 选择回调；title 字段标题；
 *       allowEmpty 是否允许清空；emptyLabel 未绑定时的展示文本；modifier 布局修饰
 * 返回：无
 *
 * 界面只显示软件名，包名只在选择器里作 mono 副标题；应用已卸载时回落显示包名。
 */
@Composable
fun AppField(
    packageName: String,
    onPick: (String) -> Unit,
    title: String = "应用",
    allowEmpty: Boolean = false,
    emptyLabel: String = "未选择应用",
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalMimirColors.current
    var picking by remember { mutableStateOf(false) }
    val fallback = emptyLabel.t()
    // 按包名缓存：编辑其它字段时每次重组都查 PackageManager 会把输入变成主线程 IO。
    val label = remember(packageName, fallback) {
        if (packageName.isBlank()) fallback else appLabelOf(context, packageName)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SheetLabel(text = title.t())
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MimirRadius.input))
                .background(colors.canvasSoft)
                .clickable { picking = true }
                .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            if (allowEmpty && packageName.isNotBlank()) {
                Text(
                    text = "清除".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable { onPick("") }
                        .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xxs),
                )
            }
            Icon(
                imageVector = MimirIcons.ChevronDown,
                contentDescription = null,
                tint = colors.bodyMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }

    if (picking) {
        AppPickerSheet(
            selected = packageName,
            onPick = {
                onPick(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

/**
 * 功能：应用选择底部 Sheet（搜索 + 首字 avatar + 包名 mono + 选中勾）
 * 参数：selected 当前选中的应用 ID；onPick 选中回调（回传包名）；onDismiss 取消回调
 * 返回：无
 *
 * 搜索同时匹配显示名，用户不需要知道包名；列表限高内滚动，Sheet 自身不超长。
 */
@Composable
fun AppPickerSheet(
    selected: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalMimirColors.current
    var query by remember { mutableStateOf("") }
    val apps by produceState<List<AppEntry>?>(initialValue = null) {
        value = launchableApps(context)
    }
    val filtered = remember(apps, query) {
        val list = apps.orEmpty()
        if (query.isBlank()) {
            list
        } else {
            list.filter { it.label.contains(query, ignoreCase = true) }
        }
    }

    MimirSheet(onDismiss = onDismiss) {
        Text(
            text = "选择应用".t(),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
            modifier = Modifier.padding(bottom = MimirSpacing.md),
        )
        SheetField(
            label = "搜索".t(),
            value = query,
            onValueChange = { query = it },
            placeholder = "搜索已安装应用".t(),
            singleLine = true,
        )
        when {
            apps == null -> LoadingBlock(label = "读取应用列表…".t())
            filtered.isEmpty() -> Text(
                text = "没有匹配的应用".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.md),
            )
            else -> LazyColumn(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .padding(top = MimirSpacing.sm),
            ) {
                items(filtered, key = { it.packageName }) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(entry.packageName) }
                            .padding(vertical = MimirSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(colors.canvasSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = entry.label.take(1),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.ink,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.ink,
                            )
                            Text(
                                text = entry.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.muted,
                            )
                        }
                        if (entry.packageName == selected) {
                            Icon(
                                imageVector = MimirIcons.CheckCircle,
                                contentDescription = "当前".t(),
                                tint = colors.ink,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}