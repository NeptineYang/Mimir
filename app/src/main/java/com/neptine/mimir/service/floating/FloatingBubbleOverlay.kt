package com.neptine.mimir.service.floating

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.neptine.mimir.R
import com.neptine.mimir.ui.i18n.tStatic

/**
 * 悬浮球、识别预览小窗与改字输入窗的窗口封装。
 *
 * 三个窗口都挂在无障碍服务的 WindowManager 上，类型为 TYPE_ACCESSIBILITY_OVERLAY：
 * 不申请 SYSTEM_ALERT_WINDOW，也不新增前台服务。悬浮球窗口可触摸；
 * 预览小窗在展示识别结果时可点击进入改字，提示态不可触摸，不拦截下方应用点击；
 * 改字窗临时获取焦点并弹出输入法，提交后回到预览小窗。
 */
internal class FloatingBubbleOverlay(
    private val service: AccessibilityService,
) {

    private val windowManager: WindowManager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val bubbleSizePx = dp(BUBBLE_SIZE_DP)
    private val previewMaxWidthPx = dp(PREVIEW_MAX_WIDTH_DP)
    private val previewPaddingPx = dp(PREVIEW_PADDING_DP)
    private val previewMarginPx = dp(PREVIEW_MARGIN_DP)

    /** 圆形悬浮球本身。 */
    private val bubble = ImageView(service).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageResource(BubbleExpression.Idle.resId)
    }

    /** 识别文本预览 / 临时提示小窗。 */
    private val preview = TextView(service).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, PREVIEW_TEXT_SP)
        setLineSpacing(0f, PREVIEW_LINE_SPACING)
        maxWidth = previewMaxWidthPx
        maxLines = PREVIEW_MAX_LINES
        ellipsize = TextUtils.TruncateAt.END
        setPadding(previewPaddingPx, previewPaddingPx, previewPaddingPx, previewPaddingPx)
        background = ContextCompat.getDrawable(service, R.drawable.bg_bubble_preview)
        setOnClickListener { onPreviewTap?.invoke() }
    }

    /** 预览态点击触发的回调：控制器据此进入改字模式。 */
    var onPreviewTap: (() -> Unit)? = null

    /** 改字过程中文本变化的回调：控制器实时同步预览文本。 */
    var onEditTextChanged: ((String) -> Unit)? = null

    /** 改字确认（点「完成」或输入法完成键）的回调。 */
    var onEditCommitted: ((String) -> Unit)? = null

    /** 改字窗没拿到输入焦点时的回调：宿主据此把系统焦点拉回主屏。 */
    var onRequestInputFocus: (() -> Unit)? = null

    /** 改字输入框：多行文本 + 右下方「完成」。 */
    private val editText = EditText(service).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, PREVIEW_TEXT_SP)
        setLineSpacing(0f, PREVIEW_LINE_SPACING)
        maxWidth = previewMaxWidthPx - previewPaddingPx * 2
        minWidth = (dp(EDIT_MIN_WIDTH_DP) - previewPaddingPx * 2).coerceAtLeast(0)
        maxLines = PREVIEW_MAX_LINES
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        imeOptions = EditorInfo.IME_ACTION_DONE
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(0, 0, 0, 0)
        addTextChangedListener(object : TextWatcher {
            /**
             * 功能：文本修改前回调（不处理）
             * 参数：s 文本；start 起点；before 旧长度；count 新长度
             * 返回：无
             */
            override fun beforeTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            /**
             * 功能：文本修改中回调（不处理）
             * 参数：s 文本；start 起点；before 旧长度；count 新长度
             * 返回：无
             */
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            /**
             * 功能：文本修改后同步给控制器
             * 参数：s 编辑框当前文本
             * 返回：无
             */
            override fun afterTextChanged(s: Editable?) {
                if (!suppressEditCallback) onEditTextChanged?.invoke(s?.toString().orEmpty())
            }
        })
        setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitEdit()
                true
            } else {
                false
            }
        }
    }

    private val editDone = TextView(service).apply {
        text = "完成".tStatic()
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, EDIT_DONE_TEXT_SP)
        gravity = Gravity.END
        setPadding(0, dp(EDIT_DONE_TOP_PADDING_DP), 0, 0)
        setOnClickListener { commitEdit() }
    }

    /** 改字输入窗容器。 */
    private val editContainer = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        minimumWidth = dp(EDIT_MIN_WIDTH_DP)
        background = ContextCompat.getDrawable(service, R.drawable.bg_bubble_preview)
        setPadding(previewPaddingPx, previewPaddingPx, previewPaddingPx, previewPaddingPx)
        addView(editText)
        addView(
            editDone,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        setOnApplyWindowInsetsListener { _, insets ->
            if (editAttached) {
                positionEditWindow(currentImeBottom())
            }
            insets
        }
    }

    private var bubbleParams: WindowManager.LayoutParams? = null
    private var previewParams: WindowManager.LayoutParams? = null
    private var editParams: WindowManager.LayoutParams? = null
    private var bubbleAttached = false
    private var previewAttached = false
    private var previewTouchable = false
    private var editAttached = false
    private var touchListener: View.OnTouchListener? = null
    private var autoHideRunnable: Runnable? = null
    private var suppressEditCallback = false
    private var imeWatchRunnable: Runnable? = null
    private var imeBottomPx = 0
    private var keyboardShownOnce = false
    private var editOpenedAt = 0L
    private var lastShowAttemptAt = 0L

    init {
        editContainer.viewTreeObserver.addOnWindowFocusChangeListener { hasFocus ->
            if (hasFocus && editAttached) {
                // 窗口拿到输入焦点时补一次唤起：顶层焦点在保留副屏时首次 showSoftInput 会被忽略
                editText.postDelayed({
                    if (editAttached) {
                        editText.requestFocus()
                        showKeyboard()
                    }
                }, EDIT_FOCUS_RETRY_MS)
            }
        }
    }

    /**
     * 功能：把悬浮球窗口添加到主屏（幂等）
     * 参数：无
     * 返回：无
     */
    fun attach() {
        if (bubbleAttached) return
        cancelAutoHide()
        val bounds = screenBounds()
        val params = WindowManager.LayoutParams(
            bubbleSizePx,
            bubbleSizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bounds.width - bubbleSizePx
            y = (bounds.height * INITIAL_Y_RATIO).toInt()
        }
        bubbleParams = params
        clampIntoBounds(params, bounds)
        bubble.setOnTouchListener(touchListener)
        bubbleAttached = runCatching { windowManager.addView(bubble, params) }.isSuccess
    }

    /**
     * 功能：移除悬浮球、预览小窗与改字窗（可重复调用）
     * 参数：无
     * 返回：无
     */
    fun detach() {
        hidePreview()
        cancelAutoHide()
        if (bubbleAttached) {
            runCatching { windowManager.removeView(bubble) }
            bubbleAttached = false
        }
        bubbleParams = null
        previewParams = null
        previewTouchable = false
        editParams = null
    }

    /**
     * 功能：给悬浮球绑定触摸监听（由控制器处理按住说话与拖动）
     * 参数：listener 触摸监听器
     * 返回：无
     */
    fun setTouchListener(listener: View.OnTouchListener) {
        touchListener = listener
        bubble.setOnTouchListener(listener)
    }

    /**
     * 功能：切换悬浮球表情素材
     * 参数：expression 目标表情
     * 返回：无
     */
    fun setExpression(expression: BubbleExpression) {
        bubble.setImageResource(expression.resId)
    }

    /**
     * 功能：显示识别文本预览小窗（可点击改字、不自动隐藏）
     * 参数：text 识别出的任务文本
     * 返回：无
     */
    fun showPreview(text: String) {
        if (!bubbleAttached) return
        exitEditWindow()
        cancelAutoHide()
        preview.text = text
        showPreviewWindow(touchable = true)
    }

    /**
     * 功能：显示临时提示小窗（不可触摸），到时自动隐藏
     * 参数：text 提示文案；autoHideMs 自动隐藏毫秒数
     * 返回：无
     */
    fun showHint(text: String, autoHideMs: Long) {
        if (!bubbleAttached) return
        exitEditWindow()
        cancelAutoHide()
        preview.text = text
        showPreviewWindow(touchable = false)
        val runnable = Runnable { hidePreview() }
        autoHideRunnable = runnable
        handler.postDelayed(runnable, autoHideMs)
    }

    /**
     * 功能：显示临时提示，到时自动恢复原预览文本（预览态重识别失败时保留原预览）
     * 参数：text 提示文案；autoHideMs 提示时长毫秒；restoreText 到时恢复的预览文本
     * 返回：无
     */
    fun showHintThenRestore(text: String, autoHideMs: Long, restoreText: String) {
        if (!bubbleAttached) return
        exitEditWindow()
        cancelAutoHide()
        preview.text = text
        showPreviewWindow(touchable = false)
        val runnable = Runnable { showPreview(restoreText) }
        autoHideRunnable = runnable
        handler.postDelayed(runnable, autoHideMs)
    }

    /**
     * 功能：取消自动隐藏并移除预览/改字小窗
     * 参数：无
     * 返回：无
     */
    fun hidePreview() {
        cancelAutoHide()
        exitEditWindow()
        hidePreviewWindow()
    }

    /**
     * 功能：判断当前是否处于改字输入态
     * 参数：无
     * 返回：改字窗已显示时为 true
     */
    fun isEditing(): Boolean = editAttached

    /**
     * 功能：进入改字模式：隐藏预览小窗，显示可聚焦输入框并弹出键盘
     * 参数：text 初始识别文本
     * 返回：无
     */
    fun enterEditMode(text: String) {
        if (!bubbleAttached || editAttached) return
        cancelAutoHide()
        hidePreviewWindow()
        suppressEditCallback = true
        editText.setText(text)
        editText.setSelection(editText.text?.length ?: 0)
        suppressEditCallback = false
        val params = createEditParams()
        editParams = params
        editAttached = runCatching { windowManager.addView(editContainer, params) }.isSuccess
        if (!editAttached) return
        keyboardShownOnce = false
        editOpenedAt = SystemClock.elapsedRealtime()
        lastShowAttemptAt = 0L
        imeBottomPx = currentImeBottom()
        positionEditWindow(imeBottomPx)
        startImeWatch()
        editContainer.post {
            if (!editAttached) return@post
            positionEditWindow(currentImeBottom())
            editText.requestFocus()
            showKeyboard()
        }
        // 输入法弹出后窗口 insets 才会带上键盘高度，补一次重排并再次唤起键盘
        // （首次 showSoftInput 时系统可能还没把编辑框登记为输入法目标）
        editContainer.postDelayed({
            if (!editAttached) return@postDelayed
            positionEditWindow(currentImeBottom())
            if (!editContainer.hasWindowFocus()) {
                // 系统顶层焦点还在保留的副屏上，主屏悬浮层拿不到输入焦点：借宿主把焦点拉回主屏
                onRequestInputFocus?.invoke()
            }
            editText.requestFocus()
            showKeyboard()
        }, IME_REPOSITION_DELAY_MS)
    }

    /**
     * 功能：结束改字模式并返回当前输入内容（不触发确认回调）
     * 参数：无
     * 返回：编辑框里的文本；未在编辑时返回空串
     */
    fun stopEditing(): String {
        if (!editAttached) return ""
        val text = editText.text?.toString().orEmpty()
        exitEditWindow()
        return text
    }

    /**
     * 功能：确认当前改字内容并退出改字窗
     * 参数：无
     * 返回：无
     */
    private fun commitEdit() {
        if (!editAttached) return
        val text = editText.text?.toString().orEmpty()
        exitEditWindow()
        onEditCommitted?.invoke(text)
    }

    /**
     * 功能：移除改字窗并收起输入法
     * 参数：无
     * 返回：无
     */
    private fun exitEditWindow() {
        if (!editAttached) return
        stopImeWatch()
        hideKeyboard()
        runCatching { windowManager.removeView(editContainer) }
        editAttached = false
        editParams = null
    }

    /**
     * 功能：开始轮询输入法高度（仅编辑态），键盘出现/收起时重排改字窗
     * 参数：无
     * 返回：无
     */
    private fun startImeWatch() {
        stopImeWatch()
        val runnable = object : Runnable {
            /**
             * 功能：定时读取键盘高度并在变化时重排改字窗
             * 参数：无
             * 返回：无
             */
            override fun run() {
                if (!editAttached) return
                val bottom = currentImeBottom()
                if (bottom > 0) keyboardShownOnce = true
                // 输入法还没弹出时在打开改字窗后的一小段时间内补试唤起：
                // 顶层焦点被保留副屏占用时，主屏窗口拿到焦点/被输入法服务接管都有延迟
                val now = SystemClock.elapsedRealtime()
                if (!keyboardShownOnce && now - editOpenedAt <= KEYBOARD_OPEN_WINDOW_MS &&
                    now - lastShowAttemptAt >= KEYBOARD_RETRY_INTERVAL_MS
                ) {
                    lastShowAttemptAt = now
                    editText.requestFocus()
                    showKeyboard()
                }
                if (bottom != imeBottomPx) {
                    imeBottomPx = bottom
                    positionEditWindow(bottom)
                }
                handler.postDelayed(this, IME_POLL_MS)
            }
        }
        imeWatchRunnable = runnable
        handler.postDelayed(runnable, IME_POLL_MS)
    }

    /**
     * 功能：停止轮询输入法高度并复位记录
     * 参数：无
     * 返回：无
     */
    private fun stopImeWatch() {
        imeWatchRunnable?.let { handler.removeCallbacks(it) }
        imeWatchRunnable = null
        imeBottomPx = 0
    }

    /**
     * 功能：按像素增量移动悬浮球并夹在屏幕内
     * 参数：dx 水平增量像素；dy 垂直增量像素
     * 返回：无
     */
    fun moveBubbleBy(dx: Int, dy: Int) {
        val params = bubbleParams ?: return
        if (!bubbleAttached) return
        params.x += dx
        params.y += dy
        clampIntoBounds(params, screenBounds())
        updateBubbleLayout(params)
        if (previewAttached) positionPreview()
        if (editAttached) positionEditWindow(currentImeBottom())
    }

    /**
     * 功能：把悬浮球吸附到最近的屏幕左右边缘并同步预览/改字窗
     * 参数：无
     * 返回：无
     */
    fun snapToEdge() {
        val params = bubbleParams ?: return
        if (!bubbleAttached) return
        val bounds = screenBounds()
        val centerX = params.x + bubbleSizePx / 2
        params.x = if (centerX < bounds.width / 2) 0 else bounds.width - bubbleSizePx
        clampIntoBounds(params, bounds)
        updateBubbleLayout(params)
        if (previewAttached) positionPreview()
        if (editAttached) positionEditWindow(currentImeBottom())
    }

    /**
     * 功能：屏幕方向或尺寸变化后重新夹紧位置并同步预览/改字窗
     * 参数：无
     * 返回：无
     */
    fun onConfigurationChanged() {
        val params = bubbleParams ?: return
        if (!bubbleAttached) return
        clampIntoBounds(params, screenBounds())
        updateBubbleLayout(params)
        if (previewAttached) positionPreview()
        if (editAttached) positionEditWindow(currentImeBottom())
    }

    /**
     * 功能：添加或更新预览/提示小窗并定位到悬浮球旁边
     * 参数：touchable 是否允许点击（预览可点击改字，提示不可触摸）
     * 返回：无
     */
    private fun showPreviewWindow(touchable: Boolean) {
        if (previewAttached && previewTouchable != touchable) {
            runCatching { windowManager.removeView(preview) }
            previewAttached = false
            previewParams = null
        }
        previewTouchable = touchable
        val params = previewParams ?: createPreviewParams(touchable).also { previewParams = it }
        if (!previewAttached) {
            previewAttached = runCatching { windowManager.addView(preview, params) }.isSuccess
            if (!previewAttached) return
        }
        positionPreview()
        // 首次添加时测量尚未完成，下一帧再按真实尺寸重排一次
        preview.post { if (previewAttached) positionPreview() }
    }

    /**
     * 功能：移除预览/提示小窗（不改动其他状态）
     * 参数：无
     * 返回：无
     */
    private fun hidePreviewWindow() {
        if (previewAttached) {
            runCatching { windowManager.removeView(preview) }
            previewAttached = false
        }
        previewParams = null
        previewTouchable = false
    }

    /**
     * 功能：构造预览/提示小窗窗口参数
     * 参数：touchable 是否允许触摸
     * 返回：不抢焦点的悬浮层窗口参数
     */
    private fun createPreviewParams(touchable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (!touchable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
    }

    /**
     * 功能：构造改字窗窗口参数（可聚焦、允许窗外触摸穿透）
     * 参数：无
     * 返回：可弹出输入法的悬浮层窗口参数
     */
    private fun createEditParams(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }

    /**
     * 功能：把预览小窗放到悬浮球上方，空间不足时放下方，并夹在可用范围内
     * 参数：无
     * 返回：无
     */
    private fun positionPreview() {
        val bubbleLayout = bubbleParams ?: return
        val previewLayout = previewParams ?: return
        val bounds = screenBounds()
        val width = if (preview.measuredWidth > 0) preview.measuredWidth else previewMaxWidthPx
        val height = if (preview.measuredHeight > 0) preview.measuredHeight else previewPaddingPx * 2
        val centerX = bubbleLayout.x + bubbleSizePx / 2
        previewLayout.x = (centerX - width / 2)
            .coerceIn(0, (bounds.width - width).coerceAtLeast(0))
        val minY = bounds.top
        val maxY = (bounds.bottom - height).coerceAtLeast(minY)
        val aboveY = bubbleLayout.y - previewMarginPx - height
        previewLayout.y = if (aboveY >= minY) {
            aboveY
        } else {
            bubbleLayout.y + bubbleSizePx + previewMarginPx
        }.coerceIn(minY, maxY)
        if (previewAttached) {
            runCatching { windowManager.updateViewLayout(preview, previewLayout) }
        }
    }

    /**
     * 功能：把改字窗放到悬浮球上方并避开输入法键盘
     * 参数：imeBottom 当前输入法占用的底部高度像素
     * 返回：无
     */
    private fun positionEditWindow(imeBottom: Int) {
        val bubbleLayout = bubbleParams ?: return
        val editLayout = editParams ?: return
        val bounds = screenBounds()
        val width = if (editContainer.measuredWidth > 0) editContainer.measuredWidth else previewMaxWidthPx
        val height = if (editContainer.measuredHeight > 0) editContainer.measuredHeight else dp(EDIT_FALLBACK_HEIGHT_DP)
        val centerX = bubbleLayout.x + bubbleSizePx / 2
        editLayout.x = (centerX - width / 2)
            .coerceIn(0, (bounds.width - width).coerceAtLeast(0))
        val visibleBottom = minOf(bounds.bottom, bounds.height - imeBottom.coerceAtLeast(0))
        val minY = bounds.top
        val maxY = (visibleBottom - height).coerceAtLeast(minY)
        val aboveY = bubbleLayout.y - previewMarginPx - height
        editLayout.y = (if (aboveY >= minY) aboveY else bubbleLayout.y + bubbleSizePx + previewMarginPx)
            .coerceIn(minY, maxY)
        if (editAttached) {
            runCatching { windowManager.updateViewLayout(editContainer, editLayout) }
        }
    }

    /**
     * 功能：把悬浮球位置夹到屏幕可用范围内
     * 参数：params 待修正的窗口参数；bounds 当前屏幕范围
     * 返回：无
     */
    private fun clampIntoBounds(params: WindowManager.LayoutParams, bounds: ScreenBounds) {
        val maxX = (bounds.width - bubbleSizePx).coerceAtLeast(0)
        val minY = bounds.top.coerceAtMost((bounds.bottom - bubbleSizePx).coerceAtLeast(0))
        val maxY = (bounds.bottom - bubbleSizePx).coerceAtLeast(minY)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(minY, maxY)
    }

    /**
     * 功能：把悬浮球参数写回窗口管理器
     * 参数：params 当前悬浮球窗口参数
     * 返回：无
     */
    private fun updateBubbleLayout(params: WindowManager.LayoutParams) {
        if (bubbleAttached) {
            runCatching { windowManager.updateViewLayout(bubble, params) }
        }
    }

    /**
     * 功能：读取主屏当前像素范围与系统栏占位
     * 参数：无
     * 返回：含宽高与上下安全边界的 ScreenBounds
     */
    private fun screenBounds(): ScreenBounds {
        val metrics = windowManager.currentWindowMetrics
        val insets = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars())
        val bounds = metrics.bounds
        return ScreenBounds(
            width = bounds.width(),
            height = bounds.height(),
            top = insets.top,
            bottom = bounds.height() - insets.bottom,
        )
    }

    /**
     * 功能：读取当前输入法占用高度
     * 参数：无
     * 返回：键盘底部高度像素；未弹出时为 0
     */
    private fun currentImeBottom(): Int {
        val fromMetrics = runCatching {
            windowManager.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.ime()).bottom
        }.getOrDefault(0)
        return maxOf(fromMetrics, imeBottomFromAccessibility())
    }

    /**
     * 功能：从无障碍窗口列表里取输入法窗口占用的底部高度
     * 参数：无
     * 返回：键盘底部高度像素；输入法未显示时为 0
     *
     * TYPE_ACCESSIBILITY_OVERLAY 窗口收不到带键盘高度的 WindowInsets，
     * currentWindowMetrics 的 ime inset 对悬浮层恒为 0；无障碍服务能直接看到
     * TYPE_INPUT_METHOD 窗口的 bounds，用它换算键盘高度。
     */
    private fun imeBottomFromAccessibility(): Int {
        val imeWindow = runCatching {
            service.windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        }.getOrNull() ?: return 0
        val rect = Rect()
        imeWindow.getBoundsInScreen(rect)
        if (rect.height() <= 0) return 0
        return (screenBounds().height - rect.top).coerceAtLeast(0)
    }

    /**
     * 功能：请求显示输入法
     * 参数：无
     * 返回：无
     */
    private fun showKeyboard() {
        val imm = service.getSystemService(InputMethodManager::class.java) ?: return
        imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
    }

    /**
     * 功能：收起输入法并清除编辑框焦点
     * 参数：无
     * 返回：无
     */
    private fun hideKeyboard() {
        val imm = service.getSystemService(InputMethodManager::class.java) ?: return
        imm.hideSoftInputFromWindow(editText.windowToken, 0)
        editText.clearFocus()
    }

    /**
     * 功能：取消尚未触发的自动隐藏任务
     * 参数：无
     * 返回：无
     */
    private fun cancelAutoHide() {
        autoHideRunnable?.let { handler.removeCallbacks(it) }
        autoHideRunnable = null
    }

    /**
     * 功能：把 dp 换算成像素
     * 参数：value dp 值
     * 返回：四舍五入后的像素值
     */
    private fun dp(value: Float): Int =
        (value * service.resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        /** 悬浮球视觉直径（dp）。 */
        const val BUBBLE_SIZE_DP = 56f

        /** 初始纵向位置占屏幕高度的比例。 */
        const val INITIAL_Y_RATIO = 0.62f

        /** 预览小窗最大宽度（dp）。 */
        const val PREVIEW_MAX_WIDTH_DP = 240f

        /** 预览小窗内边距（dp）。 */
        const val PREVIEW_PADDING_DP = 12f

        /** 预览小窗与悬浮球间距（dp）。 */
        const val PREVIEW_MARGIN_DP = 8f

        /** 预览文字字号（sp）。 */
        const val PREVIEW_TEXT_SP = 14f

        /** 预览文字行距倍数。 */
        const val PREVIEW_LINE_SPACING = 1.15f

        /** 预览文字最多行数。 */
        const val PREVIEW_MAX_LINES = 5

        /** 改字窗最小宽度（dp）。 */
        const val EDIT_MIN_WIDTH_DP = 160f

        /** 改字窗未测量时的兜底高度（dp）。 */
        const val EDIT_FALLBACK_HEIGHT_DP = 72f

        /** 「完成」按钮字号（sp）。 */
        const val EDIT_DONE_TEXT_SP = 13f

        /** 「完成」按钮上内边距（dp）。 */
        const val EDIT_DONE_TOP_PADDING_DP = 8f

        /** 输入法弹出后补做一次重排的延迟（毫秒）。 */
        const val IME_REPOSITION_DELAY_MS = 350L

        /** 编辑态轮询输入法高度的间隔（毫秒）。 */
        const val IME_POLL_MS = 120L

        /** 打开改字窗后自动补唤输入法的时间窗（毫秒）。 */
        const val KEYBOARD_OPEN_WINDOW_MS = 2500L

        /** 自动补唤输入法的重试间隔（毫秒）。 */
        const val KEYBOARD_RETRY_INTERVAL_MS = 240L

        /** 改字窗拿到输入焦点后补唤起键盘的延迟（毫秒）。 */
        const val EDIT_FOCUS_RETRY_MS = 120L
    }
}

/**
 * 主屏可用范围（像素）。
 *
 * @property width 屏幕宽度
 * @property height 屏幕高度
 * @property top 顶部系统栏下沿
 * @property bottom 底部系统栏上沿
 */
private data class ScreenBounds(
    val width: Int,
    val height: Int,
    val top: Int,
    val bottom: Int,
)
