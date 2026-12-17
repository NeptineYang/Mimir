package com.neptine.mimir.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neptine.mimir.data.db.dao.MemorySkillDao
import com.neptine.mimir.data.db.entity.MemorySkillEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 记忆页数据行。
 *
 * 一行对应一份「App × 功能域」经验；正文是自然语言，用户可直接改。
 */
data class SkillRow(
    /** 记忆标识。 */
    val id: String,
    /** 归属包名；全局偏好为 `*`。 */
    val packageName: String,
    /** 列表分组显示用的应用名。 */
    val appLabel: String,
    /** 功能域，如「外卖」「搜索」。 */
    val capability: String,
    /** 人读标题。 */
    val title: String,
    /** 自然语言正文。 */
    val body: String,
    /** 检索触发词。 */
    val triggers: String,
    /** ACTIVE / DISABLED。 */
    val status: String,
    /** 置信度。 */
    val confidence: Double,
    /** 因使用后点错被判定的次数。 */
    val misfiredCount: Int,
    /** 最近一次验证时间（毫秒）。 */
    val lastVerifiedAt: Long,
)

/** 按应用分组的一组记忆。 */
data class SkillGroup(
    /** 包名；全局偏好为 `*`。 */
    val packageName: String,
    /** 分组标题。 */
    val appLabel: String,
    /** 该组内的记忆行。 */
    val rows: List<SkillRow>,
)

/**
 * 记忆页的可编辑草稿。
 *
 * id 为空表示新建；packageName 与 capability 共同决定唯一键，已存在时保存会报错。
 */
data class SkillDraft(
    /** 记忆标识；null 表示新建。 */
    val id: String? = null,
    /** 归属包名；新建全局偏好时填 `*`。 */
    val packageName: String = "",
    /** 功能域。 */
    val capability: String = "",
    /** 标题。 */
    val title: String = "",
    /** 正文。 */
    val body: String = "",
    /** 触发词。 */
    val triggers: String = "",
    /** 是否启用。 */
    val enabled: Boolean = true,
)

/**
 * 记忆页状态。
 */
data class MemoryUiState(
    /** 首帧是否仍在加载。 */
    val loading: Boolean = true,
    /** 按应用分组的记忆。 */
    val groups: List<SkillGroup> = emptyList(),
    /** 生效条数。 */
    val activeCount: Int = 0,
    /** 已停用条数。 */
    val disabledCount: Int = 0,
    /** 正在编辑的草稿；null 表示没有打开编辑器。 */
    val draft: SkillDraft? = null,
    /** 一次性提示（保存成功、唯一键冲突等）。 */
    val message: String? = null,
)

/**
 * 记忆页 ViewModel（设计文档 §2.5.9）。
 *
 * 只读写 `mem_skill`：列表按应用分组，行内可改正文与启停，保存即覆盖同一
 * (包名, 功能域) 的那一份——与 Distiller 的写入语义保持一致。
 */
