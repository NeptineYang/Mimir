package com.neptine.mimir.ui.screen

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.data.db.dao.AuditEventRow
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.FilterChips
import com.neptine.mimir.ui.component.LoadingBlock
import com.neptine.mimir.ui.component.MimirHairline
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.MascotSummaryCapsule
import com.neptine.mimir.ui.component.Pager
import com.neptine.mimir.ui.component.RiskBars
import com.neptine.mimir.ui.component.SectionHeader
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.TextActionButton
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.AuditEventsViewModel
import com.neptine.mimir.ui.viewmodel.AuditFilter
import com.neptine.mimir.ui.viewmodel.AuditOutcomeRules
import com.neptine.mimir.ui.viewmodel.formatTime
import com.neptine.mimir.ui.viewmodel.parseRiskLevel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.runtime.getValue

/**
 * 功能：审计页——高危事件流（按日期分组）+ 近 7 天摘要胶囊
 * 参数：onOpenEvent 打开某条事件的证据；onOpenTaskReplay 进入"按任务回放"次入口
 * 返回：无
 *
 * 这里回答"最近哪些操作需要人确认/被阻断、它们属于哪条任务"；
 * 完整时间轴属于次入口。事件只显示摘要，证据在详情里。
 */
@Composable
fun AuditScreen(
    onOpenEvent: (Long) -> Unit,
    onOpenTaskReplay: () -> Unit,
) {
    val viewModel: AuditEventsViewModel = hiltViewModel()
    val pageState by viewModel.pageState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val weekSummary by viewModel.weekSummary.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current

    // 进页即视为已查看：抽屉的未读红标在这里清零，之后新写入的事件才重新累计。
    LaunchedEffect(Unit) { viewModel.markSeen() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(horizontal = MimirSpacing.page),
    ) {
        item {
            MimirPageHeader(
                title = "审计".t(),
                trailing = {
                    Text(
                        text = "按任务回放 →".t(),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MimirRadius.pill))
                            .clickable(onClick = onOpenTaskReplay)
                            .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xs),
                    )
                },
            )
        }

        item {
            FilterChips(
                options = AuditFilter.entries.map { it.label().t() },
                selected = AuditFilter.entries.indexOf(selectedFilter),
                onSelect = { viewModel.setFilter(AuditFilter.entries[it]) },
            )
        }

        weekSummary?.let { (blocked, confirm) ->
            item {
                MascotSummaryCapsule(
                    expression = MascotExpression.ElderAudit,
                    title = "近 7 天 · %1\$d 次阻断 · %2\$d 次待确认".t(blocked, confirm),
                    subtitle = "每条高危动作都经复核模型逐步核对".t(),
                    modifier = Modifier.padding(top = MimirSpacing.md),
                    mascotSize = 40.dp,
                )
            }
        }

        val current = pageState
        when {
            current == null -> item { LoadingBlock(label = "正在读取审计…".t()) }
            current.total == 0 -> item {
                if (selectedFilter == AuditFilter.ALL) {
                    EmptyState(
                        title = "还没有高危操作".t(),
                        hint = "需要人确认、被阻断或失败的操作会出现在这里；每一条都能追溯到任务与证据。".t(),
                        mascot = MascotExpression.ElderAudit,
                        mascotSize = 72.dp,
                    )
                } else {
                    EmptyState(
                        title = "该筛选条件下没有事件".t(),
                        hint = "换一个筛选条件，或查看全部。".t(),
                        mascot = MascotExpression.Sleepy,
                        action = {
                            TextActionButton(
                                text = "查看全部".t(),
                                onClick = { viewModel.setFilter(AuditFilter.ALL) },
                            )
                        },
                    )
                }
            }
            else -> {
                val today = LocalDate.now()
                var lastDate: LocalDate? = null
                current.rows.forEach { event ->
                    val date = dayOf(event.timestamp)
                    if (date != lastDate) {
                        item(key = "date-$date") { SectionHeader(title = dayLabel(date, today)) }
                        lastDate = date
                    }
                    item(key = event.id) {
                        AuditEventListRow(event = event, onOpen = onOpenEvent)
                    }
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
        }

        item { Spacer(modifier = Modifier.height(MimirSpacing.huge)) }
    }
}

/** 功能：筛选口径的中文标签；参数：无；返回：展示用短标签。 */
private fun AuditFilter.label(): String = when (this) {
    AuditFilter.ALL -> "全部"
    AuditFilter.BLOCKED -> "仅阻断"
    AuditFilter.CONFIRM -> "仅确认"
    AuditFilter.FAILED -> "仅失败"
}

/** 分组日期格式：月日，跨年事件另带年份。 */
private val GROUP_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")

/** 分组日期格式（跨年）：带年份避免歧义。 */
private val GROUP_DATE_FORMAT_YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日")

