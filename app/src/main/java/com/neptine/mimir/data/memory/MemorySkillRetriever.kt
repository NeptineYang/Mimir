package com.neptine.mimir.data.memory

import com.neptine.mimir.core.contract.MemorySource
import com.neptine.mimir.core.contract.MemoryStatus
import com.neptine.mimir.core.contract.Preference
import com.neptine.mimir.core.contract.PreferenceCategory
import com.neptine.mimir.data.config.ModelConfigRepository
import com.neptine.mimir.data.db.dao.AuditDao
import com.neptine.mimir.data.db.dao.MemorySkillDao
import com.neptine.mimir.data.db.entity.MemorySkillEntity
import com.neptine.mimir.data.remote.ChatMessage
import com.neptine.mimir.data.remote.ChatOptions
import com.neptine.mimir.data.remote.LlmClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 一次误用记账的结果。
 *
 * @property touched 本次确实记上误用的功能域（该步注入过经验）
 * @property disabled 因达到阈值被自动停用的功能域
 */
data class MisfireOutcome(
    /** 记上误用的功能域。 */
    val touched: List<String>,
    /** 被自动停用的功能域。 */
    val disabled: List<String>,
)

/**
 * 记忆 v2 的检索口（设计文档 §2.5.9）。
 *
 * 两步：先用一次便宜模型调用判定「这次任务属于哪个功能域」，再按
 * (包名, 功能域) 本地取那一份 skill。判定结果按 taskId 缓存，每步只读本地库，
 * 不会因为循环决策而重复调用模型。
 *
 * 只在该 App 已有 ACTIVE skill 时才调用模型：没有经验可注入时直接返回 null，
 * 不为空库白花一次调用。
 */
