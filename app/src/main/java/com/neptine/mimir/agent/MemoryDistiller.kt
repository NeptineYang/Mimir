package com.neptine.mimir.agent

import com.neptine.mimir.core.contract.TaskPlan
import com.neptine.mimir.core.contract.TaskState
import com.neptine.mimir.data.config.ModelConfigRepository
import com.neptine.mimir.data.db.dao.AuditDao
import com.neptine.mimir.data.db.dao.MemorySkillDao
import com.neptine.mimir.data.db.dao.TaskDao
import com.neptine.mimir.data.db.entity.AuditEntity
import com.neptine.mimir.data.db.entity.MemorySkillEntity
import com.neptine.mimir.data.db.entity.TaskEntity
import com.neptine.mimir.data.memory.AppVersionReader
import com.neptine.mimir.data.memory.MemorySkillRules
import com.neptine.mimir.data.remote.ChatMessage
import com.neptine.mimir.data.remote.ChatOptions
import com.neptine.mimir.data.remote.LlmClient
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 记忆提炼器（设计文档 §2.5.9）。
 *
 * 任务成功结束后，用一次便宜的文本模型调用，把轨迹提炼成一份「App × 功能域」的使用经验，
 * 写进 `mem_skill`。与旧配方写入的区别：
 * - 输出是自然语言 body，人可读可改；不存动作序列、坐标与元素编号。
 * - 同一 (包名, 功能域) 只有一份：存在则重写，不追加。
 * - 大多数任务不产出记忆：一次性操作、无复用价值、找不到轨迹依据时直接跳过。
 *
 * 纯规则（功能域归一、JSON 解析、证据校验）在 [MemorySkillRules]，本类只负责
 * 模型调用与持久化；独立应用级作用域，不占任务协程。
 */
