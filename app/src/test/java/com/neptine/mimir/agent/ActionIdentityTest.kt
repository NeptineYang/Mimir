package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.ActionKind
import com.neptine.mimir.core.contract.AgentAction
import com.neptine.mimir.core.contract.Bounds
import com.neptine.mimir.core.contract.CaptureSource
import com.neptine.mimir.core.contract.ObservationSnapshot
import com.neptine.mimir.core.contract.UiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 动作参数摘要与一次性授权的稳定性（0.4.14）。
 *
 * 真机日历任务里模型先把保存按钮当坐标点、续跑后又改点元素编号，两次摘要不同，
 * 同一个「确定」被连续要求两次授权。坐标命中元素时，目标身份就是该元素，
 * 坐标不应再参与摘要；盲点坐标仍必须区分。
 */
class ActionIdentityTest {

    /** 坐标落在元素内：与直接点同一个元素的摘要必须一致。 */
    @Test
    fun pointOnElementMatchesElementDigest() {
        val snapshot = snapshot(
            listOf(
                UiElement(
                    index = 2,
                    className = "android.widget.Button",
                    text = "",
                    contentDescription = "确定",
                    bounds = Bounds(915, 22, 1025, 132),
                    clickable = true,
                    editable = false,
                    resourceId = "com.android.calendar:id/action_done",
                ),
            ),
        )
        val element = snapshot.elements.first()
        val byPoint = AgentAction.Do(
            kind = ActionKind.TAP,
            observationId = snapshot.observationId,
            targetFingerprint = null,
            normX = 900,
            normY = 35,
        )
        val byElement = AgentAction.Do(
            kind = ActionKind.TAP,
            observationId = snapshot.observationId,
            targetFingerprint = ActionProtocol.fingerprintOf(element),
            elementId = element.index,
        )

        assertEquals(paramsDigestOf(byPoint, snapshot), paramsDigestOf(byElement, snapshot))
    }

    /** 盲点坐标没有元素身份，不同坐标必须得到不同摘要。 */
    @Test
    fun blindPointsKeepCoordinateIdentity() {
        val snapshot = snapshot(emptyList())
        val first = AgentAction.Do(
            kind = ActionKind.TAP,
            observationId = snapshot.observationId,
            targetFingerprint = null,
            normX = 100,
            normY = 100,
        )
        val second = first.copy(normX = 200)

        assertNotEquals(paramsDigestOf(first, snapshot), paramsDigestOf(second, snapshot))
    }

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
}
