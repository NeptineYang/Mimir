package com.neptine.mimir.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.ui.component.AuditStepDetail
import com.neptine.mimir.ui.component.AuditStepRow
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.LoadingBlock
import com.neptine.mimir.ui.component.MimirHairline
import com.neptine.mimir.ui.component.MimirIcons
import com.neptine.mimir.ui.component.Pager
import com.neptine.mimir.ui.component.SectionHeader
import com.neptine.mimir.ui.component.SegmentedBar
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.SubPageHeader
import com.neptine.mimir.ui.component.statusShapeOf
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.AuditSelectPage
import com.neptine.mimir.ui.viewmodel.AuditUiState
import com.neptine.mimir.ui.viewmodel.AuditViewModel
import com.neptine.mimir.ui.viewmodel.TaskRow
import com.neptine.mimir.ui.viewmodel.formatSeconds
import com.neptine.mimir.ui.viewmodel.formatTime

/**
 * 功能：按任务回放——选任务，或逐步查看某次任务的完整时间轴
 * 参数：onBack 返回上一页；onSelectTask 选中某个任务进行回放
 * 返回：无
 *
 * 枚举字段（riskLevel / decision / outcome）一律原样显示：
 * 这一页的价值是"可核对"，改写会破坏证据链。
 */
@Composable
fun AuditTaskScreen(
    onBack: () -> Unit,
    onSelectTask: (String) -> Unit,
) {
    val viewModel: AuditViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selectPage by viewModel.selectPage.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = MimirSpacing.page),
    ) {
        item { SubPageHeader(title = "按任务回放".t(), onBack = onBack) }

        when (val current = state) {
            null -> item { LoadingBlock(label = "正在读取任务…".t()) }
            is AuditUiState.Selecting -> {
                val page = selectPage
                if (page == null) {
                    item { LoadingBlock(label = "正在读取任务…".t()) }
                } else {
                    selectingItems(
                        page = page,
                        onSelectTask = onSelectTask,
                        onPrev = viewModel::goPrevSelectPage,
                        onNext = viewModel::goNextSelectPage,
                    )
                }
            }
            is AuditUiState.Detail -> detailItems(detail = current, onSelectStep = viewModel::selectStep)
        }

        item { Spacer(modifier = Modifier.height(MimirSpacing.huge)) }
    }
}

/**
 * 功能：渲染"选任务"态（分页列表：形状 + 原话 + 标识/步数/日期 + chevron）
 * 参数：page 当前页；onSelectTask 选中回调；onPrev/onNext 翻页
 * 返回：无
 */
private fun LazyListScope.selectingItems(
    page: AuditSelectPage,
    onSelectTask: (String) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    if (page.total == 0) {
        item {
            EmptyState(
                title = "还没有可审计的任务".t(),
                hint = "每次执行都会把每一步写进审计表。当前审计表为空，因为还没有任何任务进入执行。".t(),
            )
        }
        return
    }
    item { SectionHeader(title = "选择任务 · 共 %1\$d 条".t(page.total)) }
    items(page.rows, key = { it.taskId }) { task ->
        TaskSelectRow(task = task, onSelectTask = onSelectTask)
    }
    item {
        Pager(
            page = page.page,
            pageCount = page.pageCount,
            onPrev = onPrev,
            onNext = onNext,
        )
    }
}

/**
 * 功能：渲染"选任务"列表中的一行
 * 参数：task 任务投影；onSelectTask 选中回调
 * 返回：无
 */
