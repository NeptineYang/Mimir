package com.neptine.mimir.ui.screen

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.core.contract.TaskState
import com.neptine.mimir.ui.component.BlackCard
import com.neptine.mimir.ui.component.ConfirmCard
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.Mascot
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.MascotSummaryCapsule
import com.neptine.mimir.ui.component.MimirComposer
import com.neptine.mimir.ui.component.MimirHairline
import com.neptine.mimir.ui.component.MimirIcons
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.SectionHeader
import com.neptine.mimir.ui.component.SegmentedProgress
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.TextActionButton
import com.neptine.mimir.ui.component.statusShapeOf
import com.neptine.mimir.ui.i18n.UiLanguageState
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.EngineFix
import com.neptine.mimir.ui.viewmodel.TaskRow
import com.neptine.mimir.ui.viewmodel.TaskViewModel
import com.neptine.mimir.ui.viewmodel.formatElapsed
import com.neptine.mimir.ui.viewmodel.formatTime
import com.neptine.mimir.ui.voice.VoiceStatus
import com.neptine.mimir.ui.voice.rememberVoiceInputController
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：任务页——一句话创建任务，同时看到进行中与本次已结束的任务
 * 参数：onOpenTakeover 打开某任务的接管页；onOpenSettings 跳到设置页配模型；
 *       onOpenPairingGuide 跳到配对引导页修复特权服务
 * 返回：无
 *
 * 第一屏是引擎状态胶囊 + 输入区；need-human 任务用黑卡置顶处置入口，
 * 执行中任务用灰卡 + 分段进度 + 副屏缩略图。空态给 sleepy 吉祥物与一句引导。
 */
