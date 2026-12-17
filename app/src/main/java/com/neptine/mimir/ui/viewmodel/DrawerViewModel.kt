package com.neptine.mimir.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neptine.mimir.data.db.MimirDatabase
import com.neptine.mimir.device.selfhost.PrivilegeMonitor
import com.neptine.mimir.device.selfhost.PrivilegeStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * 抽屉徽章与在线状态；只读 DAO 现有 observe 查询做展示派生，不新增业务。
 *
 * @property activeCount 进行中任务数（任务入口右侧计数）
 * @property auditAttention 未读审计事件数（审计入口红 badge，进页即清零）
 * @property online 特权服务是否 READY
 */
data class DrawerBadges(
    val activeCount: Int,
    val auditAttention: Int,
    val online: Boolean,
)

/**
 * 功能：为左抽屉提供计数徽章与在线状态
 * 参数：database  Room 库；privilege 特权服务状态机；seen 审计页上次查看时间
 * 返回：无
 *
 * 抽屉挂在 NavHost 之外拿不到页面 VM，所以单独建一个只读 VM；
 * distinctUntilChanged 防止审计追加无关行时抽屉反复重组。
 * 审计徽标只数"上次查看之后"的新事件，看完不清零的旧口径会永远挂着同一个数字。
 */
@HiltViewModel
class DrawerViewModel @Inject constructor(
    database: MimirDatabase,
    privilege: PrivilegeMonitor,
    seen: AuditSeenStore,
) : ViewModel() {

    /** 徽章状态；null 表示首帧尚未到达。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    val badges: StateFlow<DrawerBadges?> = combine(
        database.taskDao().observeActive().map { it.size },
        seen.lastSeenTs.flatMapLatest { since ->
            database.auditDao().countRiskEventsSince(0, AuditOutcomeRules.FAILURES, since)
        },
        privilege.status.map { it == PrivilegeStatus.READY },
    ) { active, attention, online ->
        DrawerBadges(activeCount = active, auditAttention = attention, online = online)
    }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}