package com.neptine.mimir.device.selfhost

import android.content.Context
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.neptine.mimir.service.PrivilegeNotifier
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 特权服务的状态机与自启动。
 *
 * 三件事合成一个状态：环境（Wi-Fi / 无线调试）、凭据（是否配对）、进程（binder 是否就绪）。
 * 界面与任务门禁都只读 [status]，不再各自拼判断，避免"设置页说就绪、任务页说没授权"。
 *
 * 自启动只在"已配对 + 环境就绪"时尝试，且带冷却：壳进程被 ROM 杀掉后
 * 每次回到前台都重拉一次是合理的，但连点或频繁切前台不该反复 fork。
 */
@Singleton
class PrivilegeMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bridge: ShellBridge,
    private val launcher: ShellLauncher,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val starting = MutableStateFlow(false)

    private val _status = MutableStateFlow(PrivilegeStatus.NEED_PAIR)

    /** 供界面与任务门禁订阅的状态。 */
    val status: StateFlow<PrivilegeStatus> = _status.asStateFlow()

    /** 是否曾经就绪过——用来区分"从没起来"与"起来了又断了"。 */
    @Volatile
    private var everReady = false

    /** 上次自动拉起的时间，用于冷却。 */
    @Volatile
    private var lastAttemptAt = 0L

    /** 上次已提醒过的状态；只在状态变化时发通知，避免每次网络回调都弹。 */
    @Volatile
    private var lastAdvisedStatus: PrivilegeStatus? = null

    /** 刷新非重入闸门；避免状态回调/页面 onStart/修复按钮同时触发多次磁盘与网络计算。 */
    private val refreshing = AtomicBoolean(false)

    /** 环境变化回调统一回主线程，避免在 binder/网络线程里读系统状态。 */
    private val handler = Handler(Looper.getMainLooper())

    /**
     * Wi-Fi / 以太网出现或消失时重算状态。
     *
     * 只监听传输类型，不要求 INTERNET：连着没有外网的 Wi-Fi 时系统仍允许无线调试，
     * 而 activeNetwork 可能已经是移动数据。
     */
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post { refresh() }
        }

        override fun onLost(network: Network) {
            handler.post { refresh() }
        }
    }

    /**
     * 用户打开/系统关闭无线调试时重算状态。
     *
     * Wi-Fi 断开时 HyperOS 会把 adb_wifi_enabled 清 0；Wi-Fi 恢复后不会自动开回来，
     * 用户重新打开开关时这里能立刻拉起壳进程，不需要切回应用再点一次。
     */
    private val adbSettingObserver = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }
    }

    init {
        registerEnvironment()
        scope.launch {
            bridge.ready.collect { ready ->
                if (ready) {
                    everReady = true
                    _status.value = PrivilegeStatus.READY
                } else if (everReady) {
                    _status.value = PrivilegeStatus.SERVICE_DEAD
                    // 进程被系统回收：应用很可能还在前台，不会再有 onStart，
                    // 所以这里主动补一次拉起；稍等一拍避开回收动作本身。
                    scope.launch {
                        delay(RESTART_DELAY_MS)
                        ensureStarted()
                    }
                } else {
                    _status.value = compute()
                }
                adviseIfNeeded()
            }
        }
    }

    /**
     * 功能：注册网络与无线调试开关监听（进程存活期间一直有效）
     * 参数：无
     * 返回：无
     */
    private fun registerEnvironment() {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager != null) {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            runCatching { manager.registerNetworkCallback(request, networkCallback) }
                .onFailure { Log.w(TAG, "注册网络监听失败：${it.message}") }
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(SETTING_ADB_WIFI_ENABLED),
                false,
                adbSettingObserver,
            )
        }.onFailure { Log.w(TAG, "注册无线调试开关监听失败：${it.message}") }
    }

    /**
     * 功能：按当前环境与凭据重算状态（界面回到前台、用户改过系统设置后调用）
     * 参数：无
     * 返回：无
     */
    fun refresh() {
        if (!refreshing.compareAndSet(false, true)) return
        try {
            // 配对状态由 prefs 决定，和界面是否打开设置页无关：不在这里对齐一次，
            // 用户装完应用直接进任务页时会被误判成"还没配对"。
            AdbPairingHub.refresh(context)
            if (bridge.isReady()) {
                // 壳进程已就绪时不要把旧状态留在 WIRELESS_OFF 上，否则会误发一次提醒。
                _status.value = PrivilegeStatus.READY
            } else if (!starting.value) {
                _status.value = compute()
            }
            adviseIfNeeded()
            // 状态变了顺便尝试自启动：用户刚打开无线调试、或刚配对完成时都能立刻起来。
            ensureStarted()
        } finally {
            refreshing.set(false)
        }
    }

    /**
     * 功能：按状态变化发/收"无线调试被关闭"提醒
     * 参数：无
     * 返回：无
     *
     * 只在状态切换时动作：网络回调与开关回调可能连续触发多次，不能每次都弹。
     * 应用没有 WRITE_SECURE_SETTINGS，也无法在没有 WLAN 关联时打开开关；
     * 通知只负责把用户送到开发者选项，打开后由 [ensureStarted] 自动拉起。
     */
    private fun adviseIfNeeded() {
        val current = _status.value
        if (current == lastAdvisedStatus) return
        lastAdvisedStatus = current
        val notifier = PrivilegeNotifier(context)
        if (current == PrivilegeStatus.WIRELESS_OFF) {
            notifier.wirelessOff()
        } else {
            notifier.cancelWirelessOff()
        }
    }

    /**
     * 功能：尝试拉起壳进程（已就绪、正在拉起、未配对、环境不满足时直接返回）
     * 参数：无
     * 返回：无；结果由 [status] 反映
     */
    fun ensureStarted() {
        if (bridge.isReady() || starting.value) return
        if (!AdbPairingHub.state.value.paired) {
            // 没有密钥时不要把界面留在 SERVICE_DEAD；对齐到 NEED_PAIR，
            // 用户才知道要去重新配对（设置页 / 配对通知）。
            _status.value = compute()
            adviseIfNeeded()
            return
        }
        if (!isWifiConnected() || !isWirelessDebuggingOn()) {
            // 环境不满足时把状态对齐到真实原因（NO_WIFI / WIRELESS_OFF），
            // 否则界面会停在"服务已断开"，点修复也没有反馈。
            _status.value = compute()
            adviseIfNeeded()
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastAttemptAt < RETRY_COOLDOWN_MS) return
        lastAttemptAt = now

        starting.value = true
        _status.value = PrivilegeStatus.STARTING
        scope.launch {
            try {
                val result = launcher.start()
                if (result.isFailure) {
                    Log.w(TAG, "自动拉起失败：${result.exceptionOrNull()?.message}")
                }
            } finally {
                // 放在 finally：抛异常时若不清 starting，状态会永远停在"正在启动"。
                starting.value = false
                if (!bridge.isReady()) _status.value = compute()
            }
        }
    }

    /**
     * 功能：按环境与凭据算状态
     * 参数：无
     * 返回：当前应展示的状态
     */
    private fun compute(): PrivilegeStatus {
        if (bridge.isReady()) return PrivilegeStatus.READY
        if (!isWifiConnected()) return PrivilegeStatus.NO_WIFI
        if (!isWirelessDebuggingOn()) return PrivilegeStatus.WIRELESS_OFF
        if (!AdbPairingHub.state.value.paired) return PrivilegeStatus.NEED_PAIR
        if (everReady) return PrivilegeStatus.SERVICE_DEAD
        return PrivilegeStatus.PAIRED_IDLE
    }

    /**
     * 功能：判断是否连着 Wi-Fi 或以太网
     * 参数：无
     * 返回：存在对应传输类型的网络为 true
     *
     * 不看 activeNetwork：连着没有外网的 Wi-Fi 时，默认网络可能已经切到移动数据，
     * activeNetwork 上没有 WIFI 传输，但系统仍然允许无线调试。用 allNetworks
     * 逐个看传输类型，才和系统的判据一致。
     */
    private fun isWifiConnected(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return manager.allNetworks.any { network ->
            val capabilities = manager.getNetworkCapabilities(network) ?: return@any false
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }

    /**
     * 功能：判断系统「无线调试」开关是否打开
     * 参数：无
     * 返回：打开为 true
     */
    private fun isWirelessDebuggingOn(): Boolean = runCatching {
        Settings.Global.getInt(context.contentResolver, SETTING_ADB_WIFI_ENABLED, 0) == 1
    }.getOrDefault(false)

    private companion object {
        const val TAG = "PrivilegeMonitor"

        /** 系统里控制无线调试的全局开关名。 */
        const val SETTING_ADB_WIFI_ENABLED = "adb_wifi_enabled"

        /** 自动拉起的最小间隔：避免频繁切前台时反复 fork 进程。 */
        const val RETRY_COOLDOWN_MS = 10_000L

        /** 进程死亡后重拉的延迟：让系统把回收动作做完再拉，避免抢锁。 */
        const val RESTART_DELAY_MS = 2_000L
    }
}
