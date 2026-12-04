package com.neptine.mimir.ui.screen

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.core.contract.ActionKind
import com.neptine.mimir.core.contract.Anchor
import com.neptine.mimir.core.contract.AnchorLevel
import com.neptine.mimir.core.contract.ProcedureAction
import com.neptine.mimir.core.contract.ProcedurePage
import com.neptine.mimir.ui.component.AppField
import com.neptine.mimir.ui.component.BannerKind
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.MimirBanner
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.MimirSheet
import com.neptine.mimir.ui.component.MimirSwitch
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.MascotSummaryCapsule
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.PreferenceEditorSheet
import com.neptine.mimir.ui.component.SegmentControl
import com.neptine.mimir.ui.component.SheetField
import com.neptine.mimir.ui.component.SheetLabel
import com.neptine.mimir.ui.component.TextActionButton
import com.neptine.mimir.ui.component.ValueBox
import com.neptine.mimir.ui.component.label
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.MemoryUiState
import com.neptine.mimir.ui.viewmodel.MemoryViewModel
import com.neptine.mimir.ui.viewmodel.PreferenceRow
import com.neptine.mimir.ui.viewmodel.ProcedureDraft
import com.neptine.mimir.ui.viewmodel.ProcedureRow
import java.util.Locale
import java.util.UUID
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：记忆页——配方/偏好分页签的白盒维护 + JSON 导入导出
 * 参数：无
 * 返回：无
 *
 * 摘要胶囊回答"库里有多少东西"；分页签一次只看一类，列表卡片承载
 * 启停开关、来源、置信度与重验/编辑入口。编辑器统一底部 Sheet。
 */
@Composable
fun MemoryScreen() {
    val viewModel: MemoryViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current
    var tab by rememberSaveable { mutableIntStateOf(0) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::exportTo) }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::importFrom) }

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
                    text = "导入".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable { importLauncher.launch(arrayOf("application/json")) }
                        .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xs),
                )
                Text(text = "·", style = MaterialTheme.typography.labelLarge, color = colors.muted)
                Text(
                    text = "导出".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable { exportLauncher.launch("mimir-memory.json") }
                        .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xs),
                )
            },
        )

        MascotSummaryCapsule(
            expression = MascotExpression.ElderMemory,
            title = "%1\$d 条配方 · %2\$d 条偏好".t(state.procedures.size, state.preferences.size),
            subtitle = "全部白盒：可查看、编辑、停用".t(),
            mascotSize = 40.dp,
        )

        Notice(state, onDismiss = viewModel::dismissNotice)

        SegmentControl(
            options = listOf(
                "配方 %1\$d".t(state.procedures.size),
                "偏好 %1\$d".t(state.preferences.size),
            ),
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier.padding(top = MimirSpacing.md),
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = MimirSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            if (tab == 0) {
                if (state.procedures.isEmpty()) {
                    EmptyState(
                        title = "还没有配方".t(),
                        hint = "配方记录「入口在哪、步骤怎么走」，使用时先核对锚点；没有它 agent 只能靠探索。".t(),
                        mascot = MascotExpression.ElderMemory,
                        mascotSize = 72.dp,
                    )
                } else {
                    state.procedures.forEach { row ->
                        ProcedureCard(
                            row = row,
                            verifying = row.id == state.verifyingId,
                            onEdit = { viewModel.startEdit(row.id) },
                            onToggle = { viewModel.toggleStatus(row.id) },
                            onReverify = { viewModel.reverify(row.id) },
                        )
                    }
                }
            } else {
                if (state.preferences.isEmpty()) {
                    EmptyState(
                        title = "还没有偏好".t(),
                        hint = "偏好写的是「用户更喜欢怎么做」：常用平台、常点店、点餐方式、发消息的语气。".t(),
                        mascot = MascotExpression.ElderMemory,
                        mascotSize = 72.dp,
                    )
                } else {
                    state.preferences.forEach { row ->
                        PreferenceCard(
                            row = row,
                            onEdit = { viewModel.startEditPreference(row.id) },
                            onToggle = { viewModel.togglePreference(row.id) },
                        )
                    }
                }
            }
            Text(
                text = "导出内容只含配方与锚点，不含凭据——凭据库不属于记忆体系。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(modifier = Modifier.height(MimirSpacing.lg))
        }

        PillButton(
            text = if (tab == 0) "新增配方".t() else "新增偏好".t(),
            onClick = if (tab == 0) viewModel::startCreate else viewModel::startCreatePreference,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MimirSpacing.md, bottom = MimirSpacing.lg),
        )
    }

    state.draft?.let { draft ->
        ProcedureEditorSheet(
            draft = draft,
            error = state.error,
            onChange = viewModel::updateDraft,
            onSave = viewModel::saveDraft,
            onCancel = viewModel::cancelDraft,
            onToggle = draft.id?.let { id -> { viewModel.toggleStatus(id); viewModel.cancelDraft() } },
            onDelete = draft.id?.let { id -> { viewModel.deleteProcedure(id); viewModel.cancelDraft() } },
        )
    }

    state.preferenceDraft?.let { draft ->
        PreferenceEditorSheet(
            draft = draft,
            error = state.error,
            onChange = viewModel::updatePreferenceDraft,
            onSave = viewModel::savePreferenceDraft,
            onCancel = viewModel::cancelPreferenceDraft,
            onDelete = draft.id?.let { id ->
                { viewModel.deletePreference(id); viewModel.cancelPreferenceDraft() }
            },
        )
    }
}

