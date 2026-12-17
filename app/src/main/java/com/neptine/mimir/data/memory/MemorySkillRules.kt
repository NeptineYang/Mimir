package com.neptine.mimir.data.memory

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 记忆 v2 的纯规则层（设计文档 §2.5.9）。
 *
 * 从 [com.neptine.mimir.agent.MemoryDistiller] 里抽出来，只做字符串与 JSON 判断，
 * 不依赖 Android / 模型 / 数据库，便于单测锁定三件事：
 * 功能域归一到受控词表、模型输出可解析、经验必须有轨迹依据。
 */
internal object MemorySkillRules {

    /** 正文长度上限（字符）。 */
    const val MAX_BODY = 300

    /** 无法归类时的兜底功能域。 */
    const val CAPABILITY_OTHER = "其他"

    /** 受控功能域词表：新增词必须在这里登记，检索才认得。 */
    val CAPABILITIES = listOf("外卖", "团购", "电影", "搜索", "发消息", "设置", "支付", "其他")

    /** 同义词到受控词的映射：防止「点外卖/订餐」分叉成两份 skill。 */
    val CAPABILITY_ALIASES = mapOf(
        "点外卖" to "外卖",
        "订餐" to "外卖",
        "叫外卖" to "外卖",
        "套餐" to "团购",
        "优惠券" to "团购",
        "影票" to "电影",
        "购票" to "电影",
        "找" to "搜索",
        "搜" to "搜索",
        "聊天" to "发消息",
        "发微信" to "发消息",
        "付款" to "支付",
        "结算" to "支付",
    )

    /**
     * 候选经验（内部数据类）。
     *
     * packageName 来自任务而不是模型输出：模型偶尔会把包名写成中文，写入键必须是真实包名。
     */
    data class SkillDraft(
        /** 目标 App 包名。 */
        val packageName: String,
        /** 归一到受控词表后的功能域。 */
        val capability: String,
        /** 人读标题。 */
        val title: String,
        /** 自然语言正文。 */
        val body: String,
        /** 检索用触发词。 */
        val triggers: String,
        /** 模型声称的依据串，用于本地闸门校验。 */
        val evidence: List<String>,
    )

    /**
     * 功能：把功能域归一到受控词表
     * 参数：raw 模型给出的功能域
     * 返回：词表中的一项；无法归类时为「其他」
     *
     * 先精确/包含匹配词表，再查同义词别名；仍不中则归「其他」，
     * 不下放自由命名，避免同义分叉产生多份并存的 skill。
     */
    fun normalizeCapability(raw: String): String {
        val text = raw.trim()
        if (text.isEmpty()) return CAPABILITY_OTHER
        val hit = CAPABILITIES.firstOrNull { text == it || text.contains(it) }
        if (hit != null) return hit
        return CAPABILITY_ALIASES.entries.firstOrNull { text.contains(it.key) }?.value
            ?: CAPABILITY_OTHER
    }

    /**
     * 功能：校验经验是否有轨迹依据
     * 参数：evidence 模型给出的证据串；haystack 本次轨迹拼接文本
     * 返回：至少一条证据能在轨迹中找到时为 true
     *
     * 目的不是精确核对，而是拦掉"模型凭空编出的入口"：
     * 没有依据的经验写进去，下次就会被当成事实注入。
     */
    fun evidenceHolds(evidence: List<String>, haystack: String): Boolean =
        evidence.any { it.isNotBlank() && haystack.contains(it, ignoreCase = true) }

    /**
     * 功能：解析模型输出为候选经验
     * 参数：raw 模型原始输出；packageName 任务目标包名
     * 返回：候选经验；值得写但缺字段、或 worthy=false 时返回 null
     */
    fun parseDraft(raw: String, packageName: String): SkillDraft? {
        val obj = runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        if (obj["worthy"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() != true) return null

        val title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
        val body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim().take(MAX_BODY)
        if (title.isEmpty() || body.isEmpty()) return null

        return SkillDraft(
            packageName = packageName,
            capability = normalizeCapability(obj["capability"]?.jsonPrimitive?.contentOrNull.orEmpty()),
            title = title,
            body = body,
            triggers = obj["triggers"]?.jsonPrimitive?.contentOrNull.orEmpty().trim(),
            evidence = evidenceOf(obj),
        )
    }

    /**
     * 功能：粗略判断两段正文的相似度
     * 参数：a 旧正文；b 新正文
     * 返回：字符集合的 Jaccard 相似度（0–1）
     *
     * 只用来区分"同义重写"与"确实学到了新东西"，不追求语义级比较：
     * 中文按字符切开足够稳定，也不需要额外依赖。
     */
    fun similarity(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        val sa = a.trim().toSet()
        val sb = b.trim().toSet()
        val union = sa.union(sb).size
        if (union == 0) return 1.0
        return sa.intersect(sb).size.toDouble() / union
    }

    /**
     * 功能：从模型输出中取证据字符串列表
     * 参数：obj 已解析的 JSON 对象
     * 返回：非空证据字符串；缺失或类型不对时返回空列表
     */
    fun evidenceOf(obj: JsonObject): List<String> =
        runCatching {
            val array: JsonArray = obj["evidence"]?.jsonArray ?: return emptyList()
            array.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }.filter { it.isNotEmpty() }
        }.getOrDefault(emptyList())
}
