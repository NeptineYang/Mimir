package com.neptine.mimir.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 模型输出 JSON 的截取规则（LlmJson.extract）。
 *
 * 2026-12-16 浏览器搜索任务实测：模型在结尾多写了一个 `}`（`…"text":"百奢丽公司"}}`），
 * 旧的 `lastIndexOf('}')` 截取把多余括号一起带进来，解析失败后被当成"输出里没有 JSON 对象"，
 * 连续两次即任务 FAILED。这里锁住按括号配对截取的正反例。
 */
class LlmJsonTest {

    /** 正常输出。 */
    @Test
    fun plainObjectParses() {
        val parsed = LlmJson.extract("""{"action":"wait"}""")
        assertNotNull(parsed)
        assertEquals("wait", parsed?.get("action")?.jsonPrimitive?.content)
    }

    /** 结尾多一个 `}` 仍能截出对象（真机失败原文形态）。 */
    @Test
    fun trailingExtraBraceIsTolerated() {
        val raw = """{"action":"input","point":{"x":300,"y":71},"text":"百奢丽公司"}}"""
        val parsed = LlmJson.extract(raw)
        assertNotNull(parsed)
        assertEquals("input", parsed?.get("action")?.jsonPrimitive?.content)
        assertEquals("百奢丽公司", parsed?.get("text")?.jsonPrimitive?.content)
    }

    /** 代码块包裹、前后带解释文字时照常截出。 */
    @Test
    fun fencedAndPrefixedOutputParses() {
        val raw = "好的：\n```json\n{\"action\":\"tap\",\"element\":3}\n```\n以上"
        val parsed = LlmJson.extract(raw)
        assertEquals("tap", parsed?.get("action")?.jsonPrimitive?.content)
    }

    /** 字符串值里的括号不参与配对，转义引号也不能提前结束字符串。 */
    @Test
    fun bracesInsideStringDoNotBreakMatching() {
        val raw = """{"text":"含 } 的文案 \"quoted\"","action":"input","point":{"x":1,"y":2}}"""
        val parsed = LlmJson.extract(raw)
        assertNotNull(parsed)
        assertEquals("含 } 的文案 \"quoted\"", parsed?.get("text")?.jsonPrimitive?.content)
    }

    /** 动作协议使用宽松解析器时，同样容忍多余结尾括号。 */
    @Test
    fun lenientParserAlsoToleratesExtraBrace() {
        val lenient = Json { isLenient = true; ignoreUnknownKeys = true }
        val raw = """{"action":"input","point":{"x":300,"y":71},"text":"百奢丽公司"}}"""
        val parsed = LlmJson.extract(raw, lenient)
        assertNotNull(parsed)
        assertEquals("input", parsed?.get("action")?.jsonPrimitive?.content)
    }

    /** 截断或根本没有 JSON 时返回 null，不能抛异常。 */
    @Test
    fun truncatedOrMissingJsonReturnsNull() {
        assertNull(LlmJson.extract(""))
        assertNull(LlmJson.extract("没有 JSON 的回复"))
        assertNull(LlmJson.extract("""{"action":"tap","element":"""))
    }
}
