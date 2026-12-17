package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.Bounds
import com.neptine.mimir.core.contract.Point
import com.neptine.mimir.core.contract.TargetFingerprint
import com.neptine.mimir.core.contract.TargetMode
import com.neptine.mimir.core.contract.AnchorLevel
import com.neptine.mimir.core.contract.AgentAction
import com.neptine.mimir.core.contract.ActionKind
import com.neptine.mimir.core.contract.ObservationSnapshot
import com.neptine.mimir.core.contract.UiElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 动作协议：模型输出的 JSON 与 [AgentAction] 之间的唯一转换点（设计文档 §1.3 / §2.4）。
 *
 * 模型只回答"操作 #7"，不产出坐标；编号到 bounds 的映射在本地完成，
 * 这一步把"坐标漂移"从模型能力问题降级为本地查表问题（§1.3 第 1 条）。
 */
object ActionProtocol {

    /** 宽松解析：模型常在 JSON 外包代码块或补一句解释。 */
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * 功能：把模型原始输出解析成动作
     * 参数：raw 模型原始输出；snapshot 决策依据的观察
     * 返回：绑定 observationId 与目标指纹的动作
     * 抛出：ActionParseException 表示这一轮输出不可用，由上层同 prompt 重试一次
     */
    fun parse(raw: String, snapshot: ObservationSnapshot): AgentAction {
        val payload = extractJsonObject(raw)
            ?: throw ActionParseException("输出里没有 JSON 对象：${raw.take(RAW_LIMIT)}")

        val action = payload["action"]?.jsonPrimitive?.content?.lowercase()
            ?: throw ActionParseException("缺少 action 字段")

        // 「边做边声明」：动作与步骤完成写在同一个 JSON 里，省掉一次纯声明的视觉请求
        // （实测 36% 的调用只用来推进游标）。是否真的推进仍由本地后置条件复核决定。
        val declaresStepDone = payload["step_done"]?.jsonPrimitive?.booleanOrNull == true

        val parsed = when (action) {
            "tap" -> tapAction(payload, snapshot)
            "input" -> inputAction(payload, snapshot)
            "credential" -> credentialAction(payload, snapshot)
            "swipe" -> swipeAction(payload, snapshot)
            "scroll_to" -> scrollToAction(payload, snapshot)
            "back" -> AgentAction.Do(ActionKind.BACK, snapshot.observationId, targetFingerprint = null)
            "home" -> AgentAction.Do(ActionKind.HOME, snapshot.observationId, targetFingerprint = null)
            "launch" -> launchAction(payload, snapshot)
            "wait" -> AgentAction.Do(ActionKind.WAIT, snapshot.observationId, targetFingerprint = null)
            "finish" -> AgentAction.Finish(
                observationId = snapshot.observationId,
                summary = payload["summary"]?.jsonPrimitive?.content.orEmpty(),
            )
            "step_done" -> AgentAction.StepDone(
                observationId = snapshot.observationId,
                summary = payload["summary"]?.jsonPrimitive?.content.orEmpty(),
            )
            "replan" -> AgentAction.Replan(
                observationId = snapshot.observationId,
                reason = payload["reason"]?.jsonPrimitive?.content.orEmpty(),
            )
            else -> throw ActionParseException("未知动作 $action")
        }
        return if (declaresStepDone && parsed is AgentAction.Do) {
            parsed.copy(
                stepDone = true,
                stepSummary = payload["summary"]?.jsonPrimitive?.contentOrNull,
            )
        } else {
            parsed
        }
    }

    /**
     * 功能：从原始输出里截出第一个合法 JSON 对象
     * 参数：raw 模型原始输出
     * 返回：解析后的对象；找不到或不合法时为 null
     *
     * 与 Planner 共用 [LlmJson.extract]：按括号配对截取，多写一个结尾 `}` 也能读出对象。
     */
    private fun extractJsonObject(raw: String): JsonObject? = LlmJson.extract(raw, json)

