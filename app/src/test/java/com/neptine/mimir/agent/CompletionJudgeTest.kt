package com.neptine.mimir.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 完成判定证据闸门的纯逻辑单测（设计文档 §4.4.1）。
 *
 * 判定由模型给出，但"证据是不是页面原文"必须由本地决定：
 * 编造、改写、翻译的片段一律不能把任务判成完成。
 */
class CompletionJudgeTest {

    /** 判定用页面证据：页面文本 + 页面标识。 */
    private val page = "com.android.settings SettingsHomepageActivity 我的设备 OS 版本 Android 版本 16"

    @Test
    fun `原文证据命中时判完成`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("我的设备"),
            reason = "页面显示设备信息",
            pageEvidence = page,
        )

        assertTrue(verdict.achieved)
        assertEquals(listOf("我的设备"), verdict.evidence)
    }

    @Test
    fun `空格与大小写差异不影响证据核对`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("android版本"),
            reason = "版本号在页面上",
            pageEvidence = page,
        )

        assertTrue(verdict.achieved)
    }

    @Test
    fun `页面标识也可作为打开类任务的证据`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("com.android.settings"),
            reason = "目标 App 在前台",
            pageEvidence = page,
        )

        assertTrue(verdict.achieved)
    }

    @Test
    fun `只有编造片段时判未完成并写明丢弃数`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("订单号 A123", "我的设备"),
            reason = "声称已完成",
            pageEvidence = page,
        )

        // 「我的设备」是真原文，仍算通过；编造那条被丢弃。
        assertTrue(verdict.achieved)
        assertEquals(listOf("我的设备"), verdict.evidence)
        assertTrue(verdict.reason.contains("丢弃 1 条非原文片段"))
    }

    @Test
    fun `全部片段都是编造时不能判完成`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("订单号 A123"),
            reason = "声称已完成",
            pageEvidence = page,
        )

        assertFalse(verdict.achieved)
        assertTrue(verdict.reason.contains("给不出页面原文证据"))
    }

    @Test
    fun `模型自己判未完成时证据不改变结论`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = false,
            quoted = listOf("我的设备"),
            reason = "还停在上一级页面",
            pageEvidence = page,
        )

        assertFalse(verdict.achieved)
        assertTrue(verdict.reason.contains("还停在上一级页面"))
    }

    @Test
    fun `证据最多采纳三条`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("a1", "a2", "a3", "a4", "a5"),
            reason = "五个片段都在页面上",
            pageEvidence = "a1 a2 a3 a4 a5",
        )

        assertTrue(verdict.achieved)
        assertEquals(3, verdict.evidence.size)
    }

    @Test
    fun `纯标点片段不能当作证据`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = true,
            quoted = listOf("——", "，"),
            reason = "只给了标点",
            pageEvidence = page,
        )

        assertFalse(verdict.achieved)
        assertTrue(verdict.evidence.isEmpty())
    }

    @Test
    fun `模型没给理由时补默认说明`() {
        val verdict = JudgeEvidenceGate.decide(
            achieved = false,
            quoted = emptyList(),
            reason = "",
            pageEvidence = page,
        )

        assertFalse(verdict.achieved)
        assertTrue(verdict.reason.contains("判定模型未给理由"))
    }
}