@Composable
fun TaskScreen(
    onOpenTakeover: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPairingGuide: () -> Unit,
) {
    val viewModel: TaskViewModel = hiltViewModel()
    val input by viewModel.input.collectAsStateWithLifecycle()
    val engine by viewModel.status.collectAsStateWithLifecycle()
    val activeTasks by viewModel.activeTasks.collectAsStateWithLifecycle()
    val sessionTasks by viewModel.sessionTasks.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var pendingStop by remember { mutableStateOf<TaskRow?>(null) }

    // 从设置页回来时重新读一遍权限与模型配置，避免顶部状态停在旧结论
    LaunchedEffect(Unit) { viewModel.refreshStatus() }

    // 切语言后重算引擎状态文案（ViewModel 里的字符串不会随重组自动更新）
    LaunchedEffect(UiLanguageState.current) { viewModel.refreshStatus() }

    // 用户可能在系统设置里刚开完无障碍/授权，回到前台要立刻反映出来
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshStatus() }

    // 按下麦克风时的已有文本；识别结果接在它后面，避免覆盖用户已经打好的内容。
    var draftBeforeVoice by remember { mutableStateOf("") }

    // 输入框自己持有 TextFieldValue：语音回填与发送后清空都是外部写入，
    // 必须由这里把光标挪到句尾，否则新字会从句子中间插进去。
    var composer by remember { mutableStateOf(TextFieldValue("")) }
    LaunchedEffect(input) {
        if (input != composer.text) {
            composer = TextFieldValue(input, selection = TextRange(input.length))
        }
    }
    // 造一个和当前输入框同步的引用，供 pointerInput 里的手势块读取最新值。
    val latestInput = rememberUpdatedState(composer.text)

    val voice = rememberVoiceInputController(
        onText = { text -> viewModel.onInputChange(draftBeforeVoice + text) },
        onPartial = { text -> viewModel.onInputChange(draftBeforeVoice + text) },
    )

    // 模型首次加载约 4 秒。页面一出现就在后台加载，把「按下 → 出字」的等待压到只剩录音与解码。
    LaunchedEffect(Unit) { voice.warmUp() }

    // 授权结果只决定下一次按下能否收音；这里不自动开始录音，避免用户没按住就开麦。
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MimirSpacing.page),
    ) {
        MimirPageHeader(title = "任务".t())

        // 特权服务与模型缺项都要换页面才能解决：前者进配对引导（取码、输码、启动都在那里），
        // 后者进设置页；无障碍未开启就地跳系统设置。
        val fixEngine = {
            when (engine.fix) {
                EngineFix.MODEL -> onOpenSettings()
                EngineFix.PRIVILEGE -> onOpenPairingGuide()
                else -> viewModel.fixEngine()
            }
        }
        val tasks = activeTasks
        if (engine.online) {
            val expression = when {
                tasks?.any { it.state == TaskState.EXECUTING } == true -> MascotExpression.Working
                tasks?.any { it.state == TaskState.PLANNING || it.state == TaskState.CREATED } == true ->
                    MascotExpression.Thinking
                else -> MascotExpression.Idle
            }
            MascotSummaryCapsule(
                expression = expression,
                title = if (!tasks.isNullOrEmpty()) "Mimir 正在工作".t() else "Mimir 在线".t(),
                subtitle = engine.detail,
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xs),
                    ) {
                        Text(
                            text = "在线".t(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.bodyMuted,
                        )
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors.ink))
                    }
                },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MimirRadius.md))
                    .background(colors.redWash)
                    .padding(MimirSpacing.lg),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
                ) {
                    Mascot(expression = MascotExpression.Failed, size = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "引擎离线".t(),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.error,
                        )
                        Text(
                            text = engine.detail,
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
                    PillButton(
                        text = "去修复".t(),
                        onClick = fixEngine,
                        kind = PillKind.Primary,
                        height = MimirSpacing.buttonSm,
                    )
                    TextActionButton(text = "查看原因".t(), onClick = onOpenSettings)
                }
            }
        }

        Spacer(modifier = Modifier.height(MimirSpacing.lg))

        MimirComposer(
            value = composer,
            onValueChange = {
                composer = it
                viewModel.onInputChange(it.text)
            },
            placeholder = "交代一件事，例如：\n“每晚 9 点帮我在 Keep 打卡”".t(),
            trailing = {
                VoiceButton(
                    listening = voice.status == VoiceStatus.LISTENING,
                    modifier = Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                if (voice.hasPermission()) {
                                    draftBeforeVoice = latestInput.value
                                    voice.start()
                                    tryAwaitRelease()
                                    voice.stop()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                        )
                    },
                )
                Spacer(modifier = Modifier.size(MimirSpacing.sm))
                SendButton(
                    enabled = composer.text.isNotBlank(),
                    onClick = {
                        // 收尾是幂等的：没在收音时调用不会有副作用
                        voice.stop()
                        // 发送后收起键盘并释放焦点：下面的"进行中"列表要立刻可见
                        keyboard?.hide()
                        focusManager.clearFocus()
                        viewModel.send()
                    },
                )
            },
        )

        VoiceHint(status = voice.status, message = voice.message)

        if (tasks != null && tasks.isNotEmpty()) {
            SectionHeader(title = "进行中 · %1\$d".t(tasks.size))
            Column(verticalArrangement = Arrangement.spacedBy(MimirSpacing.md)) {
                tasks.forEach { row ->
                    ActiveTaskCard(
                        row = row,
                        onTakeover = onOpenTakeover,
                        onForceStop = { pendingStop = it },
                    )
                }
            }
        } else {
            EmptyState(
                title = "没有进行中的任务".t(),
                hint = "写一句话或按住麦克风。Mimir 会在副屏上去做，\n不占用你的主屏。".t(),
                mascot = MascotExpression.Sleepy,
            )
        }

        // 本次运行：进程启动后已结束的任务。历史页是长期账本，
        // 这里只回答"这次打开应用到现在做了什么"，重启即清空。
        val session = sessionTasks
        if (session != null && session.isNotEmpty()) {
            SectionHeader(title = "本次已结束 · %1\$d".t(session.size))
            session.forEach { row -> SessionTaskRow(row) }
        }

        Spacer(modifier = Modifier.height(MimirSpacing.huge))
    }

    pendingStop?.let { row ->
        ConfirmCard(
            title = if (row.state == TaskState.CREATED) "取消这条任务？".t() else "打断「%1\$s」？".t(row.inputText),
            body = if (row.state == TaskState.CREATED) {
                "还在排队，尚未开始执行。取消后它会以「已放弃」进入历史页。".t()
            } else {
                "当前在第 %1\$d/%2\$d 步。已发送的操作不会撤回；打断后任务以「已放弃」进入历史页。".t(
                    row.stepCount,
                    row.maxSteps,
                )
            },
            onDismiss = { pendingStop = null },
        ) {
            PillButton(
                text = if (row.state == TaskState.CREATED) "取消任务".t() else "取消整个任务".t(),
                onClick = {
                    viewModel.forceStop(row.taskId)
                    pendingStop = null
                },
                kind = PillKind.Danger,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(MimirSpacing.sm))
            PillButton(
                text = "返回".t(),
                onClick = { pendingStop = null },
                kind = PillKind.Ghost,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 功能：渲染一条"本次已结束"的任务行（形状图形 + 原话 + 时间 + 摘要）
 * 参数：row 任务展示模型
 * 返回：无
 */
@Composable
private fun SessionTaskRow(row: TaskRow) {
    val colors = LocalMimirColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            StatusGlyph(
                shape = row.state?.let { statusShapeOf(it) } ?: StatusShape.CancelSquare,
                size = 14.dp,
            )
            Text(
                text = row.inputText,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatTime(row.finishedAt ?: row.createdAt),
                style = MaterialTheme.typography.labelMedium,
                color = colors.muted,
            )
        }
        (row.summary ?: row.suspendReason)?.takeIf { it.isNotBlank() }?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (row.state == TaskState.FAILED) colors.error else colors.bodyMuted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = MimirSpacing.xxs, start = 22.dp),
            )
        }
        MimirHairline(modifier = Modifier.padding(top = MimirSpacing.md))
    }
}

