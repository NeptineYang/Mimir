package com.neptine.mimir.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.core.contract.RiskLevel
import com.neptine.mimir.core.contract.TaskState
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.HeaderActionButton
import com.neptine.mimir.ui.component.KeyValueRow
import com.neptine.mimir.ui.component.MimirIcons
import com.neptine.mimir.ui.component.Mascot
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.RiskBars
import com.neptine.mimir.ui.component.SegmentControl
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LightMimirColors
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.theme.TakeoverDarkColors
import com.neptine.mimir.ui.viewmodel.AuditRow
import com.neptine.mimir.ui.viewmodel.LocalWriteResult
import com.neptine.mimir.ui.viewmodel.PreviewFrame
import com.neptine.mimir.ui.viewmodel.TakeoverViewModel
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue

/** 副屏原生分辨率的宽高比；画面框按它比例还原，避免预览变形。 */
private const val SECONDARY_DISPLAY_RATIO = 720f / 1600f

/** 判定"这一步可以继续一次"的审计处置值，与 Orchestrator 写入的一致。 */
private const val DECISION_NEED_CONFIRM = "NEED_CONFIRM"

/** 结果未知、必须先只读核对的审计结果值，与 Orchestrator 写入的一致。 */
private val UNRESOLVED_OUTCOMES = setOf("OUTCOME_UNKNOWN", "UNRESOLVED_WRITE")

/** 挂起任务的恢复方式。 */
private enum class ResumeMode {
    /** 不提供继续：仅本人步骤。 */
    NONE,

    /** 用户核对未决写入后继续：不重放动作，Agent 重新观测。 */
    RECONCILE,

    /** 签发一次性授权后继续：L2A 可授权副作用。 */
    CONFIRM_ONCE,

    /** 直接继续：冲突、前台不符、验证未通过等可自行恢复的挂起。 */
    PLAIN,
}

/**
 * 功能：接管页——深色沉浸远程操作台：白框副屏画面 + 圆形传输控制 + 白色处置面板
 * 参数：onBack 返回上一页
 * 返回：无
 *
 * 画面由 DisplayPort 提供（PixelCopy 主路径、无障碍 takeScreenshot 兜底），
 * 只在任务挂起且有活动副屏时轮询。没有画面就明确写"无信号"，
 * 不拿模拟画面冒充 agent 正在跑。处置区在画面下方的白色面板里，
 * 与预览的触控转发区物理分离，盲点不会把处置点击发进副屏。
 */