@Composable
private fun TaskSelectRow(
    task: TaskRow,
    onSelectTask: (String) -> Unit,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectTask(task.taskId) }
            .padding(vertical = MimirSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        StatusGlyph(
            shape = task.state?.let { statusShapeOf(it) } ?: StatusShape.CancelSquare,
            size = 14.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.inputText,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 2,
            )
            Text(
                text = "%1\$s · %2\$d 步 · %3\$s".t(
                    task.taskId.take(8),
                    task.stepCount,
                    formatTime(task.createdAt),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Icon(
            imageVector = MimirIcons.ChevronRight,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
    MimirHairline()
}

/**
 * 功能：渲染"回放"态（概要卡作为 item，步骤作为 LazyColumn items）
 * 参数：detail 回放数据；onSelectStep 选中某一步
 * 返回：无
 */
private fun LazyListScope.detailItems(
    detail: AuditUiState.Detail,
    onSelectStep: (Long?) -> Unit,
) {
    item { DetailSummary(detail = detail) }
    if (detail.steps.isEmpty()) {
        item {
            EmptyState(
                title = "该任务还没有审计记录".t(),
                hint = "审计按步写入。没有记录通常意味着任务尚未进入执行阶段。".t(),
            )
        }
    } else {
        items(detail.steps, key = { it.id }) { step ->
            AuditStepRow(
                step = step,
                selected = step.id == detail.selected?.id,
                showActionKind = true,
                onClick = {
                    onSelectStep(if (step.id == detail.selected?.id) null else step.id)
                },
            )
            if (step.id == detail.selected?.id) {
                AuditStepDetail(step = step)
            }
        }
    }
}

/**
 * 功能：渲染回放概要卡与"步骤"标题
 * 参数：detail 回放数据
 * 返回：无
 */
@Composable
private fun DetailSummary(detail: AuditUiState.Detail) {
    val colors = LocalMimirColors.current
    val task = detail.task
    val timed = remember(detail) { detail.steps.filter { it.totalMs > 0 } }
    val observeMs = remember(timed) { timed.sumOf { it.observeMs } }
    val decideMs = remember(timed) { timed.sumOf { it.decideMs } }
    val actMs = remember(timed) { timed.sumOf { it.actMs } }
    val totalMs = remember(timed) { timed.sumOf { it.totalMs } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(MimirRadius.md))
                .background(colors.canvasSofter)
                .padding(MimirSpacing.lg),
        ) {
            Text(
                text = task?.inputText ?: "该任务记录已不存在，只保留审计步骤。".t(),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            if (task != null && task.packageName.isNotBlank()) {
                Text(
                    text = task.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(top = MimirSpacing.xxs),
                )
            }
            Row(
                modifier = Modifier.padding(top = MimirSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.lg),
            ) {
                ReplayStat(value = "${task?.stepCount ?: detail.steps.size}", label = "完成步数".t())
                ReplayStat(value = "${task?.budgetModelCalls ?: 0}", label = "模型调用".t())
                ReplayStat(
                    value = if (totalMs > 0) formatSeconds(totalMs) else "—",
                    label = "总耗时".t(),
                )
            }
            if (totalMs > 0) {
                SegmentedBar(
                    parts = listOf(
                        observeMs.toFloat() to colors.ink,
                        decideMs.toFloat() to colors.slate,
                        actMs.toFloat() to colors.muted,
                    ),
                    modifier = Modifier.padding(top = MimirSpacing.md),
                )
                Text(
                    text = "时间轴 · 耗时构成：观察 %1\$d%% · 模型 %2\$d%% · 动作 %3\$d%%".t(
                        percent(observeMs, totalMs),
                        percent(decideMs, totalMs),
                        percent(actMs, totalMs),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            } else {
                Text(
                    text = "步耗时未留存（v6 之前的记录）。".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            }
        }

        SectionHeader(title = "步骤".t(), modifier = Modifier.padding(top = MimirSpacing.lg))
    }
}

/**
 * 功能：回放概要卡里的一个数字格
 * 参数：value 数字文本；label 标签
 * 返回：无
 */
@Composable
private fun ReplayStat(value: String, label: String) {
    val colors = LocalMimirColors.current
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.displaySmall,
            color = colors.ink,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
        )
    }
}

/** 功能：整数百分比；参数：part 分量；total 总量；返回：0-100 整数。 */
private fun percent(part: Long, total: Long): Int =
    if (total <= 0) 0 else ((part.toDouble() / total) * 100).toInt()