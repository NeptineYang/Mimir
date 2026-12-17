package com.neptine.mimir.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.ui.component.BannerKind
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.MascotSummaryCapsule
import com.neptine.mimir.ui.component.MimirBanner
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.MimirSheet
import com.neptine.mimir.ui.component.MimirSwitch
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.SheetField
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.MemoryUiState
import com.neptine.mimir.ui.viewmodel.MemoryViewModel
import com.neptine.mimir.ui.viewmodel.SkillDraft
import com.neptine.mimir.ui.viewmodel.SkillGroup
import com.neptine.mimir.ui.viewmodel.SkillRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 功能：记忆页——按「App × 功能域」展示与编辑提示合集（设计文档 §2.5.9）
 * 参数：无
 * 返回：无
 *
 * 一行就是一份经验：正文是自然语言，可直接改；启停开关控制是否注入；
 * 误用次数由执行期回写，达到阈值会被自动停用，这里可手动恢复。
 */
@Composable
fun MemoryScreen() {
    val viewModel: MemoryViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = MimirSpacing.page),
    ) {
        MimirPageHeader(
            title = "记忆".t(),
            trailing = {
                Text(
                    text = "新增".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable(onClick = viewModel::startCreate)
                        .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xs),
                )
            },
        )

        MascotSummaryCapsule(
            expression = MascotExpression.ElderMemory,
            title = "%1\$d 条生效 · %2\$d 条已停用".t(state.activeCount, state.disabledCount),
            subtitle = "记忆是提示，不是指令；可随时改或停用".t(),
            mascotSize = 40.dp,
        )

        Notice(state, onDismiss = viewModel::dismissMessage)

        if (state.groups.isEmpty()) {
            EmptyState(
                title = if (state.loading) "正在读取…".t() else "还没有经验".t(),
                hint = "完成任务后会自动提炼「入口在哪、步骤怎么走」；用了几次都点错会自动停用。".t(),
                mascot = MascotExpression.ElderMemory,
                mascotSize = 72.dp,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = MimirSpacing.md),
                verticalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                state.groups.forEach { group ->
                    item(key = "group-${group.packageName}") {
                        GroupHeader(group)
                    }
                    items(group.rows, key = { it.id }) { row ->
                        SkillCard(
                            row = row,
                            onEdit = { viewModel.startEdit(row) },
                            onToggle = { viewModel.toggle(row) },
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(MimirSpacing.lg)) }
            }
        }

        PillButton(
            text = "新增经验".t(),
            onClick = viewModel::startCreate,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MimirSpacing.md, bottom = MimirSpacing.lg),
        )
    }

    state.draft?.let { draft ->
        SkillEditorSheet(
            draft = draft,
            onChange = viewModel::updateDraft,
            onSave = viewModel::saveDraft,
            onCancel = viewModel::cancelDraft,
            onDelete = draft.id?.let {
                { viewModel.delete(state.groups.flatMap { g -> g.rows }.first { r -> r.id == draft.id }); viewModel.cancelDraft() }
            },
        )
    }
}

/**
 * 功能：渲染消息提示条
 * 参数：state 页面状态；onDismiss 关闭回调
 * 返回：无
 */
@Composable
private fun Notice(state: MemoryUiState, onDismiss: () -> Unit) {
    val text = state.message ?: return
    MimirBanner(
        kind = BannerKind.Success,
        text = text,
        actionLabel = "关闭".t(),
        onAction = onDismiss,
        modifier = Modifier.padding(top = MimirSpacing.md),
    )
}

/**
 * 功能：渲染一个应用分组标题
 * 参数：group 分组
 * 返回：无
 *
 * 全局偏好不显示包名：它不是某个 App 的经验，写出来只会让人误以为可以改。
 */
@Composable
private fun GroupHeader(group: SkillGroup) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm, bottom = MimirSpacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = group.appLabel,
            style = MaterialTheme.typography.titleSmall,
            color = colors.ink,
        )
        if (group.packageName != "*") {
            Text(
                text = "  ${group.packageName}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
    }
}

/**
 * 功能：渲染一条记忆卡
 * 参数：row 记忆行；onEdit 编辑；onToggle 启停
 * 返回：无
 *
 * 正文最多显示三行：记忆是提示不是长文，展开细节走编辑 Sheet。
 */
