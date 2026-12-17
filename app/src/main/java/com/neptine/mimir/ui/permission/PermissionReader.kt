package com.neptine.mimir.ui.permission

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import com.neptine.mimir.device.selfhost.PrivilegeMonitor
import com.neptine.mimir.device.selfhost.PrivilegeStatus
import com.neptine.mimir.service.MimirAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 功能：构造开发者选项页面的跳转意图，并让系统定位到「无线调试」条目
 * 参数：clearTask 是否清掉设置任务（引导页按钮传 true，通知正文传 false）
 * 返回：带定位参数、可直接启动或放进通知 PendingIntent 的意图
 *
 * 无线调试是开发者选项里的二级页面，没有公开的独立入口：SDK 里没有对应的 action 常量，
 * API 37 模拟器上也无法解析。参考实现 Shizuku 的配对指南（AdbPairingTutorialActivity）
 * 同样只跳到开发者选项，并带上这个参数。实测（模拟器 + 小米 13 / HyperOS）：带上参数后
 * 页面会滚动到「无线调试」条目；AOSP 上该条目还会被高亮，小米上未观察到高亮。
 *
 * 引导页的按钮要清掉设置任务：已存在的开发者选项实例不会重新定位到「无线调试」，
 * 只有新实例才应用定位参数（与 Shizuku 一致）。通知正文则不能清：配对进行中清任务
 * 会连带销毁系统的取码对话框，配对码当场失效。
 */
internal fun developerOptionsIntent(clearTask: Boolean = false): Intent {
    val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
        .putExtra(EXTRA_HIGHLIGHT_KEY, HIGHLIGHT_WIRELESS_DEBUGGING)
    return if (clearTask) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    } else {
        intent
    }
}

/** 设置页用于定位某个条目的参数名。 */
private const val EXTRA_HIGHLIGHT_KEY = ":settings:fragment_args_key"

/** 开发者选项里「无线调试」条目的定位标识。 */
private const val HIGHLIGHT_WIRELESS_DEBUGGING = "toggle_adb_wireless"

/** 单项权限的可用状态。 */
enum class PermissionStatus {
    /** 已授予。 */
    GRANTED,

    /** 服务可用但未授权，或功能被系统关闭。 */
    DENIED,

    /** 前置条件不成立（例如 Shizuku 服务没有运行），此时谈不上授权。 */
    UNAVAILABLE,
}

/** 各项权限的读取结果。 */
data class PermissionSnapshot(
    /** 特权服务：配对 + 壳进程是否可用（见 [PrivilegeStatus]）。 */
    val privilege: PermissionStatus,
    val accessibility: PermissionStatus,
    val notifications: PermissionStatus,
    /** 省电策略：已不受电池优化限制（即「无限制」）为 GRANTED。 */
    val battery: PermissionStatus,
    /** 麦克风权限：悬浮球与任务页按住说话共用。 */
    val microphone: PermissionStatus,
)

/**
 * 功能：读取系统权限状态并提供跳转入口
 * 参数：无
 * 返回：无
 *
 * 只读系统状态与发 Intent，不碰 device/ 包——权限是 UI 层能独立回答的问题，
 * 不需要等设备层实现。
 */