/**
 * 功能：渲染一条进行中任务卡（need-human 黑卡 / 执行中灰卡）
 * 参数：row 任务展示模型；onTakeover 打开接管页；onForceStop 请求打断
 * 返回：无
 *
 * 黑卡一屏最多一张由列表顺序保证（statePriority 把 NEED_HUMAN 排最前）。
 * 灰卡回答三个问题：跑到哪一步、卡在哪、还能不能立刻停下。
 */
@Composable
private fun ActiveTaskCard(
    row: TaskRow,
    onTakeover: (String) -> Unit,
    onForceStop: (TaskRow) -> Unit,
) {
    val colors = LocalMimirColors.current
    val state = row.state
    val elapsed = rememberElapsed(row.createdAt, row.finishedAt)

    if (state == TaskState.NEED_HUMAN) {
        BlackCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                StatusGlyph(shape = StatusShape.NeedTriangle, size = 12.dp, onDark = true)
                Text(
                    text = "需要你".t(),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onDark,
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "步 %1\$d/%2\$d".t(row.stepCount, row.maxSteps),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
            }
            Text(
                text = row.inputText,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onDark,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
            row.suspendReason?.takeIf { it.isNotBlank() }?.let { reason ->
                Text(
                    text = reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = MimirSpacing.xxs),
                )
            }
            Row(
                modifier = Modifier.padding(top = MimirSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
            ) {
                PillButton(
                    text = "进入接管".t(),
                    onClick = { onTakeover(row.taskId) },
                    kind = PillKind.White,
                    height = MimirSpacing.buttonSm,
                )
                Text(
                    text = "取消任务".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable { onForceStop(row) }
                        .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xs),
                )
                Spacer(modifier = Modifier.weight(1f))
                Mascot(expression = MascotExpression.NeedHuman, size = 40.dp)
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
            .padding(MimirSpacing.lg),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md)) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                ) {
                    StatusGlyph(
                        shape = state?.let { statusShapeOf(it) } ?: StatusShape.RunningPie,
                        size = 14.dp,
                    )
                    Text(
                        text = stateLabel(state),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.ink,
                    )
                }
                Text(
                    text = row.inputText,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = MimirSpacing.xs),
                )
                SegmentedProgress(
                    progress = if (row.maxSteps <= 0) 0f else row.stepCount.toFloat() / row.maxSteps,
                    modifier = Modifier.padding(top = MimirSpacing.md),
                )
                Row(
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "%1\$d/%2\$d 步 · %3\$d 次调用 · %4\$s".t(
                            row.stepCount,
                            row.maxSteps,
                            row.budgetModelCalls,
                            formatElapsed(elapsed),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bodyMuted,
                        modifier = Modifier.weight(1f),
                    )
                    if (state == TaskState.EXECUTING) {
                        Text(
                            text = "查看".t(),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.ink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(MimirRadius.pill))
                                .clickable { onTakeover(row.taskId) }
                                .padding(horizontal = MimirSpacing.xs),
                        )
                        Text(text = " · ", style = MaterialTheme.typography.labelLarge, color = colors.muted)
                    }
                    Text(
                        text = if (state == TaskState.CREATED) "取消".t() else "打断".t(),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.ink,
                        modifier = Modifier
                            .clip(RoundedCornerShape(MimirRadius.pill))
                            .clickable { onForceStop(row) }
                            .padding(horizontal = MimirSpacing.xs),
                    )
                }
            }
            // 最近一步的画面：文字说不清"它现在停在哪一页"，缩略图可以。
            row.thumb?.let { thumb ->
                Image(
                    bitmap = thumb,
                    contentDescription = "当前页面".t(),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(50.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(MimirRadius.sm))
                        .background(colors.pressed),
                )
            }
        }
    }
}

