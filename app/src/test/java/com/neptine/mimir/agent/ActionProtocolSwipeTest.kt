package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.AgentAction
import com.neptine.mimir.core.contract.ActionKind
import com.neptine.mimir.core.contract.Bounds
import com.neptine.mimir.core.contract.CaptureSource
import com.neptine.mimir.core.contract.ObservationSnapshot
import com.neptine.mimir.core.contract.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 滑动动作的锚点与几何（0.4.14）。
 *
 * 真机日历任务里模型已经会发 "element"/"point" 锚点，但旧实现把它们静默忽略、
 * 永远从屏幕中心起滑：底部弹窗的时间滚轮不在中心，滑动全部落在弹窗外，
 * 三次日程任务都以用户放弃收场。这里锁住四条：
 * 1. element 锚点从元素中心起滑，距离按元素高度折算；
 * 2. point 锚点换算成原生像素，距离按屏幕高度折算；
 * 3. 横向距离按屏幕宽度折算且不越界（旧实现按屏高，50% 时起点在屏幕外）；
 * 4. duration 夹在 100–2000ms，未给时为 300ms。
 */
class ActionProtocolSwipeTest {

    /** element 锚点：在小时滚轮范围内纵向滑动，慢速精确走格。 */
    @Test
    fun elementAnchorSwipesInsideWheelBounds() {
        val wheel = element(
            index = 7,
            bounds = Bounds(619, 1491, 794, 1950),
            description = "01时",
            scrollable = true,
        )
        val action = parse(
            """{"action":"swipe","direction":"up","distance":30,"element":7,"duration":600}""",
            snapshot(listOf(wheel)),
        )

        assertEquals(600L, action.swipeDurationMs)
        assertEquals(13, action.swipePath.size)
        val first = action.swipePath.first()
        val last = action.swipePath.last()
        assertEquals(706, first.x)
        assertEquals(706, last.x)
        // 起点在中心下方、终点在中心上方；30% 元素高度约 138px
        assertEquals(1788, first.y)
        assertEquals(1651, last.y)
        assertTrue(action.swipePath.all { it.y in 1491..1950 })
    }

    /** point 锚点：归一化坐标换算成原生像素，距离按屏幕高度折算。 */
    @Test
    fun pointAnchorUsesNativePixels() {
        val action = parse(
            """{"action":"swipe","direction":"up","distance":50,"point":{"x":500,"y":500}}""",
            snapshot(emptyList()),
        )

        val first = action.swipePath.first()
        val last = action.swipePath.last()
        assertEquals(540, first.x)
        assertEquals(1800, first.y)
        assertEquals(540, last.x)
        assertEquals(600, last.y)
        // 未给 duration 时用默认 300ms
        assertEquals(300L, action.swipeDurationMs)
    }

    /** 横向滑动按宽度折算，起点终点都留在屏幕内。 */
    @Test
    fun horizontalSwipeStaysOnScreen() {
        val action = parse(
            """{"action":"swipe","direction":"left","distance":50}""",
            snapshot(emptyList()),
        )

        val first = action.swipePath.first()
        val last = action.swipePath.last()
        assertEquals(810, first.x)
        assertEquals(270, last.x)
        assertEquals(1200, first.y)
        assertTrue(action.swipePath.all { it.x in 0..1079 })
    }

    /** duration 越界时夹到 100–2000ms。 */
    @Test
    fun durationIsClamped() {
        val tooFast = parse(
            """{"action":"swipe","direction":"up","distance":20,"duration":50}""",
            snapshot(emptyList()),
        )
        val tooSlow = parse(
            """{"action":"swipe","direction":"up","distance":20,"duration":5000}""",
            snapshot(emptyList()),
        )

        assertEquals(100L, tooFast.swipeDurationMs)
        assertEquals(2000L, tooSlow.swipeDurationMs)
    }

    /** 编造的元素编号必须报错，不能退回屏幕中心假装滑动。 */
    @Test
    fun unknownElementIsRejected() {
        assertThrows(ActionParseException::class.java) {
            parse("""{"action":"swipe","direction":"up","distance":30,"element":99}""", snapshot(emptyList()))
        }
    }

    /** swipe.repeat 夹在 1–6：滚轮大跨度甩动用，不能无限重复。 */
    @Test
    fun swipeRepeatIsClamped() {
        val wheel = element(7, Bounds(619, 1491, 794, 1950), "23时", scrollable = true)
        val tooMany = parse(
            """{"action":"swipe","direction":"up","distance":85,"element":7,"duration":130,"repeat":99}""",
            snapshot(listOf(wheel)),
        )
        val tooFew = parse(
            """{"action":"swipe","direction":"up","distance":85,"element":7,"duration":130,"repeat":0}""",
            snapshot(listOf(wheel)),
        )

        assertEquals(6, tooMany.swipeRepeat)
        assertEquals(1, tooFew.swipeRepeat)
    }

    /** scroll_to 只解析元素与目标数值，并带上滚轮指纹。 */
    @Test
    fun scrollToCarriesTargetValue() {
        val wheel = element(8, Bounds(794, 1491, 969, 1950), "30分", scrollable = true)
        val action = parse("""{"action":"scroll_to","element":8,"value":"00"}""", snapshot(listOf(wheel)))

        assertEquals(ActionKind.SCROLL_TO, action.kind)
        // 目标数值统一归一化成整数文本："00" → "0"
        assertEquals("0", action.text)
        assertEquals(8, action.elementId)
        assertEquals("30分", action.targetFingerprint?.contentDescription)
    }

