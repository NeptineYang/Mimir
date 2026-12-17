package com.neptine.mimir.data.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记忆 v2 纯规则的边界（设计文档 §2.5.9）。
 *
 * 锁住三件事：功能域必须归一到受控词表（否则同义分叉成多份 skill）、
 * 模型输出必须能判"不值得写"、经验必须有轨迹依据（防止凭空编造入口）。
 */
class MemorySkillRulesTest {

    /** 词表内的功能域原样返回。 */
    @Test
    fun exactCapabilityStays() {
        assertEquals("外卖", MemorySkillRules.normalizeCapability("外卖"))
        assertEquals("设置", MemorySkillRules.normalizeCapability("设置"))
    }

    /** 同义词归一到同一功能域，避免「点外卖/订餐」各写一份。 */
    @Test
    fun synonymMapsToOneCapability() {
        assertEquals("外卖", MemorySkillRules.normalizeCapability("点外卖"))
        assertEquals("外卖", MemorySkillRules.normalizeCapability("订餐"))
        assertEquals("团购", MemorySkillRules.normalizeCapability("套餐"))
        assertEquals("支付", MemorySkillRules.normalizeCapability("结算"))
    }

    /** 空串与未知词归入「其他」，不下放自由命名。 */
    @Test
    fun unknownCapabilityFallsBackToOther() {
        assertEquals("其他", MemorySkillRules.normalizeCapability(""))
        assertEquals("其他", MemorySkillRules.normalizeCapability("保养汽车"))
    }

    /** worthy=false 表示本次没有可复用经验，不产生记忆。 */
    @Test
    fun notWorthyProducesNothing() {
        val raw = """{"worthy":false,"capability":"设置","title":"t","body":"b"}"""
        assertNull(MemorySkillRules.parseDraft(raw, "com.android.settings"))
    }

    /** 正常输出解析出归一后的功能域与截断后的正文。 */
    @Test
    fun parsesDraftWithNormalizedCapability() {
        val raw = """{"worthy":true,"capability":"点外卖","title":"美团 · 点外卖",
            "body":"入口：首页底部「外卖」；注意：结算前需选规格","triggers":"点外卖,订餐",
            "evidence":["我的","去结算"]}"""
        val draft = MemorySkillRules.parseDraft(raw, "com.sankuai.meituan")
        assertEquals("com.sankuai.meituan", draft?.packageName)
        assertEquals("外卖", draft?.capability)
        assertEquals("美团 · 点外卖", draft?.title)
        assertEquals(listOf("我的", "去结算"), draft?.evidence)
    }

    /** 缺正文的候选视为无效，不能写出空记忆。 */
    @Test
    fun missingBodyProducesNothing() {
        val raw = """{"worthy":true,"capability":"外卖","title":"t","body":"  "}"""
        assertNull(MemorySkillRules.parseDraft(raw, "com.sankuai.meituan"))
    }

    /** 证据必须命中轨迹文本才放行。 */
    @Test
    fun evidenceMustExistInTrace() {
        val trace = "目标「我的」 点击个人中心 系统接受"
        assertTrue(MemorySkillRules.evidenceHolds(listOf("我的"), trace))
        assertTrue(MemorySkillRules.evidenceHolds(listOf("个人中心"), trace))
        assertFalse(MemorySkillRules.evidenceHolds(listOf("领券中心"), trace))
        assertFalse(MemorySkillRules.evidenceHolds(emptyList(), trace))
    }

    /** 同义重写相似度高、新增知识相似度低；空正文按"完全不同"处理。 */
    @Test
    fun similarityDistinguishesRewriteFromNewKnowledge() {
        val old = "入口：首页顶部搜索框。关键步骤：输入关键词后点搜索。"
        val rewrite = "入口：首页顶部搜索框。关键步骤：输入关键词再点搜索。"
        val added = "入口：店铺页顶部领券横幅。注意：没有横幅时去我的红包卡券。"
        assertTrue(MemorySkillRules.similarity(old, rewrite) >= 0.8)
        assertTrue(MemorySkillRules.similarity(old, added) < 0.8)
        assertEquals(0.0, MemorySkillRules.similarity(old, " "), 0.0001)
    }
}
