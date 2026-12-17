package com.neptine.mimir.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neptine.mimir.device.selfhost.AdbPairingHub
import com.neptine.mimir.device.selfhost.PrivilegeMonitor
import com.neptine.mimir.device.selfhost.PrivilegeStatus
import com.neptine.mimir.device.selfhost.ShellLauncher
import com.neptine.mimir.service.PrivilegeNotifier
import com.neptine.mimir.ui.permission.PermissionReader
import com.neptine.mimir.ui.permission.PermissionStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 配对引导页的界面状态。
 *
 * @property status 特权服务的细分状态；页面停留期间壳进程接入或断开都会实时反映
 * @property paired 本机是否已持有 adb 密钥（等价于"曾经配对成功"）
 * @property pairing 配对链路是否正在进行
 * @property result 最近一次配对的结果文案；没跑过为 null
 * @property notificationsEnabled 是否允许 Mimir 发通知——配对码只能在通知栏输入
 * @property batteryUnrestricted 省电策略是否已设为「无限制」
 * @property service 壳进程的启动过程状态
 */
data class PairingGuideUiState(
    val status: PrivilegeStatus = PrivilegeStatus.NEED_PAIR,
    val paired: Boolean = false,
    val pairing: Boolean = false,
    val result: String? = null,
    val notificationsEnabled: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val service: ShellServiceState = ShellServiceState(),
)

/** 进入页面或从系统设置返回时需要重读的两项环境条件。 */
private data class Environment(
    val notificationsEnabled: Boolean = false,
    val batteryUnrestricted: Boolean = false,
)

/**
 * 配对引导页的状态持有者。
 *
 * "特权服务没就绪"的原因集中在本页处理：没连 Wi-Fi、通知没开、还没配对、已配对但服务没起来。
 * 设置页与任务页的「去处理 / 去修复」都进入这里，不再各自按状态分支跳转。
 */
@HiltViewModel
class PairingGuideViewModel @Inject constructor(
    private val permissions: PermissionReader,
    private val privilege: PrivilegeMonitor,
    private val shellLauncher: ShellLauncher,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val environmentFlow = MutableStateFlow(Environment())

    private val serviceFlow = MutableStateFlow(ShellServiceState())

    /** 页面状态。 */
    val state: StateFlow<PairingGuideUiState> = combine(
        privilege.status,
        AdbPairingHub.state,
        environmentFlow,
        serviceFlow,
    ) { status, adb, environment, service ->
        PairingGuideUiState(
            status = status,
            paired = adb.paired,
            pairing = adb.busy,
            result = adb.result,
            notificationsEnabled = environment.notificationsEnabled,
            batteryUnrestricted = environment.batteryUnrestricted,
            service = service,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PairingGuideUiState(),
    )

    /**
     * 功能：进入页面或从系统设置返回时对齐环境，并在还没配对时发出配对通知
     * 参数：无
     * 返回：无
     *
     * 配对可能在通知栏里完成，通知权限与省电策略也可能刚在系统里被改过，
     * 所以每次回到本页都重读一遍。配对通知在这里发，不再要求用户多点一次按钮：
     * 进入本页的目的就是配对，通知晚一步出现只会让人以为没有反应。
     */
    fun refresh() {
        AdbPairingHub.refresh(context)
        val snapshot = permissions.snapshot()
        val environment = Environment(
            notificationsEnabled = snapshot.notifications == PermissionStatus.GRANTED,
            batteryUnrestricted = snapshot.battery == PermissionStatus.GRANTED,
        )
        environmentFlow.value = environment
        if (!AdbPairingHub.state.value.paired && environment.notificationsEnabled) {
            PrivilegeNotifier(context).prompt()
        }
    }

    /**
     * 功能：打开系统的无线调试页面（读取配对码的位置）
     * 参数：无
     * 返回：无
     */
    fun openWirelessDebugging() {
        permissions.openWirelessDebuggingSettings()
    }

    /**
     * 功能：打开系统的 Wi-Fi 设置页
     * 参数：无
     * 返回：无
     */
    fun openWifiSettings() {
        permissions.openWifiSettings()
    }

    /**
     * 功能：打开系统的省电设置，引导把省电策略设为「无限制」
     * 参数：无
     * 返回：无
     */
    fun openBatterySettings() {
        permissions.openBatterySettings()
    }

    /**
     * 功能：打开本应用的通知设置页
     * 参数：无
     * 返回：无
     */
    fun openNotificationSettings() {
        permissions.openAppNotificationSettings()
    }

    /**
     * 功能：拉起壳进程，并把失败原因写到页面上
     * 参数：无
     * 返回：无；结果写进 [state] 的 service 字段
     *
     * 自动拉起有冷却时间且不报原因，手动启动要把"为什么没起来"直接给用户看。
     */
    fun startService() {
        if (serviceFlow.value.starting) return
        serviceFlow.value = ShellServiceState(starting = true)
        viewModelScope.launch {
            val result = shellLauncher.start()
            serviceFlow.value = ShellServiceState(
                starting = false,
                error = result.exceptionOrNull()?.message,
            )
            // 配对失效时 start() 会清掉旧密钥；重算一次特权状态，
            // 状态卡才能从「已配对」同步切到「还没配对」，与下方的配对步骤一致。
            if (!AdbPairingHub.state.value.paired) privilege.refresh()
        }
    }
}
