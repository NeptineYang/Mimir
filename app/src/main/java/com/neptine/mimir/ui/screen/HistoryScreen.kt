package com.neptine.mimir.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.core.contract.PreferenceCategory
import com.neptine.mimir.core.contract.TaskState
import com.neptine.mimir.ui.component.AuditStepRow
import com.neptine.mimir.ui.component.ConfirmCard
import com.neptine.mimir.ui.component.DistributionBar
import com.neptine.mimir.ui.component.DistributionPart
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.ExpandableSection
import com.neptine.mimir.ui.component.FailureBar
import com.neptine.mimir.ui.component.FailureBars
import com.neptine.mimir.ui.component.FilterChips
import com.neptine.mimir.ui.component.KeyValueRow
import com.neptine.mimir.ui.component.LoadingBlock
import com.neptine.mimir.ui.component.MimirHairline
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.Pager
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.PreferenceEditorSheet
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.TextActionButton
import com.neptine.mimir.ui.component.statusShapeOf
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.AuditRow
import com.neptine.mimir.ui.viewmodel.HistoryDetail
import com.neptine.mimir.ui.viewmodel.HistoryFilter
import com.neptine.mimir.ui.viewmodel.HistoryViewModel
import com.neptine.mimir.ui.viewmodel.PreferenceDraft
import com.neptine.mimir.ui.viewmodel.RunStats
import com.neptine.mimir.ui.viewmodel.TaskRow
import com.neptine.mimir.ui.viewmodel.canReopenResult
import com.neptine.mimir.ui.viewmodel.formatRate
import com.neptine.mimir.ui.viewmodel.formatSeconds
import com.neptine.mimir.ui.viewmodel.formatTime
import java.util.Locale
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：历史页——已结束任务的账本，展开看结果与步骤摘要，顶部运行统计随筛选范围
 * 参数：onCreateTask 跳转任务页；onOpenAudit 打开该任务的完整审计回放
 * 返回：无
 *
 * 手风琴让同一条时间线上的信息原地铺开；统计卡放在列表上方，
 * 收起只留一行成功率摘要，展开给六个数字 + 终态分布 + 失败分类 + 原因码。
 * 删除会同时清掉审计、意图、授权与截图，因此必须二次确认。
 */
