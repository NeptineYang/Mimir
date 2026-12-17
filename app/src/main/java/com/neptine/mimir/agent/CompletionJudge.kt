package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.ObservationSnapshot
import com.neptine.mimir.core.contract.TaskSpec
import com.neptine.mimir.data.config.ModelConfigRepository
import com.neptine.mimir.data.config.ResolvedModel
import com.neptine.mimir.data.remote.ChatMessage
import com.neptine.mimir.data.remote.ChatOptions
import com.neptine.mimir.data.remote.LlmClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * 任务完成判定（设计文档 §4.4.1 / §5.8.4）。
 *
 * 历史教训：`requiredFields` 是 Planner 在还没见过目标页时写下的字符串，按字面断言必然
 * 把「标签猜错」「语言不一致」判成没做成；按 App 注册独立复验路线又让验收标准随 App 变化
 * （只有设置与 B 站热门有路线）。现在统一成一条标准：由复核模型看**任务停下时的页面**，
 * 判断任务目标是否真的得到满足。
 *
 * 模型只负责判定与**逐字摘抄**证据，能不能算数由本地决定：
 * - 每条证据必须出现在页面文本或页面标识（包名/标题）里，改写、翻译、编造的片段一律丢弃；
 * - 声称完成却摘不出任何有效证据，按未完成处理。
 *
 * 这样执行器自述、计划期猜测都不再直接决定任务成败，不同 App 的验收口径一致。
 */
@Singleton
class CompletionJudge @Inject constructor(
    private val llm: LlmClient,
    private val models: ModelConfigRepository,
) {

    /**
     * 功能：判定任务在给定页面上是否已经完成
     * 参数：spec 任务约束；snapshot 判定用快照（任务停下时的页面）；summary 执行器自述
     * 返回：判定结论与已通过本地复核的证据片段
     *
     * 模型调用失败、输出不可读时不抛异常：一律按"未完成"返回并写明技术原因，
     * 由上层按任务性质决定转人工还是交付页面。
     */
    suspend fun judge(
        spec: TaskSpec,
        snapshot: ObservationSnapshot,
        summary: String,
    ): JudgeVerdict {
        val model = models.resolve(ModelConfigRepository.ModelRole.REVIEWER)
            ?: return JudgeVerdict(false, emptyList(), "未配置复核模型，无法判定完成")
        val texts = snapshot.elements
            .map { it.text.ifEmpty { it.contentDescription } }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TEXTS)
        val raw = runCatching { call(model, SYSTEM_PROMPT, userPrompt(spec, snapshot, texts, summary)) }
            .getOrElse { return JudgeVerdict(false, emptyList(), "完成判定请求失败：${it.message ?: "未知错误"}") }
        val payload = LlmJson.extract(raw)
            ?: return JudgeVerdict(false, emptyList(), "完成判定输出不可读")

        val achieved = payload["achieved"]?.jsonPrimitive?.booleanOrNull ?: false
        val quoted = payload["evidence"]?.jsonArray.orEmpty()
            .mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
        val reason = runCatching { payload["reason"]?.jsonPrimitive?.contentOrNull.orEmpty() }.getOrDefault("")
        return JudgeEvidenceGate.decide(
            achieved = achieved,
            quoted = quoted,
            reason = reason,
            pageEvidence = pageEvidenceOf(snapshot, texts),
        )
    }

    /**
     * 功能：拼完成判定请求
     * 参数：spec 任务约束；snapshot 判定用快照；texts 页面文本（已去重截断）；summary 执行器自述
     * 返回：user 消息
     */
    private fun userPrompt(
        spec: TaskSpec,
        snapshot: ObservationSnapshot,
        texts: List<String>,
        summary: String,
    ): String = buildString {
        appendLine("任务：${spec.inputText}")
        val boundary = spec.completionContract.successBoundary
        appendLine("完成边界：${boundary.ifEmpty { "（计划期没有写明，按任务本身判断）" }}")
        appendLine("目标 App：${spec.packageName}")
        if (spec.parameters.isNotEmpty()) {
            appendLine(
                "任务参数：" +
                    spec.parameters.entries.joinToString("；") { "${it.key}=${it.value}" },
            )
        }
        val constraints = spec.constraints.forbiddenActions + spec.constraints.notes
        if (constraints.isNotEmpty()) appendLine("约束：${constraints.joinToString("；")}")
        val fields = spec.completionContract.requiredFields
        if (fields.isNotEmpty()) {
            appendLine("计划期猜的必核字段（可能不准，仅作参考）：${fields.joinToString("、")}")
        }
        appendLine("执行器自述（只能当线索，不能当证据）：${summary.ifEmpty { "（无）" }}")
        appendLine("页面标识：${snapshot.packageName}/${snapshot.activityName}")
        appendLine("页面可见文本（证据只能从这里逐字摘抄）：")
        if (texts.isEmpty()) {
            appendLine("- （本页没有可读文本）")
        } else {
            texts.forEach { appendLine("- $it") }
        }
    }

    /**
     * 功能：把页面文本与页面标识拼成本地复核用的证据文本
     * 参数：snapshot 判定用快照；texts 页面文本
     * 返回：本地逐字核对用的原文（不含 prompt 里的字段名与说明文字）
     */
    private fun pageEvidenceOf(snapshot: ObservationSnapshot, texts: List<String>): String =
        buildString {
            appendLine("${snapshot.packageName} ${snapshot.activityName}")
            texts.forEach { appendLine(it) }
        }

    /**
     * 功能：发一次模型请求
     * 参数：model 已解析的模型；system 系统提示；user 用户消息
     * 返回：模型原始输出
     */
    private suspend fun call(model: ResolvedModel, system: String, user: String): String {
        val response = llm.chat(
            baseUrl = model.baseUrl,
            apiKey = model.apiKey,
            model = model.model,
            messages = listOf(
                ChatMessage(role = "system", content = system),
                ChatMessage(role = "user", content = user),
            ),
            // 只是一次判定 + 摘抄，不需要深度推理
            options = ChatOptions(reasoningEffort = "low", maxTokens = 1024),
        )
        return response.choices.firstOrNull()?.message?.content.orEmpty()
    }

    private companion object {
        /** 一页最多看多少条文本；太多会稀释注意力，也浪费 token。 */
        const val MAX_TEXTS = 40

        /** 完成判定的系统提示。 */
        val SYSTEM_PROMPT = """
你是任务完成判定员。你的唯一职责：根据任务与当前页面，判断任务是否真的完成。
只输出 JSON，不要解释：
{"achieved":true|false,
 "evidence":["<逐字复制的页面原文片段>"],
 "reason":"<一句话说明判定依据>"}

规则：
1. evidence 只能逐字复制「页面可见文本」或「页面标识」里的内容，不得改写、翻译、概括或补充。
   本地会逐字复核，编造的片段会被丢弃。
2. achieved=true 必须至少给出一条有效证据；给不出证据一律判未完成。
3. 依据任务本身与完成边界判断，不采信执行器的自述。
4. 「打开 / 查看 / 进入 / 搜索并停在结果页」类任务：当前前台是目标 App，
   且页面内容与目标一致（标题、列表、回答、视频等），即可判完成。
5. 「发送 / 创建 / 保存 / 修改 / 设置 / 删除」类任务：证据必须体现写入已经生效
   （已发送的消息、新增的日程或订单、开关状态、保存后的详情）；
   只有编辑页、输入框、未提交的草稿或按钮不算完成。
6. 「购物 / 结算」类任务：商品与数量正确且停在购物车、结算页或待支付页即算完成，不得要求付款。
7. 页面内容不足以直接证明完成（停在上一级页面、结果为空、出现人机验证或错误提示）时判未完成。
8. 同一结果在页面上出现多条且无法确认哪条是本次产生的，判未完成。
9. 最多 3 条证据，优先能唯一标识结果的那几条（标题、关键值、状态词）。
        """.trimIndent()
    }
}