    /** scroll_to 的 value 带单位（"15时"/"00分"）也要能解析成数值。 */
    @Test
    fun scrollToAcceptsUnitSuffix() {
        val wheel = element(8, Bounds(794, 1491, 969, 1950), "30分", scrollable = true)
        val hour = parse("""{"action":"scroll_to","element":8,"value":"15时"}""", snapshot(listOf(wheel)))
        val minute = parse("""{"action":"scroll_to","element":8,"value":"00分"}""", snapshot(listOf(wheel)))

        assertEquals("15", hour.text)
        assertEquals("0", minute.text)
    }

    /** scroll_to 缺少 value 或 value 不是整数时必须报错。 */
    @Test
    fun scrollToRequiresNumericValue() {
        val wheel = element(8, Bounds(794, 1491, 969, 1950), "30分", scrollable = true)
        assertThrows(ActionParseException::class.java) {
            parse("""{"action":"scroll_to","element":8}""", snapshot(listOf(wheel)))
        }
        assertThrows(ActionParseException::class.java) {
            parse("""{"action":"scroll_to","element":8,"value":"零点"}""", snapshot(listOf(wheel)))
        }
    }

    /** 元素锚定的滑动：滚轮自己的值变了就算生效，不该被判"没改变界面"。 */
    @Test
    fun wheelLabelChangeIsConfirmed() {
        val wheelBounds = Bounds(619, 1491, 794, 1950)
        val before = snapshot(
            listOf(
                element(7, wheelBounds, "23时", scrollable = true, resourceId = "com.android.calendar:id/hour"),
                header("2026年12月9日周三 23:00"),
            ),
        )
        val after = snapshot(
            listOf(
                // 位置与资源 ID 不变，只有滚轮文案变了
                element(7, wheelBounds, "22时", scrollable = true, resourceId = "com.android.calendar:id/hour"),
                header("2026年12月9日周三 22:00"),
            ),
        )
        val action = parse(
            """{"action":"swipe","direction":"up","distance":25,"element":7,"duration":600}""",
            before,
        )

        val effect = PostCondition().assess(before, action, after)

        assertEquals(EffectOutcome.CONFIRMED, effect)
    }

    /** 小米滚轮自己的 contentDescription 不更新时，弹窗头部的日期时间变化也算滑动生效。 */
    @Test
    fun headerOnlyChangeStillConfirmsWheelSwipe() {
        val wheelBounds = Bounds(619, 1491, 794, 1950)
        val before = snapshot(
            listOf(
                element(7, wheelBounds, "23时", scrollable = true, resourceId = "com.android.calendar:id/hour"),
                header("2026年12月9日周三 23:00"),
            ),
        )
        val after = snapshot(
            listOf(
                // 滚轮描述保持旧值（真机实测如此），只有头部摘要更新了
                element(7, wheelBounds, "23时", scrollable = true, resourceId = "com.android.calendar:id/hour"),
                header("2026年12月9日周三 22:00"),
            ),
        )
        val action = parse(
            """{"action":"swipe","direction":"up","distance":25,"element":7,"duration":600}""",
            before,
        )

        val effect = PostCondition().assess(before, action, after)

        assertEquals(EffectOutcome.CONFIRMED, effect)
    }

    /**
     * 功能：构造时间选择器头部元素
     * 参数：text 头部文案
     * 返回：带 datetime 资源 ID 的 TextView 元素
     */
    private fun header(text: String) = UiElement(
        index = 8,
        className = "android.widget.TextView",
        text = text,
        contentDescription = "",
        bounds = Bounds(298, 1483, 781, 1535),
        clickable = false,
        editable = false,
        resourceId = "com.android.calendar:id/datetime",
    )

    /**
     * 功能：解析一条模型输出
     * 参数：raw 模型原始输出；snapshot 决策依据的观察
     * 返回：解析出的动作
     */
    private fun parse(raw: String, snapshot: ObservationSnapshot): AgentAction.Do =
        ActionProtocol.parse(raw, snapshot) as AgentAction.Do

    /**
     * 功能：构造测试用观察快照
     * 参数：elements 元素表
     * 返回：1080×2400 的最小快照
     */
    private fun snapshot(elements: List<UiElement>) = ObservationSnapshot(
        observationId = "obs-test",
        displayId = 2,
        displayGeneration = 1,
        packageName = "com.android.calendar",
        activityName = "EditEvent",
        treeHashBefore = "hash",
        treeHashAfter = "hash",
        elements = elements,
        overflowCount = 0,
        ocrElements = emptyList(),
        image = null,
        captureSource = CaptureSource.PIXELCOPY,
        nativeWidth = 1080,
        nativeHeight = 2400,
        coordinateMapVersion = "test",
        capturedAt = 0,
    )

    /**
     * 功能：构造测试用元素
     * 参数：index 编号；bounds 范围；description 无障碍描述；scrollable 是否可滚动；
     *       resourceId 资源 ID（默认给小时滚轮）
     * 返回：元素
     */
    private fun element(
        index: Int,
        bounds: Bounds,
        description: String,
        scrollable: Boolean,
        resourceId: String = "com.android.calendar:id/hour",
    ) = UiElement(
        index = index,
        className = "miuix.pickerwidget.widget.NumberPicker",
        text = "",
        contentDescription = description,
        bounds = bounds,
        clickable = false,
        editable = false,
        resourceId = resourceId,
        scrollable = scrollable,
    )
}
