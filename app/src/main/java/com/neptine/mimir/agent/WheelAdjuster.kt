package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.AgentAction
import com.neptine.mimir.core.contract.DisplayHandle
import com.neptine.mimir.core.contract.ObservationSnapshot
import com.neptine.mimir.core.contract.TargetFingerprint
import com.neptine.mimir.core.contract.UiElement
import com.neptine.mimir.device.DeviceTransport
import com.neptine.mimir.observation.TreeProvider
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/**
 * 数值滚轮的本地闭环调节（0.4.14）。
 *
 * 模型只给"哪个滚轮 + 目标值"，这里按决策时的读数算最短差值，连续甩动并回读：
 * 每次甩完重新取树，读到目标值即停。真机实测小米时间滚轮一次快速甩动约走 6 格，
 * 60 分钟的分钟轮靠模型逐步微调会耗尽步数预算，闭环交给本地更可靠。
 *
 * 只对"单一数字 + 时/分/秒"的滚轮生效；日期滚轮等多数字文本由模型继续用 swipe。
 */
class WheelAdjuster @Inject constructor(
    private val transport: DeviceTransport,
    private val trees: TreeProvider,
) {

    /**
     * 功能：把滚轮调到目标值
     * 参数：handle 副屏句柄；snapshot 决策依据的观察；action scroll_to 动作
     * 返回：是否注入、是否命中目标、尝试次数与最终读数
     */
    suspend fun adjust(
        handle: DisplayHandle,
        snapshot: ObservationSnapshot,
        action: AgentAction.Do,
    ): WheelAdjustResult {
        val fingerprint = action.targetFingerprint
            ?: return WheelAdjustResult(false, false, 0, null, "缺少滚轮目标指纹")
        val target = action.text?.toIntOrNull()
            ?: return WheelAdjustResult(false, false, 0, null, "目标值不是整数：${action.text}")

        var element = findWheelElement(snapshot.elements, fingerprint)
            ?: return WheelAdjustResult(false, false, 0, null, "当前页面找不到目标滚轮")
        var reading = WheelReader.parse(labelOf(element))
            ?: return WheelAdjustResult(false, false, 0, null, "滚轮值无法解析：${labelOf(element)}")
        val range = reading.range
        if (range != null && (target < 0 || target >= range)) {
            return WheelAdjustResult(false, false, 0, reading.number, "目标值 $target 超出范围 0–${range - 1}")
        }
        if (reading.number == target) {
            return WheelAdjustResult(false, true, 0, reading.number, "已经是目标值 $target")
        }

        var accepted = false
        var attempts = 0
        var unchanged = 0
        var lastNumber = reading.number
        while (attempts < MAX_ATTEMPTS) {
            val delta = WheelReader.shortestDelta(reading.number, target, range)
            if (delta == 0) break
            val fast = abs(delta) > SMALL_DELTA
            val direction = if (delta > 0) "up" else "down"
            val distance = if (fast) FAST_DISTANCE_PERCENT else SMALL_DISTANCE_PERCENT
            val duration = if (fast) FAST_DURATION_MS else SMALL_DURATION_MS
            val path = buildSwipePath(
                center = element.bounds.center,
                spanWidth = element.bounds.width,
                spanHeight = element.bounds.height,
                direction = direction,
                distancePercent = distance,
                screenWidth = handle.spec.width,
                screenHeight = handle.spec.height,
            )
            val injected = runCatching {
                transport.inputs.swipe(handle, path, duration)
            }.getOrDefault(false)
            accepted = accepted || injected
            attempts++
            if (!injected) break

            delay(SETTLE_MS)
            val frame = runCatching { trees.capture(handle) }.getOrNull() ?: break
            element = findWheelElement(frame.elements, fingerprint) ?: break
            reading = WheelReader.parse(labelOf(element)) ?: break
            if (reading.number == lastNumber) {
                unchanged++
                if (unchanged >= MAX_UNCHANGED) break
            } else {
                unchanged = 0
                lastNumber = reading.number
            }
        }

        val confirmed = reading.number == target
        val note = if (confirmed) {
            "滚轮 $attempts 次甩动后到达 $target"
        } else {
            "滚轮 $attempts 次甩动后停在 ${reading.number}，目标 $target"
        }
        android.util.Log.d(TAG, "$note accepted=$accepted")
        return WheelAdjustResult(accepted, confirmed, attempts, reading.number, note)
    }

    /**
     * 功能：取元素的展示文案
     * 参数：element 元素
     * 返回：文本；为空时退到无障碍描述
     */
    private fun labelOf(element: UiElement): String =
        element.text.ifEmpty { element.contentDescription }

    private companion object {
        const val TAG = "MimirWheel"

        /** 单次调节最多甩几次；足够从 30 分钟走到 00 再校正。 */
        const val MAX_ATTEMPTS = 12

        /** 连续几次读数不变就停手：可能是滚轮到头或页面不响应。 */
        const val MAX_UNCHANGED = 2

        /** 差值大于该值用快速大甩，小了用小步校正。 */
        const val SMALL_DELTA = 4

        /** 快速甩动的距离（占滚轮高度百分比）。 */
        const val FAST_DISTANCE_PERCENT = 85

        /** 快速甩动的时长（毫秒）。 */
        const val FAST_DURATION_MS = 130L

        /** 小步校正的距离（占滚轮高度百分比）。 */
        const val SMALL_DISTANCE_PERCENT = 25

        /** 小步校正的时长（毫秒）。 */
        const val SMALL_DURATION_MS = 600L

        /** 每次甩动后等滚轮稳定再回读（毫秒）。无障碍节点刷新后仍可能滞后一帧，
         * 650ms 时分钟轮会在 0 附近来回读旧值，实测多甩 6 次才停；加长到 900ms。 */
        const val SETTLE_MS = 900L
    }
}