@Singleton
class MemoryDistiller @Inject constructor(
    private val llm: LlmClient,
    private val models: ModelConfigRepository,
    private val taskDao: TaskDao,
    private val auditDao: AuditDao,
    private val skillDao: MemorySkillDao,
    private val versions: AppVersionReader,
    private val audit: AuditRecorder,
) {

    /** 应用级作用域：提炼不阻塞任务收尾，进程退出即结束。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 功能：异步安排一次记忆提炼
     * 参数：taskId 任务标识
     * 返回：无
     *
     * 只对 `DONE` / `DONE_READBACK` 生效；重复调用由"同一功能域重写"保证幂等。
     */
    fun schedule(taskId: String) {
        scope.launch { runCatching { distill(taskId) } }
    }

    /**
     * 功能：提炼并写入一份记忆
     * 参数：taskId 任务标识
     * 返回：无；结果通过审计事件表达
     */
    suspend fun distill(taskId: String) {
        val task = taskDao.findById(taskId)
        if (task == null) {
            android.util.Log.w("MemoryDistiller", "任务不存在，跳过提炼 task=$taskId")
            return
        }
        val state = runCatching { TaskState.valueOf(task.state) }.getOrNull() ?: return
        if (state != TaskState.DONE && state != TaskState.DONE_READBACK) {
            audit.recordSystemEvent(task, SKIPPED, "终态 ${task.state} 不写记忆")
            return
        }

        val steps = runCatching { auditDao.recentSteps(taskId, MAX_STEPS) }
            .getOrDefault(emptyList())
            .reversed()
        if (steps.isEmpty()) {
            audit.recordSystemEvent(task, SKIPPED, "没有可读的执行轨迹")
            return
        }
        // 规则闸门先于模型判断：只有确认动作达到 2 步才可能值得记，
        // 「打开设置看一眼」这类一次性操作直接跳过，不交给模型随机决定。
        val confirmed = steps.count { it.outcome == OUTCOME_CONFIRMED }
        if (confirmed < MIN_CONFIRMED_STEPS) {
            audit.recordSystemEvent(task, SKIPPED, "确认动作只有 $confirmed 步，属于一次性操作")
            return
        }

        // 使用了且成功 → 回写验证时间与置信度；这是"用后反馈"的正向一半，
        // 没有它，记忆的验证时间会永远停在写入时刻。
        confirmUsage(task)

        val plan = runCatching { TaskPlanCodec.decode(task.planJson) }.getOrNull()
        when (val result = runCatching { ask(task, plan, steps) }.getOrNull()) {
            is AskResult.Draft -> {
                val draft = result.value
                if (!MemorySkillRules.evidenceHolds(draft.evidence, haystackOf(steps))) {
                    audit.recordSystemEvent(task, SKIPPED, "经验找不到轨迹依据：${draft.evidence.joinToString("、")}")
                    return
                }
                persist(task, draft)
            }
            is AskResult.Skip -> audit.recordSystemEvent(task, SKIPPED, result.reason)
            null -> audit.recordSystemEvent(task, SKIPPED, "提炼调用失败")
        }
    }

    /**
     * 功能：调用模型提炼一份经验
     * 参数：task 任务行；plan 计划（可为空）；steps 执行轨迹
     * 返回：候选经验，或跳过原因
     *
     * 用 REVIEWER 角色（通常配便宜文本模型），未配置时退回 EXECUTOR；
     * 不带截图：经验只需要轨迹文本，视觉调用会白花一倍成本。
     * 跳过原因要区分「模型判断不需要」与「输出不合规」：混在一起会让"记忆为什么不长"无法排查。
     */
    private suspend fun ask(
        task: TaskEntity,
        plan: TaskPlan?,
        steps: List<AuditEntity>,
    ): AskResult {
        val model = models.resolve(ModelConfigRepository.ModelRole.REVIEWER)
            ?: models.resolve(ModelConfigRepository.ModelRole.EXECUTOR)
            ?: return AskResult.Skip("没有可用的模型")
        val response = llm.chat(
            baseUrl = model.baseUrl,
            apiKey = model.apiKey,
            model = model.model,
            messages = listOf(
                ChatMessage(role = "system", content = SYSTEM_PROMPT),
                ChatMessage(role = "user", content = userPrompt(task, plan, steps)),
            ),
            options = ChatOptions(reasoningEffort = "low", maxTokens = MAX_TOKENS, forceJson = true),
        )
        val raw = response.choices.firstOrNull()?.message?.content.orEmpty()
        if (raw.isBlank()) return AskResult.Skip("模型返回空")

        val draft = MemorySkillRules.parseDraft(raw, task.packageName)
        if (draft != null) return AskResult.Draft(draft)
        return if (raw.contains("\"worthy\":false") || raw.contains("\"worthy\": false")) {
            AskResult.Skip("模型判断本次不需要记忆")
        } else {
            AskResult.Skip("模型输出不合规")
        }
    }

    /**
     * 提炼结果：要么是候选经验，要么是一个可解释的跳过原因。
     */
    internal sealed interface AskResult {
        /** 模型给出了可写入的候选经验。 */
        data class Draft(val value: MemorySkillRules.SkillDraft) : AskResult

        /** 本次不写，reason 写进审计。 */
        data class Skip(val reason: String) : AskResult
    }

    /**
     * 功能：拼接轨迹文本，供证据校验使用
     * 参数：steps 执行轨迹
     * 返回：每步的目标文本、子目标与结果拼成的长字符串
     */
    private fun haystackOf(steps: List<AuditEntity>): String = steps.joinToString("\n") { step ->
        "${step.targetText.orEmpty()} ${step.subGoal} ${step.result.orEmpty()}"
    }

    /**
     * 功能：回写本次任务成功使用过的记忆
     * 参数：task 已到终态的任务
     * 返回：无
     *
     * 注入时审计记的是 `skill|<功能域>`；这里按它找到对应记忆，
     * 更新验证时间并小幅提升置信度。没有注入过任何记忆时什么都不做。
     */
    private suspend fun confirmUsage(task: TaskEntity) {
        val used = runCatching { auditDao.skillUsagesOf(task.taskId) }.getOrDefault(emptyList())
            .mapNotNull { value ->
                value.takeIf { it.startsWith(SKILL_PREFIX) }
                    ?.removePrefix(SKILL_PREFIX)
                    ?.takeIf { it.isNotBlank() }
            }
            .distinct()
        if (used.isEmpty()) return

        val now = System.currentTimeMillis()
        val confirmed = used.filter { capability ->
            runCatching {
                skillDao.markVerified(task.packageName, capability, now, CONFIDENCE_GAIN)
            }.getOrDefault(0) > 0
        }
        if (confirmed.isNotEmpty()) {
            audit.recordSystemEvent(
                task = task,
                outcome = CONFIRMED,
                result = "使用成功，已更新验证时间：${confirmed.joinToString("、")}",
            )
        }
    }

    /**
     * 功能：把候选经验写入 mem_skill
     * 参数：task 任务行；draft 候选经验
     * 返回：无
     *
     * 同一 (包名, 功能域) 已存在时重写整份：正文、触发词、版本与验证时间一起更新，
     * 置信度按次累加但不超过 1.0；不存在时新建，初值 0.6。
     */
    private suspend fun persist(task: TaskEntity, draft: MemorySkillRules.SkillDraft) {
        val now = System.currentTimeMillis()
        val versionCode = versions.versionCodeOf(draft.packageName).toLong()
        val existing = skillDao.getByKey(draft.packageName, draft.capability)

        if (existing == null) {
            skillDao.insert(
                MemorySkillEntity(
                    id = UUID.randomUUID().toString(),
                    packageName = draft.packageName,
                    capability = draft.capability,
                    title = draft.title,
                    body = draft.body,
                    triggers = draft.triggers,
                    status = STATUS_ACTIVE,
                    confidence = CONFIDENCE_INITIAL,
                    appVersionCode = versionCode,
                    lastVerifiedAt = now,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            audit.recordSystemEvent(
                task = task,
                outcome = WRITTEN,
                result = "新建「${draft.title}」（${draft.capability}），置信度 $CONFIDENCE_INITIAL",
            )
            return
        }

        // 内容没有实质变化时不涨置信度、不改标题：模型每次措辞都会变，
        // 若按"每次重写"计数，置信度会被重复提炼推到虚高，检索排序随之失真。
        val changed = MemorySkillRules.similarity(existing.body, draft.body) < SAME_CONTENT_RATIO
        val confidence = if (changed) {
            (existing.confidence + CONFIDENCE_STEP).coerceAtMost(1.0)
        } else {
            existing.confidence
        }
        skillDao.update(
            existing.copy(
                title = if (changed) draft.title else existing.title,
                body = draft.body,
                triggers = draft.triggers,
                confidence = confidence,
                appVersionCode = versionCode,
                lastVerifiedAt = now,
                updatedAt = now,
            ),
        )
        audit.recordSystemEvent(
            task = task,
            outcome = WRITTEN,
            result = if (changed) {
                "合并「${draft.title}」（${draft.capability}），置信度 $confidence"
            } else {
                "内容未变，仅更新验证时间（${draft.capability}），置信度 $confidence"
            },
        )
    }

    /**
     * 功能：构造提炼的用户提示
     * 参数：task 任务行；plan 计划（可为空）；steps 执行轨迹
     * 返回：用户提示文本
     */
    private fun userPrompt(task: TaskEntity, plan: TaskPlan?, steps: List<AuditEntity>): String {
        val subtasks = plan?.subtasks?.joinToString("；") { it.objective }.orEmpty()
        val trace = steps.joinToString("\n") { step ->
            "${step.stepIndex + 1}. ${step.actionKind} | 目标「${step.targetText.orEmpty()}」" +
                " | ${step.outcome} | ${step.subGoal} | ${step.result.orEmpty()}"
        }
        return buildString {
            appendLine("任务原话：${task.inputText}")
            appendLine("目标 App：${task.packageName}")
            appendLine("终态：${task.state}")
            if (subtasks.isNotEmpty()) appendLine("计划子目标：$subtasks")
            appendLine("执行轨迹：")
            append(trace)
        }
    }

    private companion object {
        /** 审计事件：写入成功（新建或合并）。 */
        const val WRITTEN = "MEMORY_SKILL_WRITTEN"

        /** 审计事件：使用成功并回写验证时间。 */
        const val CONFIRMED = "MEMORY_SKILL_CONFIRMED"

        /** 注入审计里表示"记忆 v2 功能域"的前缀。 */
        const val SKILL_PREFIX = "skill|"

        /** 使用成功时的置信度增量。 */
        const val CONFIDENCE_GAIN = 0.05

        /** 审计事件：本次没有可写入的经验。 */
        const val SKIPPED = "MEMORY_SKILL_SKIPPED"

        /** 记忆状态：生效。 */
        const val STATUS_ACTIVE = "ACTIVE"

        /** 自动提炼的初始置信度。 */
        const val CONFIDENCE_INITIAL = 0.6

        /** 每次重写合并的置信度增量。 */
        const val CONFIDENCE_STEP = 0.1

        /** 正文相似度阈值：达到即视为同义重写，不涨置信度、不改标题。 */
        const val SAME_CONTENT_RATIO = 0.8

        /** 轨迹条数上限：够覆盖探索段，又不至于撑爆 prompt。 */
        const val MAX_STEPS = 18

        /** 审计结果值：动作成功。 */
        const val OUTCOME_CONFIRMED = "CONFIRMED"

        /** 值得记的最小确认动作步数：低于此值视为一次性操作。 */
        const val MIN_CONFIRMED_STEPS = 2

        /** 模型输出上限。 */
        const val MAX_TOKENS = 700

        /** 提炼提示词：宁缺毋滥、不写坐标、必须给依据。 */
        val SYSTEM_PROMPT = """
            你是手机任务的经验提炼器。从一次已经成功的任务轨迹里，提炼出"下次做同类任务时值得先看一眼"的经验。

            只写这三类内容：
            1. 入口在哪（例如「领券入口通常在店铺页顶部横幅」）。
            2. 操作顺序或前置条件（例如「要先选规格才能加购」）。
            3. 易错点（例如「结算按钮在页面底部，需要下滑」）。

            不要写：坐标、元素编号、本次的具体店名或商品名、通用常识、以及在轨迹里找不到依据的猜测。

            宁缺毋滥：一次任务最多输出一份经验；如果这次只是"打开 App 看一眼"这种下次不需要经验的操作，worthy 必须为 false。

            功能域只能用下列词之一：外卖、团购、电影、搜索、发消息、设置、支付、其他。
            如果都不贴切，选最接近的一个，不要自创。

            只输出 JSON，不要解释：
            {"worthy":true,"capability":"外卖","title":"美团 · 点外卖","body":"入口：…\n关键步骤：…\n注意：…","triggers":"点外卖,订餐","evidence":["我的","去结算"]}
            evidence 必须是轨迹里真实出现过的目标文本或步骤摘要片段，至少一条。
        """.trimIndent()
    }
}