/**
 * 功能：把任务状态翻成卡头短标签
 * 参数：state 任务状态，可为空
 * 返回：面向用户的短标签
 */
@Composable
private fun stateLabel(state: TaskState?): String = when (state) {
    TaskState.CREATED -> "排队中".t()
    TaskState.PLANNING -> "规划中".t()
    TaskState.EXECUTING -> "执行中".t()
    TaskState.RECONCILING -> "核对中".t()
    TaskState.VERIFYING -> "核验中".t()
    TaskState.NEED_HUMAN -> "需要你".t()
    else -> state?.name ?: "—"
}

/**
 * 功能：按秒刷新的已用时长
 * 参数：startedAt 任务创建时间；finishedAt 结束时间（未结束为 null）
 * 返回：已用毫秒数
 *
 * 只在未结束时每秒刷新；终态任务用结束时间算一次就够。
 */
@Composable
private fun rememberElapsed(startedAt: Long, finishedAt: Long?): Long {
    var now by remember(startedAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt, finishedAt) {
        if (finishedAt != null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    return ((finishedAt ?: now) - startedAt).coerceAtLeast(0)
}

/**
 * 功能：渲染麦克风按钮（按住说话，交互保持不变）
 * 参数：listening 是否正在收音；modifier 修饰符（含手势处理）
 * 返回：无
 *
 * 收音时黑底白图标反色，给出"正在听"的即时反馈。
 */
@Composable
private fun VoiceButton(
    listening: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMimirColors.current
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (listening) colors.primary else colors.canvas),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MimirIcons.Mic,
            contentDescription = "按住说话".t(),
            tint = if (listening) colors.onDark else colors.ink,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 功能：渲染发送按钮（黑圆 + 向上箭头）
 * 参数：enabled 是否有内容可发；onClick 点击回调
 * 返回：无
 */
@Composable
private fun SendButton(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (enabled) colors.primary else colors.pressed)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = MimirIcons.ArrowUp,
            contentDescription = "发送".t(),
            tint = if (enabled) colors.onDark else colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * 功能：渲染语音输入的当前状态行（吉祥物 + 状态名 + 一句说明）
 * 参数：status 当前语音状态；message 错误或权限提示
 * 返回：无
 *
 * 只在"正在听 / 准备 / 识别 / 出问题"时出现，平时不占版面。
 * 交互仍是按住说话：说明文案写"松开结束"，不写成点按开关。
 */
@Composable
private fun VoiceHint(
    status: VoiceStatus,
    message: String?,
) {
    val colors = LocalMimirColors.current
    val (title, sub, isError) = when {
        message != null -> Triple("出错".t(), message, true)
        status == VoiceStatus.PREPARING -> Triple("准备".t(), "正在加载端侧模型".t(), false)
        status == VoiceStatus.LISTENING -> Triple("收音".t(), "实时出字，松开结束".t(), false)
        status == VoiceStatus.RECOGNIZING -> Triple("识别".t(), "端侧识别，音频不上传".t(), false)
        else -> return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        Mascot(
            expression = if (isError) MascotExpression.Failed else MascotExpression.Listening,
            size = 36.dp,
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isError) colors.error else colors.ink,
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        }
    }
}