    /**
     * 功能：解析点击动作
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：带目标指纹的点击动作
     */
    /**
     * 功能：把模型给的 point 归一化成 0–1000
     * 参数：point 模型输出的坐标对象；snapshot 当前观察（用于像素→归一化折算）
     * 返回：归一化 (x, y)
     *
     * 模型实际会混用三种写法，硬要求 0–1000 会让整条任务在第一步就失败（真机 DeepSeek 实测：
     * 连续两次"point 需要 0–1000 的 x/y"，任务直接 FAILED，且没有任何审计留下原始输出）：
     * 1. 0–1000 归一化（提示词要求的形式）；
     * 2. 0–1 的相对坐标（部分模型习惯）；
     * 3. 像素坐标（720×1600 这类，y 轻松超过 1000）。
     * 这里按取值范围判定，再用图或副屏尺寸折算，最后夹到合法区间——宁可容忍，也不要判死任务。
     */
    private fun parsePoint(point: JsonObject, snapshot: ObservationSnapshot): Pair<Int, Int> {
        val rawX = point["x"]?.jsonPrimitive?.doubleOrNull
            ?: point["x"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
        val rawY = point["y"]?.jsonPrimitive?.doubleOrNull
            ?: point["y"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
        if (rawX == null || rawY == null) {
            throw ActionParseException("point 需要数字 x/y，实际是 $point")
        }
        val nx: Double
        val ny: Double
        when {
            rawX <= 1.0 && rawY <= 1.0 -> {
                nx = rawX * NORM_MAX
                ny = rawY * NORM_MAX
            }
            rawX <= NORM_MAX && rawY <= NORM_MAX -> {
                nx = rawX
                ny = rawY
            }
            else -> {
                val imageWidth = snapshot.image?.width ?: 0
                val imageHeight = snapshot.image?.height ?: 0
                val fitsImage = imageWidth > 0 && rawX <= imageWidth && rawY <= imageHeight
                val width = if (fitsImage) imageWidth else snapshot.nativeWidth
                val height = if (fitsImage) imageHeight else snapshot.nativeHeight
                if (width <= 0 || height <= 0) {
                    throw ActionParseException("point 超出 0–1000 且没有屏幕尺寸可折算：$point")
                }
                nx = rawX * NORM_MAX / width
                ny = rawY * NORM_MAX / height
            }
        }
        return nx.coerceIn(0.0, NORM_MAX).toInt() to ny.coerceIn(0.0, NORM_MAX).toInt()
    }

    private fun tapAction(payload: JsonObject, snapshot: ObservationSnapshot): AgentAction.Do {
        // 纯视觉专用：目标在元素表里根本没有（例如空的输入框），只能给归一化坐标。
        // 坐标一律 0–1000，按截图尺寸换算，模型不需要知道原生分辨率。
        val point = runCatching { payload["point"]?.jsonObject }.getOrNull()
        if (point != null) {
            val (x, y) = parsePoint(point, snapshot)
            return AgentAction.Do(
                kind = ActionKind.TAP,
                observationId = snapshot.observationId,
                targetFingerprint = null,
                normX = x,
                normY = y,
            )
        }
        val element = requireElement(payload, snapshot)
        return AgentAction.Do(
            kind = ActionKind.TAP,
            observationId = snapshot.observationId,
            targetFingerprint = fingerprintOf(element),
            elementId = element.index,
        )
    }

    /**
     * 功能：解析文本输入动作
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：带目标指纹与正文的输入动作
     */
    private fun inputAction(payload: JsonObject, snapshot: ObservationSnapshot): AgentAction.Do {
        val text = payload["text"]?.jsonPrimitive?.content
            ?: throw ActionParseException("input 动作缺少 text")
        // 纯视觉：输入框在元素表里没有编号（没有文字），只能靠坐标定位。
        // 与 tap 的 point 语义一致：0–1000 归一化，先点这个位置聚焦再键入。
        val point = runCatching { payload["point"]?.jsonObject }.getOrNull()
        if (point != null) {
            val (x, y) = parsePoint(point, snapshot)
            return AgentAction.Do(
                kind = ActionKind.TEXT,
                observationId = snapshot.observationId,
                targetFingerprint = null,
                normX = x,
                normY = y,
                text = text,
            )
        }
        val element = requireElement(payload, snapshot)
        return AgentAction.Do(
            kind = ActionKind.TEXT,
            observationId = snapshot.observationId,
            targetFingerprint = fingerprintOf(element),
            elementId = element.index,
            text = text,
        )
    }

    /**
     * 功能：解析凭据填充动作
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：带目标指纹与 credential_id 的动作
     *
     * 模型只能提交凭据编号，不能提交密码；密码由本地 Broker 在授权后解密填充。
     */
    private fun credentialAction(payload: JsonObject, snapshot: ObservationSnapshot): AgentAction.Do {
        val element = requireElement(payload, snapshot)
        val credentialId = payload["credential"]?.jsonPrimitive?.content
            ?: throw ActionParseException("credential 动作缺少 credential")
        return AgentAction.Do(
            kind = ActionKind.CREDENTIAL,
            observationId = snapshot.observationId,
            targetFingerprint = fingerprintOf(element),
            elementId = element.index,
            text = credentialId,
        )
    }

    /**
     * 功能：解析滑动手势
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：带原生像素轨迹与总时长的滑动动作
     *
     * 锚点优先级：element（在该元素范围内滑）> point（归一化坐标）> 屏幕中心。
     * 旧实现固定从屏幕中心起滑：底部弹窗里的日期/小时/分钟滚轮不在中心，
     * 滑动全部落在弹窗外，模型怎么滑都改不动值（真机日历任务实测）。
     */
    private fun swipeAction(payload: JsonObject, snapshot: ObservationSnapshot): AgentAction.Do {
        val direction = payload["direction"]?.jsonPrimitive?.content?.lowercase() ?: "up"
        val distance = payload["distance"]?.jsonPrimitive?.intOrNull ?: DEFAULT_SWIPE_PERCENT
        val anchor = swipeAnchor(payload, snapshot)
        val duration = payload["duration"]?.jsonPrimitive?.intOrNull?.toLong()
            ?.coerceIn(MIN_SWIPE_MS, MAX_SWIPE_MS)
            ?: DEFAULT_SWIPE_MS
        val repeat = payload["repeat"]?.jsonPrimitive?.intOrNull
            ?.coerceIn(1, MAX_SWIPE_REPEAT) ?: 1
        return AgentAction.Do(
            kind = ActionKind.SWIPE,
            observationId = snapshot.observationId,
            // 元素锚定时带上指纹：后置条件据此识别"滚轮自己的值变了"，
            // 否则滚轮只改文案、不改结构，会被判成没生效并累计到卡死
            targetFingerprint = anchor.element?.let { fingerprintOf(it) },
            // 锚定元素也记进编号：审计能直接看到"滑的是哪个滚轮"，卡死判定也能按目标分组
            elementId = anchor.element?.index,
            swipePath = swipePath(direction, distance, snapshot, anchor),
            swipeDurationMs = duration,
            swipeRepeat = repeat,
        )
    }

    /**
     * 功能：解析数值滚轮闭环动作
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：带目标数值的动作
     * 抛出：缺少元素或目标值时抛 ActionParseException
     *
     * 模型只给"哪个滚轮 + 目标值"，由本地按实时值算最短差值并连续甩动。
     * 小米时间滚轮一刻度约 6 格/次甩动，模型逐步微调会在 60 步预算内耗尽。
     */
    private fun scrollToAction(payload: JsonObject, snapshot: ObservationSnapshot): AgentAction.Do {
        val element = requireElement(payload, snapshot)
        val value = payload["value"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: throw ActionParseException("scroll_to 动作缺少 value")
        // 模型常把滚轮上的单位一起抄回来（"15时"/"00分"）；只接受整数会把一次正常调值
        // 判成解析失败并直接结束任务（真机实测）。这里统一走滚轮解析，取出数值。
        val target = WheelReader.parse(value)?.number
            ?: throw ActionParseException("scroll_to 的 value 必须是数字或「15时/00分」，实际是「$value」")
        return AgentAction.Do(
            kind = ActionKind.SCROLL_TO,
            observationId = snapshot.observationId,
            targetFingerprint = fingerprintOf(element),
            elementId = element.index,
            text = target.toString(),
        )
    }

    /**
     * 功能：解析滑动锚点
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：起始中心与距离折算范围（元素尺寸或屏幕尺寸）
     * 抛出：element 编号不存在时抛 ActionParseException
     */
    private fun swipeAnchor(payload: JsonObject, snapshot: ObservationSnapshot): SwipeAnchor {
        val elementIndex = elementIndexOf(payload)
        if (elementIndex != null) {
            val element = snapshot.elements.firstOrNull { it.index == elementIndex }
                ?: throw ActionParseException(
                    "元素 #$elementIndex 不在当前元素表中（共 ${snapshot.elements.size} 个）",
                )
            return SwipeAnchor(
                center = element.bounds.center,
                spanWidth = element.bounds.width,
                spanHeight = element.bounds.height,
                element = element,
            )
        }
        val point = runCatching { payload["point"]?.jsonObject }.getOrNull()
        if (point != null) {
            val (nx, ny) = parsePoint(point, snapshot)
            return SwipeAnchor(
                center = Point(
                    x = (nx * snapshot.nativeWidth / NORM_MAX).toInt(),
                    y = (ny * snapshot.nativeHeight / NORM_MAX).toInt(),
                ),
                spanWidth = snapshot.nativeWidth,
                spanHeight = snapshot.nativeHeight,
            )
        }
        return SwipeAnchor(
            center = Point(snapshot.nativeWidth / 2, snapshot.nativeHeight / 2),
            spanWidth = snapshot.nativeWidth,
            spanHeight = snapshot.nativeHeight,
        )
    }

    /**
     * 功能：生成滑动轨迹
     * 参数：direction 方向；distance 占锚定范围的比例（百分比，10–90）；
     *       snapshot 当前观察；anchor 起始中心与折算范围
     * 返回：13 个点的原生像素轨迹，全部夹在屏幕内
     *
     * 纵向按范围高度、横向按范围宽度折算：旧实现横向也用屏高，50% 时起点会
     * 跑到屏幕外（1080 宽屏从 x=1140 起滑），横向日期轴/轮播根本滑不动。
     */
    private fun swipePath(
        direction: String,
        distance: Int,
        snapshot: ObservationSnapshot,
        anchor: SwipeAnchor,
    ): List<Point> = buildSwipePath(
        center = anchor.center,
        spanWidth = anchor.spanWidth,
        spanHeight = anchor.spanHeight,
        direction = direction,
        distancePercent = distance,
        screenWidth = snapshot.nativeWidth,
        screenHeight = snapshot.nativeHeight,
    )

    /** 滑动锚点：起始中心 + 距离折算范围（元素尺寸或屏幕尺寸）+ 锚定元素（坐标锚点为 null）。 */
    private data class SwipeAnchor(
        val center: Point,
        val spanWidth: Int,
        val spanHeight: Int,
        val element: UiElement? = null,
    )

    /** 默认滑动距离（占锚定范围的百分比）。 */
    private const val DEFAULT_SWIPE_PERCENT = 50

    /** 默认滑动总时长（毫秒）。 */
    private const val DEFAULT_SWIPE_MS = 300L

    /** 滑动总时长下限：低于 100ms 只会甩飞，模型想精确调值也表达不出来。 */
    private const val MIN_SWIPE_MS = 100L

    /** 滑动总时长上限：再慢会被目标当成拖动而非滚动。 */
    private const val MAX_SWIPE_MS = 2000L

    /** 单次动作最多重复几次滑动；滚轮大跨度甩动用。 */
    private const val MAX_SWIPE_REPEAT = 6

    /**
     * 功能：解析拉起应用动作
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：携带包名的动作
     */
    private fun launchAction(payload: JsonObject, snapshot: ObservationSnapshot): AgentAction.Do {
        val packageName = payload["package"]?.jsonPrimitive?.content
            ?: throw ActionParseException("launch 动作缺少 package")
        return AgentAction.Do(
            kind = ActionKind.LAUNCH,
            observationId = snapshot.observationId,
            targetFingerprint = null,
            text = packageName,
        )
    }

    /**
     * 功能：按编号取元素
     * 参数：payload 模型输出对象；snapshot 当前观察
     * 返回：编号对应的元素
     * 抛出：编号缺失或不存在（模型编造编号）时抛 ActionParseException
     */
    private fun requireElement(payload: JsonObject, snapshot: ObservationSnapshot): UiElement {
        val index = elementIndexOf(payload)
            ?: throw ActionParseException("动作缺少 element 编号")
        return snapshot.elements.firstOrNull { it.index == index }
            ?: throw ActionParseException("元素 #$index 不在当前元素表中（共 ${snapshot.elements.size} 个）")
    }

    /**
     * 功能：从模型输出里取元素编号
     * 参数：payload 模型输出对象
     * 返回：编号；缺失或无法解析为整数时为 null
     *
     * 兼容 `30`、`"30"`、`"#30#"` 三种写法：不同模型对元素编号的包装习惯不同，
     * 只接受纯数字会把一次正常的点击误判成"缺少编号"，直接让任务失败
     * （真机回归实测：glm-5.3-flash 返回 "element":"#30#"）。
     */
    private fun elementIndexOf(payload: JsonObject): Int? {
        val raw = payload["element"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        return raw.trim('#').trim().toIntOrNull()
    }

    /**
     * 功能：由元素构造目标指纹
     * 参数：element 目标元素
     * 返回：树模式指纹，锚点级别按可用信息取 A1/A2/A3
     *
     * internal 而非 private：本地改投输入目标时也要用同一套指纹构造，
     * 两处各写一份迟早会漂移。
     */
    internal fun fingerprintOf(element: UiElement): TargetFingerprint {
        val level = when {
            !element.resourceId.isNullOrEmpty() -> AnchorLevel.A1
            element.text.isNotEmpty() || element.contentDescription.isNotEmpty() -> AnchorLevel.A2
            else -> AnchorLevel.A3
        }
        return TargetFingerprint(
            mode = TargetMode.TREE,
            anchorLevel = level,
            resourceId = element.resourceId,
            text = element.text.ifEmpty { null },
            contentDescription = element.contentDescription.ifEmpty { null },
            className = element.className.ifEmpty { null },
            ancestorPath = element.ancestorPath,
            bounds = element.bounds,
        )
    }

    /** 异常信息里最多回显多少字模型输出。 */
    private const val RAW_LIMIT = 200

    /** 归一化坐标的满量程：模型给的 x/y 是 0–1000。 */
    private const val NORM_MAX = 1000.0
}

/**
 * 功能：按锚定范围生成滑动轨迹
 * 参数：center 起始中心；spanWidth/spanHeight 距离折算范围（元素或屏幕尺寸）；
 *       direction 方向；distancePercent 占跨度百分比；screenWidth/screenHeight 屏幕尺寸
 * 返回：13 个点的原生像素轨迹，全部夹在屏幕内
 *
 * 动作协议与数值滚轮闭环共用同一套几何：两处各写一份，横向折算或越界修复
 * 迟早会漂移。
 */
internal fun buildSwipePath(
    center: Point,
    spanWidth: Int,
    spanHeight: Int,
    direction: String,
    distancePercent: Int,
    screenWidth: Int,
    screenHeight: Int,
): List<Point> {
    val percent = distancePercent.coerceIn(MIN_SWIPE_PERCENT, MAX_SWIPE_PERCENT)
    val verticalSpan = (spanHeight * percent / 100f).coerceAtLeast(1f)
    val horizontalSpan = (spanWidth * percent / 100f).coerceAtLeast(1f)

    val (fromX, toX, fromY, toY) = when (direction) {
        "down" -> listOf(center.x, center.x, center.y - verticalSpan / 2, center.y + verticalSpan / 2)
        "left" -> listOf(center.x + horizontalSpan / 2, center.x - horizontalSpan / 2, center.y, center.y)
        "right" -> listOf(center.x - horizontalSpan / 2, center.x + horizontalSpan / 2, center.y, center.y)
        else -> listOf(center.x, center.x, center.y + verticalSpan / 2, center.y - verticalSpan / 2)
    }.map { it.toInt() }

    return (0..SWIPE_POINTS).map { step ->
        val ratio = step.toFloat() / SWIPE_POINTS
        Point(
            x = (fromX + (toX - fromX) * ratio).toInt().coerceIn(0, screenWidth - 1),
            y = (fromY + (toY - fromY) * ratio).toInt().coerceIn(0, screenHeight - 1),
        )
    }
}

/** 滑动距离下限：更小的位移会被滚轮的吸附判成没动。 */
private const val MIN_SWIPE_PERCENT = 10

/** 滑动距离上限。 */
private const val MAX_SWIPE_PERCENT = 90

/** 轨迹中间点数量；与执行层的缓动配合，避免直线匀速（§4.5）。 */
private const val SWIPE_POINTS = 12

/** 动作解析失败；上层据此同 prompt 重试一次（§1.3 S4b）。 */
class ActionParseException(message: String) : IllegalStateException(message)