/**
 * 功能：渲染消息 / 错误提示条
 * 参数：state 页面状态；onDismiss 关闭回调
 * 返回：无
 */
@Composable
private fun Notice(state: MemoryUiState, onDismiss: () -> Unit) {
    val text = state.error ?: state.message ?: return
    MimirBanner(
        kind = if (state.error != null) BannerKind.Error else BannerKind.Success,
        text = text,
        actionLabel = "关闭".t(),
        onAction = onDismiss,
        modifier = Modifier.padding(top = MimirSpacing.md),
    )
}

/**
 * 功能：渲染一条配方卡（标题 + 启停开关 + 来源/置信 + 重验/编辑）
 * 参数：row 配方行；verifying 是否正在重验；onEdit 编辑；onToggle 启停；onReverify 立即重验
 * 返回：无
 *
 * 重验期间禁用重验按钮：一次重验要建一块副屏，连点只会排队。
 * STALE 配方不给启用开关：只能靠重验通过恢复，不能点一下洗白。
 */
@Composable
private fun ProcedureCard(
    row: ProcedureRow,
    verifying: Boolean,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
    onReverify: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val attempts = row.successCount + row.failCount
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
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
                checked = row.status == "ACTIVE",
                onCheckedChange = { onToggle() },
                enabled = row.status != "STALE",
            )
        }
        Text(
            text = "%1\$s · %2\$s · %3\$s · 置信 %4\$s".t(
                row.appLabel,
                row.taskType,
                row.source,
                String.format(Locale.US, "%.2f", row.confidence),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        Text(
            text = "%1\$d 页 · %2\$d 动作 · 置信 %3\$s · %4\$s".t(
                row.pageCount,
                row.actionCount,
                String.format(Locale.US, "%.2f", row.confidence),
                if (attempts == 0) "尚未验证".t() else "成功 %1\$d 次".t(row.successCount),
            ),
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        if (row.status == "STALE") {
            Text(
                text = "已停用：上次重验失败（页面签名不匹配）".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                modifier = Modifier.padding(top = MimirSpacing.xxs),
            )
        }
        Row(
            modifier = Modifier.padding(top = MimirSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            // 卡片是浅灰底：次按钮改描边档（白底 + 发丝线），否则灰底灰胶囊看不出是按钮
            PillButton(
                text = if (verifying) "核对中…".t() else "重验".t(),
                onClick = onReverify,
                kind = PillKind.Outline,
                height = MimirSpacing.buttonSm,
                enabled = !verifying,
            )
            PillButton(
                text = "编辑".t(),
                onClick = onEdit,
                kind = PillKind.Outline,
                height = MimirSpacing.buttonSm,
            )
        }
    }
}

/**
 * 功能：渲染一条偏好卡（标题 + 启停开关 + 类别/作用域 + 值盒 + 编辑）
 * 参数：row 偏好行；onEdit 打开编辑；onToggle 切换启停
 * 返回：无
 */
@Composable
private fun PreferenceCard(
    row: PreferenceRow,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
            .padding(MimirSpacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            MimirSwitch(checked = row.status == "ACTIVE", onCheckedChange = { onToggle() })
        }
        Row(
            modifier = Modifier.padding(top = MimirSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "%1\$s · %2\$s · %3\$s · 置信 %4\$s".t(
                    row.category.label(),
                    row.scopeLabel,
                    row.source,
                    String.format(Locale.US, "%.2f", row.confidence),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.weight(1f),
            )
            // 纯文字看不出可点：与配方卡同款描边小按钮
            PillButton(
                text = "编辑".t(),
                onClick = onEdit,
                kind = PillKind.Outline,
                height = MimirSpacing.buttonSm,
            )
        }
        ValueBox(text = row.content, modifier = Modifier.padding(top = MimirSpacing.sm))
    }
}

/**
 * 功能：配方编辑底部 Sheet（标题/应用/任务类型/锚点/配方树/后置条件/签名）
 * 参数：draft 草稿；error 错误提示；onChange 字段变更；onSave 保存；onCancel 取消；
 *       onToggle 启停（仅已有配方）；onDelete 删除（仅已有配方）
 * 返回：无
 *
 * 动作类型在 TAP / TEXT / BACK / HOME 之间循环；锚点只写 A2 文本，
 * A1 的 resourceId 只有从真实控件树里才拿得到，手写页不做这种猜测。
 */
@Composable
private fun ProcedureEditorSheet(
    draft: ProcedureDraft,
    error: String?,
    onChange: (ProcedureDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onToggle: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val colors = LocalMimirColors.current
    MimirSheet(onDismiss = onCancel) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (draft.id == null) "新建配方".t() else "编辑配方".t(),
                style = MaterialTheme.typography.headlineSmall,
                color = colors.ink,
                modifier = Modifier.weight(1f),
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
            if (onToggle != null) {
                TextActionButton(text = "停用/启用".t(), onClick = onToggle)
            }
            SheetField(
                label = "标题".t(),
                value = draft.title,
                onValueChange = { onChange(draft.copy(title = it)) },
                placeholder = "领取外卖红包".t(),
                singleLine = true,
            )
            AppField(
                packageName = draft.packageName,
                onPick = { onChange(draft.copy(packageName = it)) },
                title = "应用",
            )
            SheetField(
                label = "任务类型".t(),
                value = draft.taskType,
                onValueChange = { onChange(draft.copy(taskType = it)) },
                placeholder = "ORDER_FOOD",
                singleLine = true,
            )
            SheetField(
                label = "入口锚点".t(),
                value = draft.anchors,
                onValueChange = { onChange(draft.copy(anchors = it)) },
                placeholder = "我的\n红包卡券".t(),
            )
            SheetLabel(text = "页面与动作".t())
            draft.pages.forEachIndexed { pageIndex, page ->
                ProcedurePageEditor(
                    index = pageIndex,
                    page = page,
                    onChange = { updated -> onChange(draft.replacePage(updated)) },
                    onDelete = {
                        onChange(draft.copy(pages = draft.pages.filterNot { it.id == page.id }))
                    },
                )
            }
            TextActionButton(
                text = "+ 页面".t(),
                onClick = { onChange(draft.copy(pages = draft.pages + newPageDraft())) },
            )
            SheetField(
                label = "后置条件".t(),
                value = draft.postcondition,
                onValueChange = { onChange(draft.copy(postcondition = it)) },
                placeholder = "已发送列表出现 1 封".t(),
            )
            SheetField(
                label = "页面签名".t(),
                value = draft.signature,
                onValueChange = { onChange(draft.copy(signature = it)) },
                placeholder = "sig:9f3a…e01",
                mono = true,
            )
            if (error != null) {
                MimirBanner(kind = BannerKind.Error, text = error)
            }
            PillButton(
                text = "保存".t(),
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 功能：渲染一个页面节点及其动作（灰底盒 + 拖拽柄序号 + 动作循环 chips）
 * 参数：index 页面序号；page 页面；onChange 页面内容变更；onDelete 删除页面
 * 返回：无
 */
@Composable
private fun ProcedurePageEditor(
    index: Int,
    page: ProcedurePage,
    onChange: (ProcedurePage) -> Unit,
    onDelete: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.input))
            .background(colors.canvasSoft)
            .padding(MimirSpacing.md),
        verticalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "P%1\$d %2\$s".t(index + 1, page.title),
                style = MaterialTheme.typography.titleSmall,
                color = colors.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "删页".t(),
                style = MaterialTheme.typography.labelLarge,
                color = colors.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xxs),
            )
        }
        SheetField(
            label = "页面名".t(),
            value = page.title,
            onValueChange = { onChange(page.copy(title = it)) },
            singleLine = true,
        )
        page.actions.forEachIndexed { actionIndex, action ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                Text(
                    text = "%1\$d.%2\$d".t(index + 1, actionIndex + 1),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
                // 编辑器盒子也是 canvasSoft 底；灰底灰胶囊会完全消失，统一用描边档
                PillButton(
                    text = action.actionKind.name,
                    onClick = {
                        onChange(
                            page.replaceAction(
                                action.id,
                                action.copy(actionKind = action.actionKind.next()),
                            ),
                        )
                    },
                    kind = PillKind.Outline,
                    height = MimirSpacing.buttonSm,
                )
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "删".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable {
                            onChange(page.copy(actions = page.actions.filterNot { it.id == action.id }))
                        }
                        .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xxs),
                )
            }
            SheetField(
                label = "动作名".t(),
                value = action.title,
                onValueChange = { text ->
                    onChange(page.replaceAction(action.id, action.copy(title = text)))
                },
                singleLine = true,
            )
            SheetField(
                label = "锚点文本".t(),
                value = action.anchor?.text ?: action.anchor?.resourceId.orEmpty(),
                onValueChange = { text ->
                    onChange(
                        page.replaceAction(
                            action.id,
                            action.copy(anchor = mergeAnchor(action.anchor, text)),
                        ),
                    )
                },
                singleLine = true,
            )
        }
        TextActionButton(
            text = "+ 动作".t(),
            onClick = { onChange(page.copy(actions = page.actions + newActionDraft())) },
        )
    }
}

