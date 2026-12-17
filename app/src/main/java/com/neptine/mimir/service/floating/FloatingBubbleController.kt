package com.neptine.mimir.service.floating

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.neptine.mimir.MainActivity
import com.neptine.mimir.agent.TaskLauncher
import com.neptine.mimir.core.contract.TaskState
import com.neptine.mimir.data.db.dao.TaskDao
import com.neptine.mimir.data.db.entity.TaskEntity
import com.neptine.mimir.ui.i18n.tStatic
import com.neptine.mimir.ui.voice.VoiceInputController
import com.neptine.mimir.ui.voice.VoiceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 悬浮球交互控制器。
 *
 * 状态机：空闲按住说话 → 松开识别 → 预览（单击发送 / 按住重新识别 / 点预览文字改字）；
 * 任意状态双击悬浮球丢弃预览并打开 Mimir，单击发送会延迟双击时间窗确认。
 * 复用 [VoiceInputController] 的端侧 ASR 与 [TaskLauncher] 的任务入口，
 * 表情按「语音模式 > 短暂完成/失败 > 活跃任务状态」的优先级切换。
 */
internal class FloatingBubbleController(
    private val service: AccessibilityService,
    private val taskLauncher: TaskLauncher,
    private val taskDao: TaskDao,
    private val wakeMainInputFocus: suspend () -> Unit,
) {

    /** 悬浮球交互模式。 */
    private enum class Mode {
        /** 空闲：按住即开始收音。 */
        IDLE,

        /** 正在收音（含模型加载准备）。 */
        LISTENING,

        /** 已松开，等待端侧识别出最终文本。 */
        RECOGNIZING,

        /** 预览态：单击发送，按住重新识别。 */
        PREVIEW,

        /** 预览态按住但尚未松开：已开始重新收音，抬指后按按压时长判定发送或重新识别。 */
        PREVIEW_HOLD,

        /** 双击候选：上一次快速单击后再次按下，等待确认是双击、按住还是拖动。 */
        TAP_PENDING,
    }

    private val overlay = FloatingBubbleOverlay(service)
    private val voice = VoiceInputController(service)
    private val touchSlop = ViewConfiguration.get(service).scaledTouchSlop.toFloat()
    private val handler = Handler(Looper.getMainLooper())
    private val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()

    private var scope: CoroutineScope? = null
    private var attached = false
    private var mode = Mode.IDLE
    private var dragging = false
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragResidualX = 0f
    private var dragResidualY = 0f
    private var downAt = 0L
    private var previewText = ""
    private var baseExpression = BubbleExpression.Idle
    private var transientExpression: BubbleExpression? = null
    private var transientJob: Job? = null
    private var previousActiveIds: Set<String>? = null

    /** 上一次快速单击抬起的时间；用于双击判定。 */
    private var lastQuickTapUpAt = 0L

    /** 预览态单击后延迟发送的定时任务（等待双击确认）。 */
    private var pendingSendRunnable: Runnable? = null

    /** 双击候选态按住到阈值后启动语音的定时任务。 */
    private var pendingHoldRunnable: Runnable? = null

    /** 当前 TAP_PENDING 是否来自预览态（用于回退到 PREVIEW 与表情选择）。 */
    private var tapPendingFromPreview = false

    /** 当前 RECOGNIZING 是否为预览态按住重新识别（失败时据此保留原预览）。 */
    private var reRecognizingFromPreview = false

    init {
        overlay.setTouchListener(View.OnTouchListener { _, event -> onTouch(event) })
        overlay.onPreviewTap = { onPreviewTapped() }
        overlay.onEditTextChanged = { text ->
            if (attached && mode == Mode.PREVIEW) previewText = text
        }
        overlay.onEditCommitted = { text -> onPreviewEditCommitted(text) }
        overlay.onRequestInputFocus = {
            // 保留副屏占用系统输入焦点时，主屏改字窗拿不到键盘；借特权通道把焦点拉回主屏
            if (attached) scope?.launch { runCatching { wakeMainInputFocus() } }
        }
        voice.onText = { text -> onVoiceText(text) }
        voice.onState = { status, message -> onVoiceState(status, message) }
    }

    /**
     * 功能：挂载悬浮球并开始监听任务状态（幂等）
     * 参数：无
     * 返回：无
     */
    fun attach() {
        if (attached) return
        attached = true
        overlay.attach()
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = newScope
        newScope.launch {
            runCatching { observeTasks() }
                .onFailure { if (it !is CancellationException) Log.w(TAG, "悬浮球任务状态监听失败", it) }
        }
        if (voice.hasPermission()) voice.warmUp()
        applyExpression()
    }

    /**
     * 功能：卸载悬浮球，取消语音、任务监听并移除窗口
     * 参数：无
     * 返回：无
     */
    fun detach() {
        if (!attached) return
        attached = false
        scope?.cancel()
        scope = null
        transientJob?.cancel()
        transientJob = null
        transientExpression = null
        previousActiveIds = null
        cancelPendingTimers()
        lastQuickTapUpAt = 0L
        tapPendingFromPreview = false
        reRecognizingFromPreview = false
        mode = Mode.IDLE
        dragging = false
        previewText = ""
        voice.release()
        overlay.detach()
    }

    /**
     * 功能：屏幕配置变化时重新夹紧悬浮球与预览窗
     * 参数：无
     * 返回：无
     */
    fun onConfigurationChanged() {
        if (attached) overlay.onConfigurationChanged()
    }

    /**
     * 功能：处理悬浮球触摸事件（按住说话、单击发送、按住重识别、拖动）
     * 参数：event 触摸事件
     * 返回：恒为 true（事件由悬浮球消费，不传给下方应用）
     */
    private fun onTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onTouchDown(event)
            MotionEvent.ACTION_MOVE -> onTouchMove(event)
            MotionEvent.ACTION_UP -> onTouchUp()
            MotionEvent.ACTION_CANCEL -> onTouchCancel()
        }
        return true
    }

    /**
     * 功能：手指按下时记录起点，按当前模式分派空闲/预览按压或双击候选
     * 参数：event 按下事件
     * 返回：无
     */
    private fun onTouchDown(event: MotionEvent) {
        downRawX = event.rawX
        downRawY = event.rawY
        lastRawX = event.rawX
        lastRawY = event.rawY
        dragResidualX = 0f
        dragResidualY = 0f
        downAt = SystemClock.elapsedRealtime()
        dragging = false
        when (mode) {
            Mode.IDLE -> onIdleDown()
            Mode.PREVIEW -> onPreviewDown()
            Mode.LISTENING, Mode.RECOGNIZING, Mode.PREVIEW_HOLD, Mode.TAP_PENDING -> Unit
        }
    }

    /**
     * 功能：空闲态按下：若在双击窗口内则进入双击候选，否则立刻开始收音
     * 参数：无
     * 返回：无
     */
    private fun onIdleDown() {
        val now = SystemClock.elapsedRealtime()
        if (lastQuickTapUpAt > 0L && now - lastQuickTapUpAt <= doubleTapTimeout) {
            lastQuickTapUpAt = 0L
            cancelPendingSend()
            tapPendingFromPreview = false
            mode = Mode.TAP_PENDING
            schedulePendingHold()
            applyExpression()
        } else {
            lastQuickTapUpAt = 0L
            startVoiceFromIdle()
        }
    }

    /**
     * 功能：预览态按下：若在双击窗口内则进入双击候选，否则开始按住候选（单击发送/按住重识别）
     * 参数：无
     * 返回：无
     */
    private fun onPreviewDown() {
        if (overlay.isEditing()) {
            // 正在改字时按球：先收回编辑内容并回到预览，结束本次触摸
            // （不进入按住/单击判定，避免单点悬浮球就把任务发出去）。
            // 这一下同时记为快速单击：短时间内再点一下仍按双击处理（丢弃预览并打开 Mimir），
            // 不会把第二次点击当成预览态单击而延迟发送任务。
            onPreviewEditCommitted(overlay.stopEditing())
            if (mode == Mode.PREVIEW) lastQuickTapUpAt = SystemClock.elapsedRealtime()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastQuickTapUpAt > 0L && now - lastQuickTapUpAt <= doubleTapTimeout) {
            cancelPendingSend()
            lastQuickTapUpAt = 0L
            tapPendingFromPreview = true
            mode = Mode.TAP_PENDING
            schedulePendingHold()
            applyExpression()
            return
        }
        cancelPendingSend()
        lastQuickTapUpAt = 0L
        beginPreviewHold()
    }

    /**
     * 功能：空闲态按下时立刻开始收音
     * 参数：无
     * 返回：无
     */
    private fun startVoiceFromIdle() {
        overlay.hidePreview()
        reRecognizingFromPreview = false
        mode = Mode.LISTENING
        voice.start()
        if (mode == Mode.LISTENING &&
            voice.status != VoiceStatus.PREPARING &&
            voice.status != VoiceStatus.LISTENING
        ) {
            // 上一轮录音线程还没收尾时 start() 会直接返回，避免卡在“识别中”
            mode = Mode.IDLE
            showTransientHint("正在处理上一次语音，请稍候".tStatic(), failed = false)
        }
        applyExpression()
    }

    /**
     * 功能：预览态按住候选：开始收音，抬指后按按压时长区分单击发送与按住重新识别
     * 参数：无
     * 返回：无
     */
    private fun beginPreviewHold() {
        reRecognizingFromPreview = false
        mode = Mode.PREVIEW_HOLD
        if (voice.hasPermission()) {
            voice.start()
            if (mode == Mode.PREVIEW_HOLD &&
                voice.status != VoiceStatus.PREPARING &&
                voice.status != VoiceStatus.LISTENING
            ) {
                // 上一轮语音线程还在收尾：退回预览，保留原文本
                mode = Mode.PREVIEW
            }
        }
        applyExpression()
    }

    /**
     * 功能：为双击候选态安排定时任务：按住超过阈值则转为收音
     * 参数：无
     * 返回：无
     */
    private fun schedulePendingHold() {
        cancelPendingHold()
        val downStamp = downAt
        val fromPreview = tapPendingFromPreview
        val runnable = Runnable {
            pendingHoldRunnable = null
            if (!attached || mode != Mode.TAP_PENDING || dragging || downAt != downStamp) return@Runnable
            if (fromPreview) {
                beginPreviewHold()
            } else {
                startVoiceFromIdle()
            }
        }
        pendingHoldRunnable = runnable
        handler.postDelayed(runnable, HOLD_SEND_MS)
    }

    /**
     * 功能：取消尚未触发的双击候选按住任务
     * 参数：无
     * 返回：无
     */
    private fun cancelPendingHold() {
        pendingHoldRunnable?.let { handler.removeCallbacks(it) }
        pendingHoldRunnable = null
    }

    /**
     * 功能：取消尚未触发的预览延迟发送与双击候选按住任务
     * 参数：无
     * 返回：无
     */
    private fun cancelPendingTimers() {
        cancelPendingSend()
        cancelPendingHold()
    }

    /**
     * 功能：安排预览态单击后的延迟发送（等待双击时间窗过去）
     * 参数：无
     * 返回：无
     */
    private fun schedulePendingSend() {
        cancelPendingSend()
        val tappedAt = lastQuickTapUpAt
        val runnable = Runnable {
            pendingSendRunnable = null
            if (attached && mode == Mode.PREVIEW && lastQuickTapUpAt == tappedAt) {
                sendPreview()
            }
        }
        pendingSendRunnable = runnable
        handler.postDelayed(runnable, doubleTapTimeout)
    }

    /**
     * 功能：取消尚未触发的预览延迟发送
     * 参数：无
     * 返回：无
     */
    private fun cancelPendingSend() {
        pendingSendRunnable?.let { handler.removeCallbacks(it) }
        pendingSendRunnable = null
    }

    /**
     * 功能：手指移动超过阈值进入拖动；拖动中持续更新悬浮球位置
     * 参数：event 移动事件
     * 返回：无
     */
    private fun onTouchMove(event: MotionEvent) {
        if (!dragging) {
            val dx = event.rawX - downRawX
            val dy = event.rawY - downRawY
            if (dx * dx + dy * dy <= touchSlop * touchSlop) return
            dragging = true
            when (mode) {
                Mode.LISTENING -> {
                    // 按住后开始拖动视为放弃收音，不把移动过程当成说话内容
                    voice.release()
                    mode = Mode.IDLE
                    applyExpression()
                }
                Mode.PREVIEW_HOLD -> {
                    // 预览态按住后开始拖动视为放弃重新识别，保留原预览
                    voice.release()
                    mode = Mode.PREVIEW
                    applyExpression()
                }
                Mode.TAP_PENDING -> {
                    // 双击候选时拖动：取消候选与延迟发送，回退到原状态再拖动
                    cancelPendingTimers()
                    mode = if (tapPendingFromPreview) Mode.PREVIEW else Mode.IDLE
                    applyExpression()
                }
                else -> Unit
            }
            lastRawX = event.rawX
            lastRawY = event.rawY
            dragResidualX = 0f
            dragResidualY = 0f
            return
        }
        val dx = event.rawX - lastRawX
        val dy = event.rawY - lastRawY
        lastRawX = event.rawX
        lastRawY = event.rawY
        dragBy(dx, dy)
    }

    /**
     * 功能：按浮点增量移动悬浮球（保留不足 1 像素的余量）
     * 参数：dx 水平增量；dy 垂直增量
     * 返回：无
     */
    private fun dragBy(dx: Float, dy: Float) {
        dragResidualX += dx
        dragResidualY += dy
        val stepX = dragResidualX.toInt()
        val stepY = dragResidualY.toInt()
        if (stepX == 0 && stepY == 0) return
        dragResidualX -= stepX
        dragResidualY -= stepY
        overlay.moveBubbleBy(stepX, stepY)
    }

    /**
     * 功能：手指抬起时结束拖动、结束收音或按预览态手势发送/重新识别
     * 参数：无
     * 返回：无
     */
    private fun onTouchUp() {
        if (dragging) {
            dragging = false
            overlay.snapToEdge()
            return
        }
        when (mode) {
            Mode.IDLE -> Unit
            Mode.LISTENING -> finishListening()
            Mode.RECOGNIZING -> Unit
            Mode.PREVIEW_HOLD -> finishPreviewHold()
            Mode.PREVIEW -> Unit
            Mode.TAP_PENDING -> finishTapPending()
        }
    }

    /**
     * 功能：空闲态松开：短按丢弃收音并记录待双击，长按进入识别态
     * 参数：无
     * 返回：无
     */
    private fun finishListening() {
        val now = SystemClock.elapsedRealtime()
        if (now - downAt < HOLD_SEND_MS) {
            voice.release()
            mode = Mode.IDLE
            lastQuickTapUpAt = now
            applyExpression()
            return
        }
        lastQuickTapUpAt = 0L
        if (voice.status == VoiceStatus.PREPARING || voice.status == VoiceStatus.LISTENING) {
            reRecognizingFromPreview = false
            mode = Mode.RECOGNIZING
            voice.stop()
            applyExpression()
        } else {
            mode = Mode.IDLE
            applyExpression()
        }
    }

    /**
     * 功能：预览态抬指：长按进入重新识别；短按先丢弃收音并延迟发送（等待双击确认）
     * 参数：无
     * 返回：无
     */
    private fun finishPreviewHold() {
        val now = SystemClock.elapsedRealtime()
        val heldMs = now - downAt
        if (heldMs >= HOLD_SEND_MS) {
            lastQuickTapUpAt = 0L
            if (voice.hasPermission() &&
                (voice.status == VoiceStatus.PREPARING || voice.status == VoiceStatus.LISTENING)
            ) {
                reRecognizingFromPreview = true
                mode = Mode.RECOGNIZING
                voice.stop()
                applyExpression()
            } else {
                mode = Mode.PREVIEW
                applyExpression()
            }
        } else {
            // 单击：丢弃刚启动的收音，延迟到双击时间窗后再发送
            voice.release()
            mode = Mode.PREVIEW
            lastQuickTapUpAt = now
            applyExpression()
            schedulePendingSend()
        }
    }

    /**
     * 功能：双击候选态抬指：快速抬起视为双击，丢弃当前预览并打开 Mimir
     * 参数：无
     * 返回：无
     */
    private fun finishTapPending() {
        cancelPendingTimers()
        mode = Mode.IDLE
        lastQuickTapUpAt = 0L
        tapPendingFromPreview = false
        reRecognizingFromPreview = false
        onDoubleTap()
    }

    /**
     * 功能：双击悬浮球：丢弃当前预览/提示并打开 Mimir 主界面
     * 参数：无
     * 返回：无
     */
    private fun onDoubleTap() {
        if (!attached) return
        cancelPendingTimers()
        lastQuickTapUpAt = 0L
        tapPendingFromPreview = false
        reRecognizingFromPreview = false
        previewText = ""
        mode = Mode.IDLE
        overlay.hidePreview()
        applyExpression()
        val launch = service.packageManager.getLaunchIntentForPackage(service.packageName)
            ?: Intent(service, MainActivity::class.java)
        launch.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
        )
        runCatching { service.startActivity(launch) }
            .onFailure { Log.w(TAG, "悬浮球打开 Mimir 失败", it) }
    }

    /**
     * 功能：触摸被系统取消时放弃拖动与本次收音，预览态保留原文本
     * 参数：无
     * 返回：无
     */
    private fun onTouchCancel() {
        if (dragging) {
            dragging = false
            overlay.snapToEdge()
        }
        cancelPendingTimers()
        when (mode) {
            Mode.LISTENING -> {
                voice.release()
                mode = Mode.IDLE
                applyExpression()
            }
            Mode.PREVIEW_HOLD -> {
                voice.release()
                reRecognizingFromPreview = false
                mode = Mode.PREVIEW
                applyExpression()
            }
            Mode.TAP_PENDING -> {
                mode = if (tapPendingFromPreview) Mode.PREVIEW else Mode.IDLE
                applyExpression()
            }
            else -> Unit
        }
    }

    /**
     * 功能：点击预览文字时进入改字模式
     * 参数：无
     * 返回：无
     */
    private fun onPreviewTapped() {
        if (!attached || mode != Mode.PREVIEW) return
        cancelPendingSend()
        lastQuickTapUpAt = 0L
        overlay.enterEditMode(previewText)
    }

    /**
     * 功能：改字确认后写回预览文本；清空则取消预览
     * 参数：text 改字完成后的文本
     * 返回：无
     */
    private fun onPreviewEditCommitted(text: String) {
        if (!attached || mode != Mode.PREVIEW) return
        val clean = text.trim()
        if (clean.isEmpty()) {
            cancelPreview()
        } else {
            previewText = clean
            overlay.showPreview(clean)
        }
    }

    /**
     * 功能：接收端侧识别文本并进入预览态
     * 参数：text 识别出的最终文本
     * 返回：无
     */
    private fun onVoiceText(text: String) {
        if (!attached || mode != Mode.RECOGNIZING) return
        val clean = text.trim()
        if (clean.isEmpty()) return
        previewText = clean
        reRecognizingFromPreview = false
        mode = Mode.PREVIEW
        overlay.showPreview(clean)
        applyExpression()
    }

    /**
     * 功能：根据语音状态与提示更新模式、表情和提示小窗
     * 参数：status 新语音状态；message 错误或提示文案（可空）
     * 返回：无
     */
    private fun onVoiceState(status: VoiceStatus, message: String?) {
        if (!attached || mode == Mode.PREVIEW) return
        when {
            status == VoiceStatus.DENIED || status == VoiceStatus.UNAVAILABLE -> {
                onVoiceFailed(message ?: "语音输入不可用".tStatic())
            }
            message != null -> {
                if (mode == Mode.LISTENING || mode == Mode.RECOGNIZING || mode == Mode.PREVIEW_HOLD) {
                    onVoiceFailed(message)
                }
            }
            status == VoiceStatus.PREPARING || status == VoiceStatus.LISTENING -> {
                if (mode == Mode.LISTENING || mode == Mode.PREVIEW_HOLD) applyExpression()
            }
            status == VoiceStatus.RECOGNIZING -> {
                if (mode == Mode.RECOGNIZING) applyExpression()
            }
            status == VoiceStatus.IDLE -> {
                if (mode == Mode.RECOGNIZING) {
                    // 没有拿到识别文本就回到空闲（例如 worker 提前结束）
                    onVoiceFailed(null)
                }
            }
        }
    }

    /**
     * 功能：处理语音失败或重识别空结果：预览态重识别失败保留原预览，其余场景回空闲并提示
     * 参数：message 提示文案（null 表示无提示文案）
     * 返回：无
     *
     * 预览态按住重新识别是「可失败」的辅助动作：没听清时不能把用户已识别出的
     * 预览文本弄丢；先展示提示，到时自动恢复原预览与 PREVIEW 状态。
     */
    private fun onVoiceFailed(message: String?) {
        val fromPreview = mode == Mode.PREVIEW_HOLD ||
            (mode == Mode.RECOGNIZING && reRecognizingFromPreview)
        reRecognizingFromPreview = false
        if (fromPreview && previewText.isNotEmpty()) {
            mode = Mode.PREVIEW
            applyExpression()
            if (message != null) {
                overlay.showHintThenRestore(message, HINT_DURATION_MS, previewText)
            } else {
                overlay.showPreview(previewText)
            }
            return
        }
        mode = Mode.IDLE
        if (message != null) {
            showTransientHint(message, failed = true)
        } else {
            applyExpression()
        }
    }

    /**
     * 功能：显示短暂提示小窗；失败场景同时把表情切到 Failed 并定时回落
     * 参数：text 提示文案；failed 是否按失败表情展示
     * 返回：无
     */
    private fun showTransientHint(text: String, failed: Boolean) {
        if (!attached) return
        overlay.showHint(text, HINT_DURATION_MS)
        if (failed) showTransientExpression(BubbleExpression.Failed)
    }

    /**
     * 功能：短暂显示完成/失败表情，超时后回落到当前基础表情
     * 参数：expression 要短暂展示的表情
     * 返回：无
     */
    private fun showTransientExpression(expression: BubbleExpression) {
        val currentScope = scope ?: return
        transientJob?.cancel()
        transientExpression = expression
        applyExpression()
        transientJob = currentScope.launch {
            delay(TRANSIENT_EXPRESSION_MS)
            if (transientExpression == expression) {
                transientExpression = null
                applyExpression()
            }
        }
    }

    /**
     * 功能：取消预览，清空识别文本并回到空闲
     * 参数：无
     * 返回：无
     */
    private fun cancelPreview() {
        cancelPendingTimers()
        lastQuickTapUpAt = 0L
        tapPendingFromPreview = false
        reRecognizingFromPreview = false
        previewText = ""
        mode = Mode.IDLE
        overlay.hidePreview()
        applyExpression()
    }

    /**
     * 功能：把预览文本作为任务发送并自动开始执行
     * 参数：无
     * 返回：无
     *
     * 走 TaskLauncher 与任务页「发送」完全同一条路径：落库后拉起前台服务，
     * Planner/Guard/审计/通知都复用现有逻辑；不把 Mimir 界面拉到前台。
     */
    private fun sendPreview() {
        cancelPendingTimers()
        lastQuickTapUpAt = 0L
        tapPendingFromPreview = false
        reRecognizingFromPreview = false
        val text = previewText.trim().take(MAX_TASK_LENGTH)
        previewText = ""
        mode = Mode.IDLE
        overlay.hidePreview()
        applyExpression()
        if (text.isEmpty()) return
        val currentScope = scope ?: return
        currentScope.launch {
            runCatching { taskLauncher.launch(text) }
                .onFailure { error ->
                    Log.e(TAG, "悬浮球发送任务失败", error)
                    showTransientHint("发送任务失败".tStatic(), failed = true)
                }
        }
    }

    /**
     * 功能：订阅活跃任务流，更新基础表情并在任务结束时短暂展示完成/失败
     * 参数：无
     * 返回：无
     */
    private suspend fun observeTasks() {
        taskDao.observeActive().collect { tasks ->
            val currentIds = tasks.map { it.taskId }.toSet()
            val previousIds = previousActiveIds
            previousActiveIds = currentIds
            baseExpression = mapActiveExpression(tasks)
            applyExpression()
            val finishedIds = previousIds?.minus(currentIds).orEmpty()
            if (finishedIds.isEmpty()) return@collect
            classifyFinished(finishedIds)?.let { expression ->
                showTransientExpression(expression)
            }
        }
    }

    /**
     * 功能：查询刚离开活跃集合的任务终态，决定展示完成还是失败表情
     * 参数：finishedIds 刚进入终态的任务标识集合
     * 返回：Happy / Failed；ABORTED 或读不到时为 null
     */
    private suspend fun classifyFinished(finishedIds: Set<String>): BubbleExpression? {
        var sawFailure = false
        for (taskId in finishedIds) {
            val state = parseState(taskDao.findById(taskId)?.state) ?: continue
            when (state) {
                TaskState.DONE,
                TaskState.DONE_READBACK,
                TaskState.COMPLETED_UNVERIFIED,
                TaskState.VERIFIED_BY_HUMAN,
                -> return BubbleExpression.Happy
                TaskState.FAILED -> sawFailure = true
                else -> Unit
            }
        }
        return if (sawFailure) BubbleExpression.Failed else null
    }

    /**
     * 功能：把库里存的状态字符串解析成枚举
     * 参数：raw 状态原文（可空）
     * 返回：对应 TaskState；未知或为空时为 null
     */
    private fun parseState(raw: String?): TaskState? =
        raw?.let { value -> TaskState.entries.firstOrNull { it.name == value } }

    /**
     * 功能：把活跃任务列表折算成基础表情
     * 参数：tasks 当前未进入终态的任务
     * 返回：执行中 Working / 规划排队 Thinking / 转人工 NeedHuman / 否则 Idle
     */
    private fun mapActiveExpression(tasks: List<TaskEntity>): BubbleExpression {
        val states = tasks.mapNotNull { parseState(it.state) }
        return when {
            states.any {
                it == TaskState.EXECUTING || it == TaskState.RECONCILING || it == TaskState.VERIFYING
            } -> BubbleExpression.Working
            states.any { it == TaskState.PLANNING || it == TaskState.CREATED } ->
                BubbleExpression.Thinking
            states.any { it == TaskState.NEED_HUMAN } -> BubbleExpression.NeedHuman
            else -> BubbleExpression.Idle
        }
    }

    /**
     * 功能：按「语音模式 > 短暂结果 > 任务基础态」的优先级计算当前表情
     * 参数：无
     * 返回：当前应显示的表情
     */
    private fun currentExpression(): BubbleExpression {
        when (mode) {
            Mode.LISTENING, Mode.PREVIEW_HOLD -> return BubbleExpression.Listening
            Mode.RECOGNIZING, Mode.PREVIEW -> return BubbleExpression.Thinking
            Mode.TAP_PENDING -> if (tapPendingFromPreview) return BubbleExpression.Thinking else Unit
            Mode.IDLE -> Unit
        }
        transientExpression?.let { return it }
        return baseExpression
    }

    /**
     * 功能：把当前表情应用到悬浮球
     * 参数：无
     * 返回：无
     */
    private fun applyExpression() {
        overlay.setExpression(currentExpression())
    }

    private companion object {
        /** 日志标签。 */
        const val TAG = "MimirBubble"

        /** 预览态按住多久以上视为重新识别（毫秒），短于此时长视为单击发送。 */
        const val HOLD_SEND_MS = 300L

        /** 临时提示小窗的显示时长（毫秒）。 */
        const val HINT_DURATION_MS = 2500L

        /** 完成/失败短表情的显示时长（毫秒）。 */
        const val TRANSIENT_EXPRESSION_MS = 3000L

        /** 单条任务文本上限，与任务页输入框一致。 */
        const val MAX_TASK_LENGTH = 500
    }
}
