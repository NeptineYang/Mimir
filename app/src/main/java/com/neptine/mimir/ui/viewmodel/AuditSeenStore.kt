package com.neptine.mimir.ui.viewmodel

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 审计页"上次查看时间"的持久化存储，抽屉徽标的未读口径由它提供。
 *
 * 徽标语义是"未读"：进审计页即清零，之后新写入的高危事件再重新累计。
 * 首次运行没有记录时以当前时间为起点，避免把历史堆积一次性显示在徽标上。
 */
@Singleton
class AuditSeenStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 上次查看时间（毫秒），作为未读统计起点；首帧就必须有值，所以构造期落盘。 */
    private val lastSeenState = MutableStateFlow(
        prefs.getLong(KEY, 0L).takeIf { it > 0L } ?: System.currentTimeMillis().also {
            prefs.edit().putLong(KEY, it).apply()
        },
    )

    /** 对外的只读时间流；范围订阅方在 markSeen 后自动重算未读数。 */
    val lastSeenTs: StateFlow<Long> = lastSeenState.asStateFlow()

    /**
     * 功能：标记审计页已查看到当前时刻（清空未读徽标）
     * 参数：无
     * 返回：无
     */
    fun markSeen() {
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY, now).apply()
        lastSeenState.value = now
    }

    private companion object {
        /** 与界面语言共用同一份偏好文件。 */
        const val PREFS = "mimir_ui"

        /** 上次查看审计页的毫秒时间戳。 */
        const val KEY = "audit_seen_ts"
    }
}
