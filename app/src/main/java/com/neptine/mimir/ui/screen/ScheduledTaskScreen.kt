package com.neptine.mimir.ui.screen

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.core.contract.ScheduleRepeat
import com.neptine.mimir.ui.component.BannerKind
import com.neptine.mimir.ui.component.BlackCard
import com.neptine.mimir.ui.component.ConfirmCard
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.MimirBanner
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.MimirSheet
import com.neptine.mimir.ui.component.MimirSwitch
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.SheetField
import com.neptine.mimir.ui.component.SheetLabel
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.theme.hairlineWidth
import com.neptine.mimir.ui.viewmodel.ScheduledTaskDraft
import com.neptine.mimir.ui.viewmodel.ScheduledTaskRow
import com.neptine.mimir.ui.viewmodel.ScheduledTaskUiState
import com.neptine.mimir.ui.viewmodel.ScheduledTaskViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：定时任务页——可靠的时间开关：大时间卡 + 启停 + 预设授权标记
 * 参数：无
 * 返回：无
 *
 * 到点执行会点亮屏幕但保持锁屏；任务内容不在锁屏上显示。
 * 精确闹钟未开启时黑 banner 置顶，因为它是"准时"的前提。
 */
@Composable
fun ScheduledTaskScreen() {
    val viewModel: ScheduledTaskViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val exactAlarmAllowed = remember {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() != false
    }
    var pendingDelete by remember { mutableStateOf<ScheduledTaskRow?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = MimirSpacing.page),
    ) {
        MimirPageHeader(title = "定时".t())

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            if (!exactAlarmAllowed) {
                BlackCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                    ) {
                        StatusGlyph(shape = StatusShape.NeedTriangle, size = 12.dp, onDark = true)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "未开启精确闹钟".t(),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onDark,
                            )
                            Text(
                                text = "否则任务可能延迟几分钟才执行".t(),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.muted,
                            )
                        }
                        Text(
                            text = "去开启".t(),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onDark,
                            modifier = Modifier
                                .clip(RoundedCornerShape(MimirRadius.pill))
                                .clickable {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                Uri.parse("package:${context.packageName}"),
                                            ),
                                        )
                                    }
                                }
                                .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xs),
                        )
                    }
                }
            }

            Notice(state = state, onDismiss = viewModel::dismissNotice)

            val tasks = state.tasks
            if (tasks != null && tasks.isEmpty()) {
                EmptyState(
                    title = "还没有定时任务".t(),
                    hint = "例如每天早上 8:30 打开 B 站看关注更新。定时任务与手动任务走同一条执行链路，结果照常进历史与审计。".t(),
                    mascot = MascotExpression.Sleepy,
                    mascotSize = 72.dp,
                )
            }
            tasks.orEmpty().forEach { row ->
                ScheduledTaskCard(
                    row = row,
                    onEdit = { viewModel.startEdit(row.id) },
                    onToggle = { viewModel.toggle(row.id) },
                )
            }

            Text(
                text = "标签说明：需要确认的操作到时“自动执行”或“挂起等你”。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Spacer(modifier = Modifier.height(MimirSpacing.lg))
        }

        PillButton(
            text = "新建定时任务".t(),
            onClick = viewModel::startCreate,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MimirSpacing.md, bottom = MimirSpacing.lg),
        )
    }

    pendingDelete?.let { row ->
        ConfirmCard(
            title = "删除这条定时任务？".t(),
            body = "「%1\$s」将不再自动执行；已经产生的历史任务不受影响。".t(row.title),
            onDismiss = { pendingDelete = null },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                PillButton(
                    text = "取消".t(),
                    onClick = { pendingDelete = null },
                    kind = PillKind.Secondary,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "删除".t(),
                    onClick = {
                        viewModel.delete(row.id)
                        pendingDelete = null
                    },
                    kind = PillKind.Danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    state.draft?.let { draft ->
        ScheduledTaskEditorSheet(
            draft = draft,
            error = state.error,
            onChange = viewModel::updateDraft,
            onSave = viewModel::saveDraft,
            onCancel = viewModel::cancelDraft,
            onDelete = draft.id?.let { id ->
                {
                    // 破坏性操作统一走二次确认：先关 Sheet，再弹确认卡
                    state.tasks?.firstOrNull { it.id == id }?.let { pendingDelete = it }
                    viewModel.cancelDraft()
                }
            },
        )
    }
}

/**
 * 功能：渲染一条定时任务卡（大时间 + 开关 + 标题/重复 + 原话 + 上次状态 + 授权 chip）
 * 参数：row 列表项；onEdit 编辑；onToggle 启停
 * 返回：无
 *
 * 停用卡整体降灰：时间、标题与状态都退到 muted，一眼能分出"不会跑"的那条。
 */
@Composable
private fun ScheduledTaskCard(
    row: ScheduledTaskRow,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val ink = if (row.enabled) colors.ink else colors.muted
    val sub = if (row.enabled) colors.bodyMuted else colors.muted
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
                text = row.timeText,
                style = MaterialTheme.typography.displayMedium,
                color = ink,
            )
            Spacer(modifier = Modifier.weight(1f))
            MimirSwitch(checked = row.enabled, onCheckedChange = { onToggle() })
        }
        Text(
            text = "%1\$s · %2\$s".t(row.title, row.repeatText),
            style = MaterialTheme.typography.titleMedium,
            color = ink,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        Text(
            text = "“%1\$s”".t(row.inputText),
            style = MaterialTheme.typography.bodySmall,
            color = sub,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        Row(
            modifier = Modifier.padding(top = MimirSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            when {
                !row.enabled -> Text(
                    text = "尚未执行".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
                row.lastState == null -> Text(
                    text = "尚未执行".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = sub,
                )
                row.lastState == "DONE" || row.lastState == "DONE_READBACK" ||
                    row.lastState == "VERIFIED_BY_HUMAN" -> {
                    StatusGlyph(shape = StatusShape.DoneCircle, size = 12.dp)
                    Text(
                        text = "上次 %1\$s 完成".t(row.lastState),
                        style = MaterialTheme.typography.bodySmall,
                        color = sub,
                    )
                }
                else -> {
                    StatusGlyph(shape = StatusShape.NeedTriangle, size = 12.dp)
                    Text(
                        text = "上次挂起：%1\$s".t(row.lastState),
                        style = MaterialTheme.typography.bodySmall,
                        color = sub,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (row.allowL2a) {
                Text(
                    text = "自动执行".t(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onDark,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .background(colors.primary)
                        .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.xxs),
                )
            } else {
                Text(
                    text = "到时挂起".t(),
                    style = MaterialTheme.typography.labelSmall,
                    color = sub,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .border(hairlineWidth(), colors.pressed, RoundedCornerShape(MimirRadius.pill))
                        .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.xxs),
                )
            }
        }
    }
}

/**
 * 功能：定时任务编辑底部 Sheet（标题/内容/时分大盒/重复 chips/星期圆选/确认操作 radio 卡）
 * 参数：draft 草稿；error 错误；onChange 字段变更；onSave 保存；onCancel 取消；onDelete 删除
 * 返回：无
 */
@Composable
private fun ScheduledTaskEditorSheet(
    draft: ScheduledTaskDraft,
    error: String?,
    onChange: (ScheduledTaskDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val colors = LocalMimirColors.current
    MimirSheet(onDismiss = onCancel) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (draft.id == null) "新建定时任务".t() else "编辑定时任务".t(),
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
            SheetField(
                label = "标题".t(),
                value = draft.title,
                onValueChange = { onChange(draft.copy(title = it)) },
                placeholder = "早间看关注更新".t(),
                singleLine = true,
            )
            SheetField(
                label = "任务内容".t(),
                value = draft.inputText,
                onValueChange = { onChange(draft.copy(inputText = it)) },
                placeholder = "打开 B 站看关注更新".t(),
            )
            Column {
                SheetLabel(text = "时间".t())
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                ) {
                    TimeBox(
                        value = draft.hourText,
                        onValueChange = { onChange(draft.copy(hourText = it)) },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = ":",
                        style = MaterialTheme.typography.displayMedium,
                        color = colors.ink,
                    )
                    TimeBox(
                        value = draft.minuteText,
                        onValueChange = { onChange(draft.copy(minuteText = it)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Column {
                SheetLabel(text = "重复".t())
                Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                    ScheduleRepeat.entries.forEach { repeat ->
                        PillButton(
                            text = repeat.label(),
                            onClick = { onChange(draft.copy(repeat = repeat)) },
                            kind = if (draft.repeat == repeat) PillKind.Primary else PillKind.Secondary,
                            height = MimirSpacing.buttonSm,
                        )
                    }
                }
            }
            if (draft.repeat == ScheduleRepeat.WEEKLY) {
                Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xs)) {
                    (1..7).forEach { day ->
                        val selected = day in draft.days
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (selected) colors.primary else colors.canvasSoft)
                                .clickable {
                                    val next = if (selected) draft.days - day else draft.days + day
                                    onChange(draft.copy(days = next))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dayName(day),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.onDark else colors.ink,
                            )
                        }
                    }
                }
            }
            Column {
                SheetLabel(text = "需要确认的操作".t())
                Column(verticalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                    ConfirmOptionCard(
                        title = "到时挂起".t(),
                        subtitle = "等你在通知或接管页确认".t(),
                        selected = !draft.allowL2a,
                        onClick = { onChange(draft.copy(allowL2a = false)) },
                    )
                    ConfirmOptionCard(
                        title = "自动执行".t(),
                        subtitle = "预设授权，到时直接执行".t(),
                        selected = draft.allowL2a,
                        onClick = { onChange(draft.copy(allowL2a = true)) },
                    )
                }
                Text(
                    text = if (draft.allowL2a) {
                        "到点后发送消息、加购等 L2A 操作会自动批准；支付、验证码、人脸仍会阻断。".t()
                    } else {
                        "到点后遇到需要确认的操作会挂起并通知你，任务不会继续。".t()
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            }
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
 * 功能：渲染时/分大数字输入盒（灰底圆角 8、居中展示字号、数字键盘）
 * 参数：value 当前文本；onValueChange 变更回调；modifier 修饰符
 * 返回：无
 */
@Composable
private fun TimeBox(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalMimirColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(MimirRadius.input))
            .background(colors.canvasSoft)
            .padding(vertical = MimirSpacing.md),
        contentAlignment = Alignment.Center,
    ) {
        BasicTextField(
            value = value,
            onValueChange = { if (it.length <= 2) onValueChange(it) },
            textStyle = MaterialTheme.typography.displayMedium.copy(
                color = colors.ink,
                textAlign = TextAlign.Center,
            ),
            cursorBrush = SolidColor(colors.ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 功能：渲染"需要确认的操作"单选卡（描边选中 + 圆点 radio + 标题/说明）
 * 参数：title 标题；subtitle 说明；selected 是否选中；onClick 选择回调
 * 返回：无
 */
@Composable
private fun ConfirmOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MimirRadius.banner))
            .border(
                width = if (selected) 2.dp else hairlineWidth(),
                color = if (selected) colors.primary else colors.pressed,
                shape = RoundedCornerShape(MimirRadius.banner),
            )
            .clickable(onClick = onClick)
            .padding(MimirSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .border(2.dp, if (selected) colors.primary else colors.muted, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
            }
        }
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.ink,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        }
    }
}

/**
 * 功能：渲染提示条
 * 参数：state 页面状态；onDismiss 关闭
 * 返回：无
 */
@Composable
private fun Notice(state: ScheduledTaskUiState, onDismiss: () -> Unit) {
    val text = state.error ?: state.message ?: return
    MimirBanner(
        kind = if (state.error != null) BannerKind.Error else BannerKind.Success,
        text = text,
        actionLabel = "关闭".t(),
        onAction = onDismiss,
    )
}

/**
 * 功能：重复方式的中文标签
 * 参数：无（扩展函数）
 * 返回：短标签
 */
@Composable
private fun ScheduleRepeat.label(): String = when (this) {
    ScheduleRepeat.ONCE -> "一次".t()
    ScheduleRepeat.DAILY -> "每天".t()
    ScheduleRepeat.WEEKLY -> "每周".t()
}

/**
 * 功能：星期序号转中文
 * 参数：day 1–7
 * 返回：单字星期名
 */
@Composable
private fun dayName(day: Int): String = when (day) {
    1 -> "一".t()
    2 -> "二".t()
    3 -> "三".t()
    4 -> "四".t()
    5 -> "五".t()
    6 -> "六".t()
    else -> "日".t()
}