@Composable
fun HistoryScreen(
    onCreateTask: () -> Unit,
    onOpenAudit: (String) -> Unit,
) {
    val viewModel: HistoryViewModel = hiltViewModel()
    val pageState by viewModel.pageState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current
    var pendingRemoval by remember { mutableStateOf<TaskRow?>(null) }
    var pendingPreference by remember { mutableStateOf<PreferenceDraft?>(null) }
    var preferenceError by remember { mutableStateOf<String?>(null) }

    val current = pageState
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = MimirSpacing.page),
    ) {
        item { MimirPageHeader(title = "历史".t()) }

        item {
            FilterChips(
                options = HistoryFilter.entries.map { it.label().t() },
                selected = HistoryFilter.entries.indexOf(selectedFilter),
                onSelect = { viewModel.setFilter(HistoryFilter.entries[it]) },
            )
        }

        // 统计在列表上方：先回答"这段时间整体怎么样"，再扫单条。
        stats?.let { statistics ->
            if (statistics.finishedTasks + statistics.abortedTasks > 0) {
                item {
                    ExpandableSection(
                        title = "运行统计".t(),
                        modifier = Modifier.padding(top = MimirSpacing.md),
                        summary = "成功率 %1\$s · 首次 %2\$s".t(
                            formatRate(statistics.strictSuccessRate),
                            formatRate(statistics.firstTryRate),
                        ),
                    ) {
                        RunStatsContent(stats = statistics)
                    }
                }
            }
        }

        if (current == null) {
            item { LoadingBlock(label = "正在读取历史…".t()) }
        } else if (current.total == 0) {
            item {
                if (selectedFilter == HistoryFilter.ALL) {
                    EmptyState(
                        title = "还没有历史记录".t(),
                        hint = "任务结束、失败或被放弃后会出现在这里。".t(),
                        mascot = com.neptine.mimir.ui.component.MascotExpression.Sleepy,
                        action = { TextActionButton(text = "去创建".t(), onClick = onCreateTask) },
                    )
                } else {
                    EmptyState(
                        title = "%1\$s没有结束的任务".t(selectedFilter.label().t()),
                        hint = "换一个时间范围，或查看全部。".t(),
                        mascot = com.neptine.mimir.ui.component.MascotExpression.Sleepy,
                        action = {
                            TextActionButton(
                                text = "查看全部".t(),
                                onClick = { viewModel.setFilter(HistoryFilter.ALL) },
                            )
                        },
                    )
                }
            }
        } else {
            // 标题与行分开成 item：20 条记录不再整页一起组合/绘制，只保留可见行的开销。
            items(items = current.rows, key = { it.taskId }) { row ->
                HistoryRow(
                    row = row,
                    // 只把属于这一行的展开项传下去：其余行拿 null，避免每次状态变化都让整页失效。
                    detail = detail?.takeIf { it.taskId == row.taskId },
                    onToggle = { viewModel.toggleExpanded(row.taskId) },
                    onOpenAudit = { onOpenAudit(row.taskId) },
                    onOpenResult = { viewModel.openResult(row.taskId) },
                    onRemember = {
                        preferenceError = null
                        pendingPreference = preferenceDraftOf(row)
                    },
                    onRemove = { pendingRemoval = row },
                )
            }
            item {
                Pager(
                    page = current.page,
                    pageCount = current.pageCount,
                    onPrev = viewModel::goPrev,
                    onNext = viewModel::goNext,
                )
            }
        }

        item { Spacer(modifier = Modifier.height(MimirSpacing.huge)) }
    }

    pendingRemoval?.let { row ->
        ConfirmCard(
            title = "删除这条历史？".t(),
            body = "同时删除 %1\$d 步审计记录与截图。此操作不可撤销。".t(row.stepCount),
            onDismiss = { pendingRemoval = null },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                PillButton(
                    text = "取消".t(),
                    onClick = { pendingRemoval = null },
                    kind = PillKind.Secondary,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "删除".t(),
                    onClick = {
                        viewModel.removeTask(row.taskId)
                        pendingRemoval = null
                    },
                    kind = PillKind.Danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    pendingPreference?.let { draft ->
        PreferenceEditorSheet(
            draft = draft,
            error = preferenceError,
            onChange = { pendingPreference = it },
            onSave = {
                viewModel.savePreference(
                    draft = draft,
                    onFailure = { preferenceError = it },
                    onSaved = { pendingPreference = null },
                )
            },
            onCancel = { pendingPreference = null },
        )
    }
}

/**
 * 功能：把一条历史任务预填成偏好草稿
 * 参数：row 任务行
 * 返回：偏好草稿；标题取任务原话前 24 字，作用域取任务包名
 *
 * 预填内容只是起点，保存前必须由用户确认——这是"任务后确认"而不是自动学习。
 */
private fun preferenceDraftOf(row: TaskRow): PreferenceDraft = PreferenceDraft(
    id = null,
    category = PreferenceCategory.GENERAL,
    subject = "",
    title = row.inputText.take(24),
    content = row.inputText,
    value = "",
    scope = row.packageName,
)

/**
 * 功能：渲染运行统计展开内容（六数字 + 耗时构成 + 终态分布 + 失败分类 + 原因码）
 * 参数：stats 聚合结果
 * 返回：无
 *
 * 只展示能自动算的指标；记忆致错率需要人工回放归因，如实写"未自动统计"。
 */
@Composable
private fun RunStatsContent(stats: RunStats) {
    val colors = LocalMimirColors.current
    Column(verticalArrangement = Arrangement.spacedBy(MimirSpacing.lg)) {
        Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md)) {
            StatCell(value = formatRate(stats.strictSuccessRate), label = "成功率".t(), modifier = Modifier.weight(1f))
            StatCell(value = formatRate(stats.firstTryRate), label = "首次成功率".t(), modifier = Modifier.weight(1f))
            StatCell(
                value = if (stats.timedSteps == 0) "—" else formatSeconds(stats.avgTotalMs),
                label = "平均步耗时".t(),
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md)) {
            StatCell(
                value = String.format(Locale.ROOT, "%.1f", stats.avgSteps),
                label = "平均步数".t(),
                modifier = Modifier.weight(1f),
            )
            StatCell(value = formatRate(stats.noEffectRate), label = "无效步".t(), modifier = Modifier.weight(1f))
            StatCell(value = formatRate(stats.memoryHitRate), label = "记忆命中".t(), modifier = Modifier.weight(1f))
        }
        if (stats.timedSteps > 0) {
            Text(
                text = "观察 %1\$s · 模型 %2\$s · 动作 %3\$s".t(
                    formatSeconds(stats.avgObserveMs),
                    formatSeconds(stats.avgDecideMs),
                    formatSeconds(stats.avgActMs),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Column {
            Text(
                text = "终态分布".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(bottom = MimirSpacing.sm),
            )
            val done = stats.stateCounts.filter { it.first in DONE_STATES }.sumOf { it.second }
            val held = stats.stateCounts.filter { it.first == "COMPLETED_UNVERIFIED" }.sumOf { it.second }
            val failed = stats.stateCounts.filter { it.first == "FAILED" }.sumOf { it.second }
            DistributionBar(
                parts = listOf(
                    DistributionPart("完成".t(), done, colors.ink),
                    DistributionPart("挂起".t(), held, colors.slate),
                    DistributionPart("失败".t(), failed, colors.error),
                    DistributionPart("取消".t(), stats.abortedTasks, colors.muted),
                ),
            )
        }
        if (stats.failureCategories.isNotEmpty()) {
            Column {
                Text(
                    text = "失败分类".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(bottom = MimirSpacing.sm),
                )
                FailureBars(
                    items = stats.failureCategories.map { (label, count) ->
                        FailureBar(
                            label = label,
                            value = count,
                            color = if (label == "安全与人机") colors.ink else colors.error,
                        )
                    },
                )
            }
        }
        if (stats.reasonCounts.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                stats.reasonCounts.take(8).forEach { (code, count) ->
                    Text(
                        text = "$code $count",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.bodyMuted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MimirRadius.pill))
                            .background(colors.canvas)
                            .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.xs),
                    )
                }
            }
        }
        if (stats.memoryHitSteps > 0) {
            Text(
                text = "记忆致错率需按审计回放人工归因，未自动统计。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
    }
}

/** 终态分布里读作"完成"的状态集合。 */
private val DONE_STATES = setOf("DONE", "DONE_READBACK", "VERIFIED_BY_HUMAN")

/**
 * 功能：渲染一个统计大数字格（数字 + 小灰标签）
 * 参数：value 数字文本；label 标签；modifier 修饰符
 * 返回：无
 */
@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = LocalMimirColors.current
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.displayMedium,
            color = colors.ink,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
        )
    }
}