/**
 * 功能：替换草稿里的一个页面
 * 参数：page 新页面内容
 * 返回：替换后的草稿
 */
private fun ProcedureDraft.replacePage(page: ProcedurePage): ProcedureDraft =
    copy(pages = pages.map { if (it.id == page.id) page else it })

/**
 * 功能：替换页面里的一个动作
 * 参数：actionId 动作标识；action 新动作内容
 * 返回：替换后的页面
 */
private fun ProcedurePage.replaceAction(actionId: String, action: ProcedureAction): ProcedurePage =
    copy(actions = actions.map { if (it.id == actionId) action else it })

/**
 * 功能：新建一个空页面节点
 * 参数：无
 * 返回：带随机标识的页面
 */
private fun newPageDraft(): ProcedurePage = ProcedurePage(
    id = UUID.randomUUID().toString(),
    title = "新页面",
    pagePath = null,
)

/**
 * 功能：新建一个空动作节点
 * 参数：无
 * 返回：带随机标识的 TAP 动作
 */
private fun newActionDraft(): ProcedureAction = ProcedureAction(
    id = UUID.randomUUID().toString(),
    actionKind = ActionKind.TAP,
    title = "新动作",
    anchor = null,
)

/**
 * 功能：按编辑框文本更新锚点
 * 参数：anchor 原锚点；text 新文本
 * 返回：新锚点；文本为空时为 null
 *
 * 只改文本，保留原锚点的 resourceId / className。
 */
private fun mergeAnchor(anchor: Anchor?, text: String): Anchor? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    return (anchor ?: Anchor(level = AnchorLevel.A2)).copy(text = trimmed)
}

/**
 * 功能：在四个常用动作之间循环
 * 参数：无（扩展函数）
 * 返回：下一个动作类型
 */
private fun ActionKind.next(): ActionKind = when (this) {
    ActionKind.TAP -> ActionKind.TEXT
    ActionKind.TEXT -> ActionKind.BACK
    ActionKind.BACK -> ActionKind.HOME
    else -> ActionKind.TAP
}