/**
 * 功能：取时间戳所在的本地日期
 * 参数：millis 毫秒时间戳
 * 返回：本地时区下的日期
 */
private fun dayOf(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

/**
 * 功能：生成审计事件的分组标题
 * 参数：date 事件日期；today 当前日期
 * 返回：今天 · M月d日 / 昨天 · M月d日 / 日期
 */
@Composable
private fun dayLabel(date: LocalDate, today: LocalDate): String {
    val suffix = if (date.year != today.year) {
        date.format(GROUP_DATE_FORMAT_YEAR)
    } else {
        date.format(GROUP_DATE_FORMAT)
    }
    return when (date) {
        today -> "今天 · %1\$s".t(suffix)
        today.minusDays(1) -> "昨天 · %1\$s".t(suffix)
        else -> suffix
    }
}

/**
 * 功能：渲染一行审计事件（形状 + 处置 + 风险条 + 时间 / 标题 / 来源与处置说明）
 * 参数：event 事件投影；onOpen 打开详情回调
 * 返回：无
 *
 * 标题取"目标文本 → 子目标 → 动作类型"：用户记得的是"点了去结算"，不是 "TAP"。
 */
@Composable
private fun AuditEventListRow(
    event: AuditEventRow,
    onOpen: (Long) -> Unit,
) {
    val colors = LocalMimirColors.current
    val risk = parseRiskLevel(event.riskLevel)
    val title = event.targetText?.takeIf { it.isNotBlank() }
        ?: event.subGoal.takeIf { it.isNotBlank() }
        ?: event.actionKind.takeIf { it.isNotBlank() }
        ?: event.outcome
        ?: event.decision
    val shape = eventShape(event)
    val label = eventLabel(event)
    val labelColor = when (shape) {
        StatusShape.BlockedSquare, StatusShape.FailedCross -> colors.error
        else -> colors.ink
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(event.id) }
            .padding(vertical = MimirSpacing.md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            StatusGlyph(shape = shape, size = 12.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = labelColor,
            )
            if (risk != null) RiskBars(level = risk)
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatTime(event.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
            maxLines = 2,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        Row(
            modifier = Modifier.padding(top = MimirSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "%1\$s · 步 %2\$d".t(event.taskTitle ?: event.taskId, event.stepIndex),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = dispositionText(event),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        }
    }
    MimirHairline()
}

/**
 * 功能：把事件映射为形状图形
 * 参数：event 事件投影
 * 返回：形状；阻断红方块 / 确认菱形 / 失败红叉
 *
 * 失败只看 [AuditOutcomeRules.FAILURES]：旧实现用 `outcome != "SUCCESS"`，而 Agent
 * 从不写 SUCCESS，结果每一行都画成红叉（真机审计页"全失败"实测）。
 */
private fun eventShape(event: AuditEventRow): StatusShape = when {
    isBlocked(event) -> StatusShape.BlockedSquare
    isAwaitingConfirm(event) -> StatusShape.ConfirmDiamond
    AuditOutcomeRules.isFailure(event.outcome) -> StatusShape.FailedCross
    else -> StatusShape.ConfirmDiamond
}

/**
 * 功能：判断事件是否被阻断
 * 参数：event 事件投影
 * 返回：true 表示阻断
 *
 * 当前写入值是 BLOCKED；BLOCK/DENY 是旧版本与本轮复核的取值，一并兼容。
 */
private fun isBlocked(event: AuditEventRow): Boolean =
    event.decision == "BLOCKED" || event.decision == "BLOCK" || event.decision == "DENY"

/** 功能：判断事件是否在等待人确认；参数：event 事件投影；返回：true 表示待确认。 */
private fun isAwaitingConfirm(event: AuditEventRow): Boolean =
    event.decision == "NEED_CONFIRM" || event.decision == "CONFIRM"

/**
 * 功能：事件处置短标签
 * 参数：event 事件投影
 * 返回：已阻断 / 需确认 / 已交接 / 失败 / 已确认
 */
@Composable
private fun eventLabel(event: AuditEventRow): String = when {
    isBlocked(event) -> "已阻断".t()
    isAwaitingConfirm(event) -> "需确认".t()
    AuditOutcomeRules.isHandover(event.outcome) -> "已交接".t()
    AuditOutcomeRules.isFailure(event.outcome) -> "失败".t()
    else -> "已确认".t()
}

/**
 * 功能：事件行尾的处置说明
 * 参数：event 事件投影
 * 返回：一句处置去向
 */
@Composable
private fun dispositionText(event: AuditEventRow): String = when {
    isBlocked(event) -> "已阻断，交给本人".t()
    isAwaitingConfirm(event) -> "等待确认".t()
    AuditOutcomeRules.isHandover(event.outcome) -> "已交接，交给本人继续".t()
    AuditOutcomeRules.isFailure(event.outcome) -> "失败 · %1\$s".t(event.outcome.orEmpty())
    else -> "已确认".t()
}