@Singleton
class MemorySkillRetriever @Inject constructor(
    private val llm: LlmClient,
    private val models: ModelConfigRepository,
    private val skillDao: MemorySkillDao,
    private val auditDao: AuditDao,
) {

    /**
     * 已判定的功能域：taskId → capability。
     *
     * 用空串表示"判定为不相关"。不能用 `String?` 作值：ConcurrentHashMap 不允许 null，
     * 而绝大多数 App 在早期根本没有 skill，写入 null 会直接抛 NPE 把任务判死（2026-12-08 实测）。
     */
    private val matched = ConcurrentHashMap<String, String>()

    /**
     * 功能：判定任务属于哪个功能域
     * 参数：taskId 任务标识（作缓存键）；taskInput 任务原话；packageName 目标包名
     * 返回：功能域；该包没有 ACTIVE 经验、或模型判定不相关时返回 null
     *
     * 同一任务多次调用只会在第一次真正请求模型。缓存超过容量时整体清空，
     * 避免长期运行后按 taskId 无限增长。
     */
    suspend fun matchCapability(taskId: String, taskInput: String, packageName: String): String? {
        matched[taskId]?.let { return it.ifEmpty { null } }
        val available = runCatching { skillDao.activeForPackage(packageName) }
            .getOrDefault(emptyList())
            .filter { it.capability != CAPABILITY_PREFERENCE }
            .map { it.capability }
        val result = if (available.isEmpty()) {
            ""
        } else {
            askCapability(taskInput, packageName, available).orEmpty()
        }
        if (matched.size >= MAX_CACHED_TASKS) matched.clear()
        matched[taskId] = result
        return result.ifEmpty { null }
    }

    /**
     * 功能：给"用了这份经验但点错了"记账
     * 参数：taskId 任务标识；stepIndex 步序（1 起，与审计 step_idx 一致）；packageName 目标包名
     * 返回：本次被记一次误用的功能域；该步没有注入过经验时为空
     *
     * 只在该步确实注入过 skill 时计数：没注入就没有归因依据。
     * 达到阈值后直接置 DISABLED；不做自动恢复，由用户在记忆页手动开启。
     */
    suspend fun recordMisfire(taskId: String, stepIndex: Int, packageName: String): MisfireOutcome {
        val used = runCatching { auditDao.skillUsagesAtStep(taskId, stepIndex) }
            .getOrDefault(emptyList())
            .mapNotNull { value ->
                value.takeIf { it.startsWith(SKILL_PREFIX) }
                    ?.removePrefix(SKILL_PREFIX)
                    ?.takeIf { it.isNotBlank() }
            }
            .distinct()
        if (used.isEmpty()) return MisfireOutcome(emptyList(), emptyList())

        val now = System.currentTimeMillis()
        val touched = mutableListOf<String>()
        val disabled = mutableListOf<String>()
        used.forEach { capability ->
            val bumped = runCatching {
                skillDao.incrementMisfiredByKey(packageName, capability, now)
            }.getOrDefault(0)
            if (bumped <= 0) return@forEach
            touched += capability
            val skill = runCatching { skillDao.getByKey(packageName, capability) }.getOrNull()
            if (skill != null && skill.status == STATUS_ACTIVE &&
                skill.misfiredCount >= DISABLE_AFTER_MISFIRES
            ) {
                val switched = runCatching {
                    skillDao.setStatus(skill.id, STATUS_DISABLED, now)
                }.getOrDefault(0)
                if (switched > 0) disabled += capability
            }
        }
        return MisfireOutcome(touched, disabled)
    }

    /**
     * 功能：取全局偏好（注入 Planner）
     * 参数：无
     * 返回：偏好契约对象；没有启用的全局偏好时返回 null
     *
     * 偏好与 skill 存在同一张表里，用 (package='*', capability='PREFERENCE') 区分；
     * Planner 只消费这一条，不再按 App 分表。
     */
    suspend fun preference(): Preference? {
        val skill = runCatching { skillDao.getByKey(GLOBAL_PACKAGE, CAPABILITY_PREFERENCE) }
            .getOrNull() ?: return null
        if (skill.status != STATUS_ACTIVE || skill.body.isBlank()) return null
        return Preference(
            id = skill.id,
            scope = null,
            category = PreferenceCategory.GENERAL,
            subject = null,
            title = skill.title,
            content = skill.body,
            value = "",
            confidence = skill.confidence,
            source = MemorySource.AUTO,
            status = MemoryStatus.ACTIVE,
            hitCount = skill.injectedCount,
            lastUsedAt = 0L,
            createdAt = skill.createdAt,
        )
    }

    /**
     * 功能：把某条记忆的误用次数归零并恢复生效
     * 参数：packageName 包名；capability 功能域
     * 返回：是否更新到记录
     *
     * 用户在记忆页手动开启时调用：不清零的话，再错一次会立刻触发停用阈值。
     */
    suspend fun resetMisfire(packageName: String, capability: String): Boolean =
        runCatching {
            skillDao.resetMisfired(packageName, capability, System.currentTimeMillis())
        }.getOrDefault(0) > 0

    /**
     * 功能：拼出要注入 prompt 的经验文本
     * 参数：packageName 目标包名；capability 已判定的功能域（可为 null）
     * 返回：经验正文；没有可注入内容时返回空串
     *
     * 只取一份 skill：功能域已由任务原话判定，同一 App 的其他功能域不该混进来。
     * 全局偏好不在这里注入——它改的是"做什么"，由 Planner 的偏好通道负责。
     */
    suspend fun render(packageName: String, capability: String?): String {
        if (capability.isNullOrBlank()) return ""
        val skill = runCatching { skillDao.getByKey(packageName, capability) }.getOrNull() ?: return ""
        if (skill.status != STATUS_ACTIVE || skill.body.isBlank()) return ""
        return buildString {
            appendLine("【${skill.title}】（置信度 ${formatConfidence(skill.confidence)}）")
            append(skill.body.trim())
        }.trim().take(MAX_TEXT)
    }

    /**
     * 功能：调用模型从已知功能域里选一个
     * 参数：taskInput 任务原话；packageName 包名；capabilities 该包已有的功能域
     * 返回：选中的功能域；判定不相关或输出不可解析时返回 null
     */
    private suspend fun askCapability(
        taskInput: String,
        packageName: String,
        capabilities: List<String>,
    ): String? {
        val model = models.resolve(ModelConfigRepository.ModelRole.REVIEWER)
            ?: models.resolve(ModelConfigRepository.ModelRole.EXECUTOR)
            ?: return null
        val response = llm.chat(
            baseUrl = model.baseUrl,
            apiKey = model.apiKey,
            model = model.model,
            messages = listOf(
                ChatMessage(role = "system", content = SYSTEM_PROMPT),
                ChatMessage(
                    role = "user",
                    content = "任务：$taskInput\n目标 App：$packageName\n" +
                        "可选功能域：${capabilities.joinToString("、")}",
                ),
            ),
            options = ChatOptions(reasoningEffort = "low", maxTokens = MAX_TOKENS, forceJson = true),
        )
        val raw = response.choices.firstOrNull()?.message?.content.orEmpty()
        val value = runCatching {
            Json.parseToJsonElement(raw).jsonObject["capability"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        return value?.takeIf { capabilities.contains(it) }
    }

    /**
     * 功能：把置信度格式化为一位小数
     * 参数：value 置信度
     * 返回：如 "0.6"
     */
    private fun formatConfidence(value: Double): String =
        ((value * 10).toInt() / 10.0).toString()

    private companion object {
        /** 全局偏好的保留包名。 */
        const val GLOBAL_PACKAGE = "*"

        /** 全局偏好的保留功能域，不参与任务匹配。 */
        const val CAPABILITY_PREFERENCE = "PREFERENCE"

        /** 记忆状态：生效。 */
        const val STATUS_ACTIVE = "ACTIVE"

        /** 记忆状态：已停用（误用达到阈值）。 */
        const val STATUS_DISABLED = "DISABLED"

        /** 注入审计里表示"记忆 v2 功能域"的前缀。 */
        const val SKILL_PREFIX = "skill|"

        /** 误用达到该次数即自动停用。 */
        const val DISABLE_AFTER_MISFIRES = 2

        /** 单份注入文本上限（字符）。 */
        const val MAX_TEXT = 300

        /** 模型输出上限。 */
        const val MAX_TOKENS = 80

        /** 判定缓存容量；超过后整体清空。 */
        const val MAX_CACHED_TASKS = 64

        /** 判定提示词：只能从给定列表里选。 */
        val SYSTEM_PROMPT = """
            你要判断一次手机操作任务属于哪个功能域，只能从用户给出的「可选功能域」里选一个。
            判断依据是任务要做的事，不是 App 名。都不相关时返回 null。

            只输出 JSON，不要解释：
            {"capability":"外卖"}
            或
            {"capability":null}
        """.trimIndent()
    }
}