@Composable
fun TakeoverScreen(onBack: () -> Unit) {
    val viewModel: TakeoverViewModel = hiltViewModel()
    val task by viewModel.task.collectAsStateWithLifecycle()
    val lastStep by viewModel.lastStep.collectAsStateWithLifecycle()
    val previewFrame by viewModel.preview.collectAsStateWithLifecycle()
    val takeover by viewModel.takeover.collectAsStateWithLifecycle()
    val paused by viewModel.paused.collectAsStateWithLifecycle()
    val steps by viewModel.steps.collectAsStateWithLifecycle()
    val replayIndex by viewModel.replayIndex.collectAsStateWithLifecycle()
    val replayFrame by viewModel.replayFrame.collectAsStateWithLifecycle()
    val localText by viewModel.localText.collectAsStateWithLifecycle()
    val writeResult by viewModel.writeResult.collectAsStateWithLifecycle()
    val writing by viewModel.writing.collectAsStateWithLifecycle()

    // 页面可见期间才轮询取帧；离开页面立即停，避免持续占用 binder 与解码资源
    DisposableEffect(viewModel.taskId) {
        viewModel.startPreview()
        onDispose {
            viewModel.exitTakeover()
            viewModel.stopPreview()
        }
    }

    // 任务恢复或被放弃时收回触控权并退出回放，避免停在上一个任务的旧画面
    LaunchedEffect(task?.state) {
        if (task?.state != TaskState.NEED_HUMAN) {
            viewModel.exitReplay()
            viewModel.exitTakeover()
        }
    }

    CompositionLocalProvider(LocalMimirColors provides TakeoverDarkColors) {
        val colors = LocalMimirColors.current
        val replayAt = replayIndex
        val replayStep = replayAt?.let { steps.getOrNull(it) }
        val modeLabel = when {
            replayAt != null -> "回放".t()
            takeover -> "接管".t()
            paused -> "暂停".t()
            previewFrame != null -> "实时".t()
            task?.state == TaskState.NEED_HUMAN -> "已挂起".t()
            else -> "待机".t()
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .statusBarsPadding()
                // 接管页是 edge-to-edge：不补导航栏 inset 时，底部「继续一次」会落到
                // 手势导航区里，点击被系统吃掉（真机实测按钮范围 [88,2347][992,2400]）。
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MimirSpacing.page)
                    .padding(top = MimirSpacing.sm, bottom = MimirSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
            ) {
                HeaderActionButton(
                    icon = MimirIcons.ArrowLeft,
                    contentDescription = "返回".t(),
                    onClick = {
                        viewModel.exitTakeover()
                        onBack()
                    },
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "接管 · %1\$s".t(task?.inputText?.take(12) ?: viewModel.taskId?.take(8) ?: "无任务".t()),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                        maxLines = 1,
                    )
                    Text(
                        text = "%1\$s · 步 %2\$d/%3\$d".t(
                            viewModel.taskId?.take(8) ?: "—",
                            task?.stepCount ?: 0,
                            task?.maxSteps ?: 40,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                }
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .background(colors.elevated)
                        .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.xs),
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MimirSpacing.page),
            ) {
            // 白手机框：副屏画面居中，触控转发只发生在框内
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.66f)
                        .aspectRatio(SECONDARY_DISPLAY_RATIO)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.ink)
                        .padding(6.dp),
                ) {
                    val live = previewFrame
                    // 回放只看历史截图：该步没有留存就明确显示"未留存"
                    val shown = if (replayIndex != null) replayFrame else live?.bitmap
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.canvasSofter),
                    ) {
                        if (shown != null) {
                            Image(
                                bitmap = shown.asImageBitmap(),
                                contentDescription = if (replayIndex != null) "回放画面".t() else "副屏实时画面".t(),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(
                                        takeover,
                                        task?.state,
                                        replayIndex,
                                        shown.width,
                                        shown.height,
                                    ) {
                                        // 只有接管档才接收触控：查看档与回放都必须保持只读
                                        if (!takeover || task?.state != TaskState.NEED_HUMAN) {
                                            return@pointerInput
                                        }
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val path = mutableListOf<Pair<Float, Float>>()
                                            down.position.toFraction(
                                                size, shown.width, shown.height,
                                            )?.let { path += it }

                                            var moved = false
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes
                                                    .firstOrNull { it.id == down.id } ?: break
                                                if (!change.pressed) break
                                                if (change.positionChanged()) {
                                                    if (!moved &&
                                                        (change.position - down.position)
                                                            .getDistance() > viewConfiguration.touchSlop
                                                    ) {
                                                        moved = true
                                                    }
                                                    if (moved) {
                                                        change.position.toFraction(
                                                            size, shown.width, shown.height,
                                                        )?.let { path += it }
                                                    }
                                                }
                                                change.consume()
                                            }

                                            if (moved && path.size >= 2) {
                                                viewModel.forwardSwipe(path)
                                            } else {
                                                down.position.toFraction(
                                                    size, shown.width, shown.height,
                                                )?.let { viewModel.forwardTap(it.first, it.second) }
                                            }
                                        }
                                    },
                            )
                        } else if (replayIndex != null) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = "该步未留存画面".t(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.ink,
                                )
                                Text(
                                    text = "截图在动作执行后写入；这条记录早于截图留存，或该步没有可用的前后帧。".t(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.bodyMuted,
                                    modifier = Modifier.padding(MimirSpacing.lg),
                                )
                            }
                        } else {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Mascot(expression = MascotExpression.Surprised, size = 72.dp)
                                Text(
                                    text = "无信号".t(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.ink,
                                    modifier = Modifier.padding(top = MimirSpacing.md),
                                )
                                Text(
                                    text = "副屏已被系统回收，正在重建".t(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.bodyMuted,
                                    modifier = Modifier.padding(top = MimirSpacing.xxs),
                                )
                                PillButton(
                                    text = "重试连接".t(),
                                    onClick = viewModel::startPreview,
                                    kind = PillKind.White,
                                    height = MimirSpacing.buttonSm,
                                    modifier = Modifier.padding(top = MimirSpacing.md),
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = when {
                    replayStep != null -> "副屏 #2 · 回放 · 第 %1\$d 步".t(replayStep.stepIndex)
                    takeover -> "副屏 #2 · 接管中 · 触控已转发".t()
                    paused -> "副屏 #2 · 暂停 · 保留最后一帧".t()
                    else -> previewLine(previewFrame, task?.state)
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MimirSpacing.sm),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )

            // 圆形传输控制：回放=上一步/下一步/退出；查看=暂停/继续+单步回放
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MimirSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xl, Alignment.CenterHorizontally),
            ) {
                if (replayAt == null) {
                    TransportButton(
                        icon = if (paused) MimirIcons.Play else MimirIcons.Pause,
                        label = if (paused) "继续画面".t() else "暂停画面".t(),
                        enabled = previewFrame != null,
                        onClick = viewModel::togglePause,
                    )
                    TransportButton(
                        icon = MimirIcons.SkipForward,
                        label = "单步回放".t(),
                        enabled = steps.isNotEmpty(),
                        onClick = viewModel::startReplay,
                    )
                } else {
                    TransportButton(
                        icon = MimirIcons.SkipBack,
                        label = "上一步".t(),
                        enabled = replayAt > 0,
                        onClick = viewModel::replayPrevious,
                    )
                    TransportButton(
                        icon = MimirIcons.SkipForward,
                        label = "下一步".t(),
                        enabled = replayAt < steps.lastIndex,
                        onClick = viewModel::replayNext,
                    )
                    TransportButton(
                        icon = MimirIcons.Close,
                        label = "退出回放".t(),
                        enabled = true,
                        onClick = viewModel::exitReplay,
                    )
                }
            }

            Spacer(modifier = Modifier.height(MimirSpacing.lg))

            // 白色处置面板：与深色画面区物理分离，处置点击不会落进触控转发区
            CompositionLocalProvider(LocalMimirColors provides LightMimirColors) {
                val light = LocalMimirColors.current
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .background(light.canvas)
                        .padding(MimirSpacing.lg),
                ) {
                    val current = task
                    when {
                        takeover -> TakeoverInputPanel(
                            localText = localText,
                            onLocalTextChange = viewModel::onLocalTextChange,
                            onWrite = viewModel::writeLocalText,
                            writing = writing,
                            writeResult = writeResult,
                            onHandBack = viewModel::handBack,
                        )
                        current == null -> Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Mascot(expression = MascotExpression.Sleepy, size = 72.dp)
                            Text(
                                text = "没有可接管的任务".t(),
                                style = MaterialTheme.typography.titleMedium,
                                color = light.ink,
                                modifier = Modifier.padding(top = MimirSpacing.md),
                            )
                            Text(
                                text = "需要你处理的任务会出现在任务页和通知里。".t(),
                                style = MaterialTheme.typography.bodySmall,
                                color = light.bodyMuted,
                                modifier = Modifier.padding(top = MimirSpacing.xxs),
                            )
                            PillButton(
                                text = "回到任务".t(),
                                onClick = onBack,
                                modifier = Modifier.padding(top = MimirSpacing.md),
                            )
                        }
                        replayStep != null -> ReplayStepPanel(step = replayStep, hasFrame = replayFrame != null)
                        current.state == TaskState.NEED_HUMAN -> PendingPanel(
                            task = current,
                            lastStep = lastStep,
                            onContinue = viewModel::continueTask,
                            onContinueAfterCheck = viewModel::continueAfterManualCheck,
                            onAbort = viewModel::abort,
                            canEnterTakeover = previewFrame != null,
                            onEnterTakeover = viewModel::enterTakeover,
                        )
                        else -> EmptyState(
                            title = "任务不在挂起状态".t(),
                            hint = "接管页在任务进入 NEED_HUMAN 时使用；当前任务仍在执行或已结束。".t(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(MimirSpacing.huge))
            }
        }
    }
}