/**
 * 功能：为历史步骤生成一句"做了什么"
 * 参数：step 审计步骤
 * 返回：优先模型自述 summary，其次"动词 + 目标文本"，再次复核理由/子目标
 */
@Composable
private fun historyTitle(step: AuditRow): String {
    step.summary?.let { return it }
    val target = step.targetText?.takeIf { it.isNotBlank() }
    val verb = actionVerb(step.actionKind)
    if (target != null && verb != null) return "$verb $target"
    return step.reviewReason?.takeIf { it.isNotBlank() }
        ?: step.subGoal.takeIf { it.isNotBlank() }
        ?: step.actionKind
}

/** 功能：动作类型的中文动词；参数：actionKind 动作类型；返回：动词，未知类型为 null。 */
@Composable
private fun actionVerb(actionKind: String): String? = when (actionKind) {
    "TAP" -> "点击".t()
    "SWIPE" -> "滑动".t()
    "TEXT" -> "输入".t()
    "BACK" -> "返回".t()
    "HOME" -> "回主屏".t()
    "LAUNCH" -> "启动".t()
    "WAIT" -> "等待".t()
    "CREDENTIAL" -> "使用凭据".t()
    else -> null
}

/** 功能：时间筛选的中文标签；参数：无；返回：展示用短标签。 */
private fun HistoryFilter.label(): String = when (this) {
    HistoryFilter.TODAY -> "今天"
    HistoryFilter.WEEK -> "本周"
    HistoryFilter.MONTH -> "本月"
    HistoryFilter.ALL -> "全部"
}