/**
 * 判定结论与证据的本地复核闸门（纯逻辑，便于单测）。
 *
 * 模型只说"达没达成、依据哪几句"，这里逐条核对片段确实出现在页面上：
 * 编造/改写的片段丢弃；声称完成但一条有效证据都没有，仍按未完成处理。
 */
internal object JudgeEvidenceGate {

    /** 最多采纳几条证据。 */
    private const val MAX_EVIDENCE = 3

    /**
     * 功能：合成最终判定结论
     * 参数：achieved 模型判定；quoted 模型摘抄的片段；reason 模型给的理由；
     *       pageEvidence 页面原文（文本 + 页面标识）
     * 返回：判定结论；reason 里写明被丢弃的编造片段数
     */
    fun decide(
        achieved: Boolean,
        quoted: List<String>,
        reason: String,
        pageEvidence: String,
    ): JudgeVerdict {
        val haystack = normalizeForMatch(pageEvidence)
        val trimmed = quoted.map(String::trim).filter(String::isNotEmpty)
        // 归一化后为空的片段（纯标点、纯空白）不能算有效证据。
        val normalized = trimmed.filter { normalizeForMatch(it).isNotEmpty() }
        val accepted = normalized
            .filter { haystack.contains(normalizeForMatch(it)) }
            .distinct()
            .take(MAX_EVIDENCE)
        val invented = normalized.count { !haystack.contains(normalizeForMatch(it)) }
        val note = buildString {
            append(reason.ifEmpty { "（判定模型未给理由）" })
            if (invented > 0) append("；丢弃 $invented 条非原文片段")
            if (achieved && accepted.isEmpty()) append("；判定声称完成但给不出页面原文证据")
        }
        return JudgeVerdict(achieved && accepted.isNotEmpty(), accepted, note)
    }
}

/**
 * 一次完成判定的结论。
 *
 * @property achieved 任务是否完成（已通过本地证据复核）
 * @property evidence 通过复核的证据片段
 * @property reason 给审计看的一句话（含被丢弃的编造片段数）
 */
data class JudgeVerdict(
    val achieved: Boolean,
    val evidence: List<String>,
    val reason: String,
)