/**
 * 功能：圆形传输按钮（图标圆 + 下方小标签）
 * 参数：icon 图标；label 标签；enabled 是否可用；onClick 点击回调
 * 返回：无
 */
@Composable
private fun TransportButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.elevated)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (enabled) colors.ink else colors.muted,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            modifier = Modifier.padding(top = MimirSpacing.xs),
        )
    }
}

/**
 * 功能：挂起处置白色面板（吉祥物 + 处置说明 + 主操作 + 档位入口 + 放弃 + 任务信息）
 * 参数：task 任务行；lastStep 最近一步；onContinue/onContinueAfterCheck/onAbort 处置回调；
 *       canEnterTakeover 是否可进接管档；onEnterTakeover 进接管档
 * 返回：无
 */
@Composable
private fun PendingPanel(
    task: com.neptine.mimir.ui.viewmodel.TaskRow,
    lastStep: AuditRow?,
    onContinue: () -> Unit,
    onContinueAfterCheck: () -> Unit,
    onAbort: () -> Unit,
    canEnterTakeover: Boolean,
    onEnterTakeover: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val mode = resumeModeOf(lastStep)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        Mascot(expression = MascotExpression.NeedHuman, size = 44.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.suspendReason ?: "需要你本人完成".t(),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
            Text(
                text = "Agent 已停住，不会替你点。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        }
    }
    Row(
        modifier = Modifier.padding(top = MimirSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (mode) {
            ResumeMode.CONFIRM_ONCE -> PillButton(
                text = "继续一次".t(),
                onClick = onContinue,
                modifier = Modifier.weight(1f),
            )
            ResumeMode.PLAIN -> PillButton(
                text = "继续".t(),
                onClick = onContinue,
                modifier = Modifier.weight(1f),
            )
            ResumeMode.RECONCILE -> PillButton(
                text = "我已核对，继续".t(),
                onClick = onContinueAfterCheck,
                modifier = Modifier.weight(1f),
            )
            ResumeMode.NONE -> Text(
                text = "这类挂起不能由 Agent 继续：仅本人步骤，或存在未决写入需要先只读核对。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.weight(1f),
            )
        }
    }
    Text(
        text = when (mode) {
            ResumeMode.CONFIRM_ONCE ->
                "「继续一次」只授权刚被拦下的这一步；页面或参数变化后会重新请求确认。".t()
            ResumeMode.PLAIN ->
                "「继续」不会签发任何授权；Agent 重新观测后再决策。".t()
            ResumeMode.RECONCILE ->
                "「我已核对，继续」表示你已确认刚才的动作是否需要重放。Agent 不会重放它，只会重新观测当前页面后继续。".t()
            ResumeMode.NONE -> "核对画面后进入接管档自己操作，或放弃任务。".t()
        },
        style = MaterialTheme.typography.bodySmall,
        color = colors.bodyMuted,
        modifier = Modifier.padding(top = MimirSpacing.sm),
    )
    Row(
        modifier = Modifier.padding(top = MimirSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "查看档".t(),
            style = MaterialTheme.typography.labelLarge,
            color = colors.bodyMuted,
        )
        Text(text = " · ", style = MaterialTheme.typography.labelLarge, color = colors.muted)
        Text(
            text = "接管档".t(),
            style = MaterialTheme.typography.labelLarge,
            color = if (canEnterTakeover) colors.ink else colors.muted,
            modifier = Modifier
                .clip(RoundedCornerShape(MimirRadius.pill))
                .clickable(enabled = canEnterTakeover, onClick = onEnterTakeover)
                .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xxs),
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = "放弃任务".t(),
            style = MaterialTheme.typography.labelLarge,
            color = colors.error,
            modifier = Modifier
                .clip(RoundedCornerShape(MimirRadius.pill))
                .clickable(onClick = onAbort)
                .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xxs),
        )
    }
    Column(modifier = Modifier.padding(top = MimirSpacing.md)) {
        KeyValueRow(key = "原始输入".t(), value = task.inputText)
        KeyValueRow(key = "当前步骤".t(), value = task.currentSubGoal ?: "—")
        KeyValueRow(key = "步数".t(), value = "${task.stepCount} / ${task.maxSteps}")
        KeyValueRow(key = "挂起原因".t(), value = task.suspendReason ?: "—")
        lastStep?.let { step ->
            KeyValueRow(key = "最近动作".t(), value = actionLine(step.actionKind, step.targetText))
            KeyValueRow(key = "风险等级".t(), value = step.riskLevel?.name ?: "—", mono = true)
            KeyValueRow(key = "处置".t(), value = step.decision, mono = true)
        }
    }
}