@HiltViewModel
class MemoryViewModel @Inject constructor(
    private val skillDao: MemorySkillDao,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val draftFlow = MutableStateFlow<SkillDraft?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    /** 应用名缓存：包名 → 展示名，避免每次重组都查 PackageManager。 */
    private val labelCache = mutableMapOf<String, String>()

    val state: StateFlow<MemoryUiState> = combine(
        skillDao.observeAll(),
        draftFlow,
        messageFlow,
    ) { entities, draft, message ->
        val rows = entities.map(::toRow)
        MemoryUiState(
            loading = false,
            groups = groupOf(rows),
            activeCount = rows.count { it.status == STATUS_ACTIVE },
            disabledCount = rows.count { it.status == STATUS_DISABLED },
            draft = draft,
            message = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MemoryUiState(),
    )

    /**
     * 功能：打开新建草稿
     * 参数：无
     * 返回：无
     */
    fun startCreate() {
        draftFlow.value = SkillDraft()
        messageFlow.value = null
    }

    /**
     * 功能：打开编辑草稿
     * 参数：row 被编辑的记忆行
     * 返回：无
     */
    fun startEdit(row: SkillRow) {
        draftFlow.value = SkillDraft(
            id = row.id,
            packageName = row.packageName,
            capability = row.capability,
            title = row.title,
            body = row.body,
            triggers = row.triggers,
            enabled = row.status == STATUS_ACTIVE,
        )
        messageFlow.value = null
    }

    /**
     * 功能：更新当前草稿
     * 参数：draft 最新草稿
     * 返回：无
     */
    fun updateDraft(draft: SkillDraft) {
        draftFlow.value = draft
    }

    /**
     * 功能：关闭编辑器
     * 参数：无
     * 返回：无
     */
    fun cancelDraft() {
        draftFlow.value = null
    }

    /**
     * 功能：保存当前草稿
     * 参数：无
     * 返回：无
     *
     * 新建时先按 (包名, 功能域) 查重：唯一键已存在就提示"同一功能域只能有一份"，
     * 不覆盖别人的内容；编辑时只改正文、标题、触发词与状态。
     */
    fun saveDraft() {
        val draft = draftFlow.value ?: return
        val packageName = draft.packageName.trim()
        val capability = draft.capability.trim()
        if (packageName.isEmpty() || capability.isEmpty() || draft.title.isBlank() ||
            draft.body.isBlank()
        ) {
            messageFlow.value = "包名、功能域、标题与正文都不能为空"
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = runCatching { skillDao.getByKey(packageName, capability) }.getOrNull()
            if (draft.id == null) {
                if (existing != null) {
                    messageFlow.value = "「$packageName · $capability」已有一份，请直接编辑"
                    return@launch
                }
                runCatching {
                    skillDao.insert(
                        MemorySkillEntity(
                            id = UUID.randomUUID().toString(),
                            packageName = packageName,
                            capability = capability,
                            title = draft.title.trim(),
                            body = draft.body.trim(),
                            triggers = draft.triggers.trim(),
                            status = if (draft.enabled) STATUS_ACTIVE else STATUS_DISABLED,
                            confidence = 1.0,
                            lastVerifiedAt = now,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }.onFailure {
                    messageFlow.value = "保存失败：${it.message ?: it.javaClass.simpleName}"
                    return@launch
                }
            } else {
                val current = existing ?: return@launch
                runCatching {
                    skillDao.update(
                        current.copy(
                            title = draft.title.trim(),
                            body = draft.body.trim(),
                            triggers = draft.triggers.trim(),
                            status = if (draft.enabled) STATUS_ACTIVE else STATUS_DISABLED,
                            updatedAt = now,
                        ),
                    )
                }.onFailure {
                    messageFlow.value = "保存失败：${it.message ?: it.javaClass.simpleName}"
                    return@launch
                }
            }
            draftFlow.value = null
            messageFlow.value = "已保存"
        }
    }

    /**
     * 功能：切换某条记忆的启停
     * 参数：row 目标记忆行
     * 返回：无
     */
    fun toggle(row: SkillRow) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            if (row.status == STATUS_ACTIVE) {
                runCatching { skillDao.setStatus(row.id, STATUS_DISABLED, now) }
            } else {
                // 手动开启同时清零误用计数：不清零的话再错一次会立刻触发停用阈值。
                runCatching { skillDao.resetMisfired(row.packageName, row.capability, now) }
            }
        }
    }

    /**
     * 功能：删除某条记忆
     * 参数：row 目标记忆行
     * 返回：无
     */
    fun delete(row: SkillRow) {
        viewModelScope.launch {
            runCatching { skillDao.deleteById(row.id) }
                .onSuccess { messageFlow.value = "已删除「${row.title}」" }
        }
    }

    /**
     * 功能：关闭一次性提示
     * 参数：无
     * 返回：无
     */
    fun dismissMessage() {
        messageFlow.value = null
    }

    /**
     * 功能：把实体转成列表行
     * 参数：entity 记忆实体
     * 返回：带应用名的列表行
     */
    private fun toRow(entity: MemorySkillEntity): SkillRow = SkillRow(
        id = entity.id,
        packageName = entity.packageName,
        appLabel = labelOf(entity.packageName),
        capability = entity.capability,
        title = entity.title,
        body = entity.body,
        triggers = entity.triggers,
        status = entity.status,
        confidence = entity.confidence,
        misfiredCount = entity.misfiredCount,
        lastVerifiedAt = entity.lastVerifiedAt,
    )

    /**
     * 功能：把列表行按应用分组
     * 参数：rows 全部记忆行
     * 返回：全局偏好在最前、其余按应用名排序的分组
     */
    private fun groupOf(rows: List<SkillRow>): List<SkillGroup> = rows
        .groupBy { it.packageName }
        .map { (packageName, groupRows) ->
            SkillGroup(
                packageName = packageName,
                appLabel = labelOf(packageName),
                rows = groupRows.sortedByDescending { it.confidence },
            )
        }
        .sortedWith(compareBy({ it.packageName != GLOBAL_PACKAGE }, { it.appLabel }))

    /**
     * 功能：取包名的展示名
     * 参数：packageName 包名
     * 返回：全局偏好返回固定文案；其余返回应用名，查不到时返回包名
     */
    private fun labelOf(packageName: String): String {
        if (packageName == GLOBAL_PACKAGE) return "全局偏好"
        labelCache[packageName]?.let { return it }
        val label = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
        labelCache[packageName] = label
        return label
    }

    private companion object {
        /** 全局偏好的保留包名。 */
        const val GLOBAL_PACKAGE = "*"

        /** 记忆状态：生效。 */
        const val STATUS_ACTIVE = "ACTIVE"

        /** 记忆状态：已停用。 */
        const val STATUS_DISABLED = "DISABLED"
    }
}