/**
 * 滚轮调节结果。
 *
 * @property accepted 至少有一次注入被系统接受
 * @property confirmed 最终读数等于目标值
 * @property attempts 实际甩动次数
 * @property finalValue 最终读数；无法解析为 null
 * @property note 审计证据用的一句话
 */
data class WheelAdjustResult(
    val accepted: Boolean,
    val confirmed: Boolean,
    val attempts: Int,
    val finalValue: Int?,
    val note: String,
)

/**
 * 功能：在元素表里找滚轮
 * 参数：elements 当前帧元素；fingerprint 滚轮指纹
 * 返回：匹配的滚轮；找不到为 null
 *
 * 滚轮的值会变，不能按文案匹配。资源 ID 存在时按 ID 找；没有 ID 时按
 * 类名 + 位置（滚轮本身不会移动）找。
 */
internal fun findWheelElement(
    elements: List<UiElement>,
    fingerprint: TargetFingerprint,
): UiElement? {
    val sameClass = elements.filter {
        fingerprint.className == null || it.className == fingerprint.className
    }
    if (!fingerprint.resourceId.isNullOrEmpty()) {
        return sameClass.firstOrNull { it.resourceId == fingerprint.resourceId }
    }
    val before = fingerprint.bounds ?: return null
    return sameClass
        .filter { distance(before, it) <= POSITION_TOLERANCE_PX }
        .minByOrNull { distance(before, it) }
}

/**
 * 功能：两个范围中心点的距离
 * 参数：before 决策时位置；element 当前元素
 * 返回：像素距离
 */
private fun distance(before: com.neptine.mimir.core.contract.Bounds, element: UiElement): Double {
    val dx = before.center.x - element.bounds.center.x
    val dy = before.center.y - element.bounds.center.y
    return sqrt((dx * dx + dy * dy).toDouble())
}

/** 无资源 ID 时的位置容差：滚轮不移动，只容忍布局抖动。 */
private const val POSITION_TOLERANCE_PX = 48.0