@Singleton
class PermissionReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val privilegeMonitor: PrivilegeMonitor,
) {

    /**
     * 功能：读取各项权限的当前状态
     * 参数：无
     * 返回：各项状态快照
     *
     * 读之前先让状态机对齐一次：冷启动时 ViewModel 可能早于 Activity.onStart 读状态，
     * 不刷会拿到"还没配对"的初始值，任务页会短暂显示错误提示。
     */
    fun snapshot(): PermissionSnapshot {
        privilegeMonitor.refresh()
        return PermissionSnapshot(
            privilege = readPrivilege(),
            accessibility = readAccessibility(),
            notifications = readNotifications(),
            battery = readBattery(),
            microphone = readMicrophone(),
        )
    }

    /**
     * 功能：把特权服务的细分状态折成权限两态
     * 参数：status 特权服务的细分状态
     * 返回：已就绪为 GRANTED；缺配对、环境不满足或已断开都为 DENIED
     */
    fun privilegePermission(status: PrivilegeStatus): PermissionStatus =
        if (status == PrivilegeStatus.READY) PermissionStatus.GRANTED else PermissionStatus.DENIED

    /**
     * 功能：打开系统的无障碍服务设置页
     * 参数：无
     * 返回：无
     */
    fun openAccessibilitySettings() {
        startSettingsActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    /**
     * 功能：打开系统 Wi-Fi 设置页
     * 参数：无
     * 返回：无
     *
     * 无线调试必须挂在 WLAN/以太网上，纯蜂窝下系统开关是灰的。
     */
    fun openWifiSettings() {
        startSettingsActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    /**
     * 功能：打开系统的开发者选项并定位到「无线调试」，系统没有该页面时回退
     * 参数：无
     * 返回：无
     *
     * 回退顺序：开发者选项（高亮「无线调试」）→ 关于手机。
     * 最后一级兜住"开发者选项还没打开"的机器：用户需要先在关于手机里连点版本号。
     */
    fun openWirelessDebuggingSettings() {
        startFirstAvailable(
            developerOptionsIntent(clearTask = true),
            Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
        )
    }

    /**
     * 功能：打开系统的省电设置，引导把本应用的省电策略设为「无限制」
     * 参数：无
     * 返回：无
     *
     * 回退顺序：直接询问"是否允许始终在后台运行"的对话框 → 电池优化列表 → 应用信息页。
     * 小米等 ROM 把省电策略放在应用信息页，前两级可能都不生效，所以必须留最后一级。
     */
    fun openBatterySettings() {
        startFirstAvailable(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri()),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri()),
        )
    }

    /**
     * 功能：构造指向本应用的数据地址，供需要 package: 数据的系统设置页使用
     * 参数：无
     * 返回：package:<包名> 形式的 Uri
     */
    private fun packageUri(): Uri = Uri.parse("package:${context.packageName}")

    /**
     * 功能：按优先级依次尝试打开系统页面，第一个成功的之后不再尝试
     * 参数：intents 候选页面意图，按优先级排列
     * 返回：无
     */
    private fun startFirstAvailable(vararg intents: Intent) {
        intents.firstOrNull { startSettingsActivity(it) }
    }

    /**
     * 功能：尝试打开一个系统设置页
     * 参数：intent 目标页面的意图
     * 返回：成功启动为 true；系统没有该页面或拒绝启动时为 false，不向外抛异常
     *
     * 用逐个启动加捕获来兜底，而不是先 resolveActivity：解析结果可能是选择器，
     * 启动时仍会失败；直接捕获启动异常才能知道这一级到底能不能用。
     */
    private fun startSettingsActivity(intent: Intent): Boolean = runCatching {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        Log.w(TAG, "打开系统设置页失败：${intent.action} ${it.message}")
    }.isSuccess

    /**
     * 功能：打开本应用的通知设置页
     * 参数：无
     * 返回：无
     */
    fun openAppNotificationSettings() {
        startSettingsActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }

    /**
     * 功能：读取本应用版本名
     * 参数：无
     * 返回：版本名；读取失败返回 "—"
     *
     * AGP 9 默认关闭 BuildConfig，版本号只能从 PackageManager 取。
     */
    fun appVersion(): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "—"
    }.getOrDefault("—")

    /**
     * 功能：读取特权服务是否可用
     * 参数：无
     * 返回：就绪 → GRANTED；缺配对/环境不满足/已断开 → DENIED
     *
     * 状态由 [PrivilegeMonitor] 统一算，这里只做映射：界面要区分"没配对"还是"没启动"
     * 时读 monitor 的具体状态，而不是从三态里猜。
     */
    private fun readPrivilege(): PermissionStatus = privilegePermission(privilegeMonitor.status.value)

    /**
     * 功能：读取本应用的省电策略是否已不受电池优化限制
     * 参数：无
     * 返回：已在电池优化白名单（即「无限制」）→ GRANTED；否则 DENIED
     *
     * 只读不写：加入白名单必须由用户在系统页面确认，应用不能替用户决定。
     */
    private fun readBattery(): PermissionStatus {
        val manager = context.getSystemService(PowerManager::class.java) ?: return PermissionStatus.DENIED
        return if (manager.isIgnoringBatteryOptimizations(context.packageName)) {
            PermissionStatus.GRANTED
        } else {
            PermissionStatus.DENIED
        }
    }

    /**
     * 功能：读取麦克风权限状态
     * 参数：无
     * 返回：已授予 RECORD_AUDIO → GRANTED；否则 DENIED
     */
    private fun readMicrophone(): PermissionStatus =
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            PermissionStatus.GRANTED
        } else {
            PermissionStatus.DENIED
        }

    /**
     * 功能：读取无障碍服务是否已启用
     * 参数：无
     * 返回：已启用 → GRANTED；否则 DENIED
     *
     * 按 ComponentName 归一化比对，不用字符串包含：包名前缀相同或存在多个同类服务时，
     * 包含判断会把别人的服务误认成自己。
     */
    private fun readAccessibility(): PermissionStatus {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        val self = ComponentName(context, MimirAccessibilityService::class.java)
        val matched = enabled
            .split(':')
            .mapNotNull { ComponentName.unflattenFromString(it) }
            .any { it == self }
        return if (matched) PermissionStatus.GRANTED else PermissionStatus.DENIED
    }

    /**
     * 功能：读取通知权限状态
     * 参数：无
     * 返回：已允许 → GRANTED；否则 DENIED
     *
     * API 33 起 POST_NOTIFICATIONS 是运行时权限；更早版本只看渠道总开关。
     */
    private fun readNotifications(): PermissionStatus {
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val enabled = manager?.areNotificationsEnabled() ?: false
        val permissionGranted = if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return if (enabled && permissionGranted) PermissionStatus.GRANTED else PermissionStatus.DENIED
    }

    private companion object {
        const val TAG = "PermissionReader"
    }
}