/**
 * 功能：渲染历史中的一条任务（手风琴：折叠行 + 展开灰卡）
 * 参数：row 任务展示模型；detail 当前展开项；onToggle 展开/收起；onOpenAudit 打开完整审计回放；
 *       onOpenResult 重新打开结果页；onRemember 记偏好；onRemove 请求删除
 * 返回：无
 *
 * 折叠态保留原话、步数/调用、失败原因与时间——它们是"要不要展开"的判断依据。
 * 展开卡里结果总结在最前，字段与步骤摘要是补充材料。
 */
@Composable
private fun HistoryRow(
    row: TaskRow,
    detail: HistoryDetail?,
    onToggle: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenResult: () -> Unit,
    onRemember: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val state = row.state
    val expanded = detail != null
    // 只列真正落到设备上的动作：系统事件与动作行会重复。
    val steps = if (expanded) {
        detail?.steps.orEmpty().filter { it.actionKind.isNotBlank() }
    } else {
        emptyList()
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(vertical = MimirSpacing.md),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            StatusGlyph(
                shape = state?.let { statusShapeOf(it) } ?: StatusShape.CancelSquare,
                size = 14.dp,
                modifier = Modifier.padding(top = 3.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MimirSpacing.xxs),
            ) {
                Text(
                    text = row.inputText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "%1\$d 步 · %2\$d 次调用".t(row.stepCount, row.budgetModelCalls),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                row.suspendReason?.takeIf { it.isNotBlank() }?.let { reason ->
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state == TaskState.FAILED) colors.error else colors.bodyMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = formatTime(row.finishedAt ?: row.createdAt),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = tween(220), expandFrom = Alignment.Top) +
                fadeIn(animationSpec = tween(180)),
            exit = shrinkVertically(animationSpec = tween(200), shrinkTowards = Alignment.Top) +
                fadeOut(animationSpec = tween(120)),
        ) {
            Column(
                modifier = Modifier
                    .padding(bottom = MimirSpacing.md)
                    .clip(RoundedCornerShape(MimirRadius.md))
                    .background(colors.canvasSofter)
                    .padding(MimirSpacing.lg),
            ) {
                row.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                    Text(
                        text = "结果：%1\$s".t(summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink,
                        modifier = Modifier.padding(bottom = MimirSpacing.sm),
                    )
                }
                KeyValueRow(
                    key = "目标应用".t(),
                    value = row.packageName.ifBlank { "—（尚未解析）".t() },
                )
                KeyValueRow(key = "原因码".t(), value = row.reasonCode ?: "—", mono = true)
                KeyValueRow(
                    key = "用量".t(),
                    value = "%1\$d 调用 · %2\$d/%3\$d 步".t(
                        row.budgetModelCalls,
                        row.stepCount,
                        row.maxSteps,
                    ),
                    mono = true,
                )
                KeyValueRow(
                    key = "结束时间".t(),
                    value = formatTime(row.finishedAt ?: row.createdAt),
                    mono = true,
                )

                Text(
                    text = "步骤摘要".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(top = MimirSpacing.md, bottom = MimirSpacing.xxs),
                )
                if (steps.isEmpty()) {
                    Text(
                        text = "该任务没有审计记录。通常意味着它尚未进入执行阶段就被取消。".t(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                        modifier = Modifier.padding(vertical = MimirSpacing.sm),
                    )
                } else {
                    steps.forEach { step ->
                        AuditStepRow(
                            step = step,
                            title = historyTitle(step),
                            showGeneration = false,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MimirSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 结果页只在保留期内可回看；错过通知后这里就是唯一入口。
                    if (row.canReopenResult()) {
                        PillButton(
                            text = "查看结果".t(),
                            onClick = onOpenResult,
                            kind = PillKind.Primary,
                            height = MimirSpacing.buttonSm,
                        )
                    }
                    PillButton(
                        text = "审计回放".t(),
                        onClick = onOpenAudit,
                        kind = PillKind.Outline,
                        height = MimirSpacing.buttonSm,
                    )
                    // 展开面板是 canvasSofter 底：灰胶囊会与底色糊在一起，改描边档
                    PillButton(
                        text = "记偏好".t(),
                        onClick = onRemember,
                        kind = PillKind.Outline,
                        height = MimirSpacing.buttonSm,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "删除".t(),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.error,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MimirRadius.pill))
                            .clickable(onClick = onRemove)
                            .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xs),
                    )
                }
            }
        }
        MimirHairline()
    }
}