/**
 * 功能：接管档输入白色面板（档位分段 + 主屏本地输入 + 写入副屏 + 交还 Agent）
 * 参数：localText 本地文本；onLocalTextChange 变更；onWrite 写入；writing 写入中；
 *       writeResult 上次结果；onHandBack 交还
 * 返回：无
 *
 * 虚拟屏上弹不出可见键盘；这条通道把主屏文字送进副屏焦点控件（验证码场景的唯一出路）。
 * 内容只存在内存里，写完立即清空，不进入模型上下文与审计截图。
 */
@Composable
private fun TakeoverInputPanel(
    localText: String,
    onLocalTextChange: (String) -> Unit,
    onWrite: () -> Unit,
    writing: Boolean,
    writeResult: LocalWriteResult?,
    onHandBack: () -> Unit,
) {
    val colors = LocalMimirColors.current
    SegmentControl(
        options = listOf("查看档".t(), "接管档".t()),
        selected = 1,
        onSelect = { if (it == 0) onHandBack() },
        emphasized = true,
    )
    Text(
        text = "接管档：你的触摸直接写入副屏，Agent 暂停等待。".t(),
        style = MaterialTheme.typography.bodySmall,
        color = colors.bodyMuted,
        modifier = Modifier.padding(top = MimirSpacing.sm),
    )
    Row(
        modifier = Modifier.padding(top = MimirSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(MimirRadius.input))
                .background(colors.canvasSoft)
                .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.md),
        ) {
            if (localText.isEmpty()) {
                Text(
                    text = "主屏本地输入".t(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                )
            }
            BasicTextField(
                value = localText,
                onValueChange = onLocalTextChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        PillButton(
            text = if (writing) "写入中…".t() else "写入副屏".t(),
            onClick = onWrite,
            height = MimirSpacing.buttonMd,
            enabled = localText.isNotBlank() && !writing,
        )
    }
    Row(
        modifier = Modifier.padding(top = MimirSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xs),
    ) {
        if (writeResult != null) {
            com.neptine.mimir.ui.component.StatusGlyph(
                shape = if (writeResult.ok) {
                    com.neptine.mimir.ui.component.StatusShape.DoneCircle
                } else {
                    com.neptine.mimir.ui.component.StatusShape.FailedCross
                },
                size = 12.dp,
            )
        }
        Text(
            text = writeResult?.message ?: "先在预览里点一下目标输入框；写入后自己点「验证 / 提交」".t(),
            style = MaterialTheme.typography.bodySmall,
            color = if (writeResult?.ok == false) colors.error else colors.bodyMuted,
        )
    }
    PillButton(
        text = "交还 Agent".t(),
        onClick = onHandBack,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.md),
    )
    Text(
        text = "接管输入不进入模型上下文与审计截图。".t(),
        style = MaterialTheme.typography.bodySmall,
        color = colors.muted,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/**
 * 功能：单步回放白色面板（步序/动作 + 风险条 + 证据字段 + 留存说明）
 * 参数：step 回放步；hasFrame 是否有留存帧
 * 返回：无
 */
@Composable
private fun ReplayStepPanel(step: AuditRow, hasFrame: Boolean) {
    val colors = LocalMimirColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        Text(
            text = "步 %1\$d · %2\$s".t(step.stepIndex, step.actionKind),
            style = MaterialTheme.typography.titleMedium,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        step.riskLevel?.let { RiskBars(level = it) }
    }
    Column(modifier = Modifier.padding(top = MimirSpacing.sm)) {
        KeyValueRow(key = "动作".t(), value = actionLine(step.actionKind, step.targetText))
        KeyValueRow(key = "结果".t(), value = step.outcome ?: "—", mono = true)
        KeyValueRow(key = "处置".t(), value = step.decision, mono = true)
        KeyValueRow(key = "说明".t(), value = step.reviewReason ?: "—")
        KeyValueRow(
            key = "画面留存".t(),
            value = when {
                hasFrame -> "前帧 ✓ · 后帧 ✓".t()
                step.screenshotAfter != null || step.screenshotBefore != null -> "读取失败".t()
                else -> "该步未留存截图".t()
            },
        )
    }
    if (!hasFrame) {
        Text(
            text = "无留存帧时，画面区显示“该步未留存画面”。".t(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.muted,
            modifier = Modifier.padding(top = MimirSpacing.sm),
        )
    }
}

/**
 * 功能：把画面触点换算成归一化坐标
 * 参数：size 控件尺寸；bitmapWidth/bitmapHeight 画面像素尺寸
 * 返回：归一化坐标；触点落在留白上时为 null
 *
 * 预览用 ContentScale.Fit，留白不属于副屏；落在留白上的触点直接丢弃。
 */
private fun Offset.toFraction(
    size: IntSize,
    bitmapWidth: Int,
    bitmapHeight: Int,
): Pair<Float, Float>? {
    if (size.width <= 0 || size.height <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) return null
    val scale = minOf(size.width.toFloat() / bitmapWidth, size.height.toFloat() / bitmapHeight)
    val drawnWidth = bitmapWidth * scale
    val drawnHeight = bitmapHeight * scale
    val left = (size.width - drawnWidth) / 2f
    val top = (size.height - drawnHeight) / 2f
    val x = (this.x - left) / drawnWidth
    val y = (this.y - top) / drawnHeight
    if (x !in 0f..1f || y !in 0f..1f) return null
    return x to y
}

/**
 * 功能：拼出画面状态行
 * 参数：frame 当前预览帧，可为空；state 任务状态，可为空
 * 返回：一句说明
 *
 * 实时帧率不承诺 15–30fps：PixelCopy 单帧约 150–250ms，实际受取帧耗时限制。
 */
@Composable
private fun previewLine(frame: PreviewFrame?, state: TaskState?): String = when {
    frame != null -> "副屏 #2 · 实时 · %1\$d fps".t(frame.fps)
    state == TaskState.NEED_HUMAN -> "副屏已保留，等待第一帧…".t()
    state == null -> "没有可预览的任务".t()
    else -> "任务不在挂起状态，预览暂停".t()
}

/**
 * 功能：按最近一步判定挂起任务的恢复方式
 * 参数：step 最近一步审计，可为空
 * 返回：恢复方式
 *
 * L2B 不提供继续；未决写入提供「我已核对，继续」；L2A 待确认签发一次性授权；其余挂起直接恢复。
 */
private fun resumeModeOf(step: AuditRow?): ResumeMode = when {
    step == null -> ResumeMode.NONE
    step.riskLevel == RiskLevel.L2B -> ResumeMode.NONE
    step.outcome in UNRESOLVED_OUTCOMES -> ResumeMode.RECONCILE
    step.riskLevel == RiskLevel.L2A && step.decision == DECISION_NEED_CONFIRM -> ResumeMode.CONFIRM_ONCE
    else -> ResumeMode.PLAIN
}

/**
 * 功能：拼出"动作类型 + 目标文本"一行
 * 参数：kind 动作类型；target 目标文本，可为空
 * 返回：展示用的一行文字
 */
private fun actionLine(kind: String, target: String?): String =
    listOfNotNull(kind.takeIf { it.isNotEmpty() }, target).joinToString(" ").ifEmpty { "—" }