@Composable
private fun SkillCard(row: SkillRow, onEdit: () -> Unit, onToggle: () -> Unit) {
    val colors = LocalMimirColors.current
    val disabled = row.status != "ACTIVE"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
            .clickable(onClick = onEdit)
            .padding(MimirSpacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            MimirSwitch(
                checked = !disabled,
                onCheckedChange = { onToggle() },
            )
        }
        Text(
            text = "%1\$s · 置信 %2\$s · %3\$s".t(
                row.capability,
                String.format(Locale.US, "%.2f", row.confidence),
                verifyDate(row.lastVerifiedAt),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        Text(
            text = row.body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.bodyMuted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = MimirSpacing.xs),
        )
        if (row.misfiredCount > 0) {
            // 达到阈值时把"已自动停用"写在最前：这是状态，不只是次数
            val autoDisabled = disabled && row.misfiredCount >= AUTO_DISABLE_THRESHOLD
            Text(
                text = if (autoDisabled) {
                    "已自动停用：连续点错 %1\$d 次".t(row.misfiredCount)
                } else {
                    "因用了它点错 %1\$d 次".t(row.misfiredCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                fontWeight = if (autoDisabled) FontWeight.SemiBold else null,
                modifier = Modifier.padding(top = MimirSpacing.xxs),
            )
        }
        if (disabled && row.misfiredCount < AUTO_DISABLE_THRESHOLD) {
            Text(
                text = "已停用：不会注入，可手动开启".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.padding(top = MimirSpacing.xxs),
            )
        }
    }
}

/**
 * 功能：渲染记忆编辑 Sheet
 * 参数：draft 草稿；onChange 更新；onSave 保存；onCancel 关闭；onDelete 删除（新建时为 null）
 * 返回：无
 */
@Composable
private fun SkillEditorSheet(
    draft: SkillDraft,
    onChange: (SkillDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = LocalMimirColors.current
    val creating = draft.id == null
    MimirSheet(onDismiss = onCancel) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (creating) "新增经验".t() else "编辑经验".t(),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            // 顶部也放一个保存入口：键盘弹出时 ModalBottomSheet 不会避让输入法，
            // 底部按钮会被遮住且滚不出来（2026-12-08 实测），顶部入口保证随时能存。
            Text(
                text = "保存".t(),
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .clickable(onClick = onSave)
                    .padding(MimirSpacing.xs),
            )
            if (onDelete != null) {
                Text(
                    text = "删除".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable(onClick = onDelete)
                        .padding(MimirSpacing.xs),
                )
            }
        }
        Column(
            modifier = Modifier.padding(top = MimirSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            if (creating) {
                SheetField(
                    label = "包名".t(),
                    value = draft.packageName,
                    onValueChange = { onChange(draft.copy(packageName = it)) },
                    placeholder = "com.sankuai.meituan（全局偏好填 *）",
                    singleLine = true,
                )
                SheetField(
                    label = "功能域".t(),
                    value = draft.capability,
                    onValueChange = { onChange(draft.copy(capability = it)) },
                    placeholder = "外卖 / 团购 / 搜索",
                    singleLine = true,
                )
            }
            SheetField(
                label = "标题".t(),
                value = draft.title,
                onValueChange = { onChange(draft.copy(title = it)) },
                placeholder = "美团 · 点外卖".t(),
                singleLine = true,
            )
            SheetField(
                label = "正文".t(),
                value = draft.body,
                onValueChange = { onChange(draft.copy(body = it)) },
                placeholder = "入口：…\n关键步骤：…\n注意：…".t(),
            )
            SheetField(
                label = "触发词".t(),
                value = draft.triggers,
                onValueChange = { onChange(draft.copy(triggers = it)) },
                placeholder = "点外卖,订餐".t(),
                singleLine = true,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "启用".t(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                MimirSwitch(
                    checked = draft.enabled,
                    onCheckedChange = { onChange(draft.copy(enabled = it)) },
                )
            }
            PillButton(
                text = "保存".t(),
                onClick = onSave,
                kind = PillKind.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 功能：把验证时间格式化为「今天 HH:mm / MM-dd」
 * 参数：timestamp 毫秒时间戳；0 表示从未验证
 * 返回：展示用日期字符串
 */
private fun verifyDate(timestamp: Long): String {
    if (timestamp <= 0L) return "尚未验证"
    val pattern = if (isToday(timestamp)) "今天 HH:mm" else "MM-dd"
    return runCatching {
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
    }.getOrDefault("尚未验证")
}

/**
 * 功能：判断时间戳是否是今天
 * 参数：timestamp 毫秒时间戳
 * 返回：同年同月同日时为 true
 */
private fun isToday(timestamp: Long): Boolean {
    val now = Date()
    val target = Date(timestamp)
    val fmt = SimpleDateFormat("yyyyMMdd", Locale.US)
    return fmt.format(now) == fmt.format(target)
}

/** 误用达到该次数即自动停用（与 MemorySkillRetriever 的阈值一致）。 */
private const val AUTO_DISABLE_THRESHOLD = 2
