package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.ActionKind
import com.neptine.mimir.core.contract.AgentAction
import com.neptine.mimir.core.contract.Bounds
import com.neptine.mimir.core.contract.CaptureSource
import com.neptine.mimir.core.contract.ObservationSnapshot
import com.neptine.mimir.core.contract.UiElement
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 返回键后置条件（0.4.28）。
 *
 * 浏览器、微信这类单 Activity 应用里，返回键在同一个 Activity 内切换页面栈/WebView 历史：
 * 2026-12-16 浏览器实测从爱企查落地页返回百度结果页，元素变化 +52/-16，却因为 Activity
 * 没变被判成 NO_EFFECT，模型误以为返回没生效又点回落地页。这里锁住正反两种判定。
 */
class PostConditionBackTest {

    /** 同一 Activity 内页面内容整体变化（浏览器返回上一页）应判 CONFIRMED。 */
    @Test
    fun backWithinSameActivityCountsAsEffectWhenPageChanges() {
        val before = snapshot(listOf(element(1, "爱企查- 企业 信息查询-点击查询")))
        val after = snapshot(
            listOf(
                element(1, "百奢丽公司 - 百度"),
                element(2, "爱企查 - 企业信息查询"),
            ),
        )
        val action = AgentAction.Do(ActionKind.BACK, before.observationId, targetFingerprint = null)

        assertEquals(EffectOutcome.CONFIRMED, PostCondition().assess(before, action, after))
    }

    /** 页面完全没变时仍判 NO_EFFECT，不能把没响应当成返回成功。 */
    @Test
    fun backWithoutAnyChangeIsNoEffect() {
        val elements = listOf(element(1, "百奢丽公司 - 百度"))
        val before = snapshot(elements)
        val after = snapshot(elements)
        val action = AgentAction.Do(ActionKind.BACK, before.observationId, targetFingerprint = null)

        assertEquals(EffectOutcome.NO_EFFECT, PostCondition().assess(before, action, after))
    }

    /**
     * 功能：构造测试用观察快照（固定包名/Activity，模拟浏览器单 Activity 页面栈）
     * 参数：elements 元素表
     * 返回：观察快照
     */
    private fun snapshot(elements: List<UiElement>) = ObservationSnapshot(
        observationId = "obs-test",
        displayId = 2,
        displayGeneration = 1,
        packageName = "com.android.browser",
        activityName = "com.android.browser.BrowserActivity",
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
     * 功能：构造测试用可点击文本元素
     * 参数：index 编号；text 文本
     * 返回：树模式元素
     */
    private fun element(index: Int, text: String) = UiElement(
        index = index,
        className = "android.widget.TextView",
        text = text,
        contentDescription = "",
        bounds = Bounds(0, index * 100, 500, index * 100 + 80),
        clickable = true,
        editable = false,
        resourceId = "id/text_$index",
    )
}
