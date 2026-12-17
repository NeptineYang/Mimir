package com.neptine.mimir.ui.viewmodel

import com.neptine.mimir.ui.i18n.tStatic
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.neptine.mimir.device.selfhost.AdbPairingHub
import com.neptine.mimir.device.selfhost.PrivilegeMonitor
import com.neptine.mimir.device.selfhost.PrivilegeStatus
import com.neptine.mimir.device.selfhost.ShellBridge
import com.neptine.mimir.device.selfhost.ShellLauncher
import com.neptine.mimir.data.config.HealthResult
import com.neptine.mimir.data.config.ModelConfigRepository
import com.neptine.mimir.data.config.ModelHealthChecker
import com.neptine.mimir.data.db.dao.ConfigDao
import com.neptine.mimir.data.db.dao.MemorySkillDao
import com.neptine.mimir.data.db.dao.TaskDao
import com.neptine.mimir.data.db.entity.CapabilityEntity
import com.neptine.mimir.device.CapabilityProbe
import com.neptine.mimir.device.DeviceTransport
import com.neptine.mimir.observation.AuditCleanupResult
import com.neptine.mimir.observation.AuditStorageJanitor
import com.neptine.mimir.observation.AuditStorageUsage
import com.neptine.mimir.service.MimirAccessibilityService
import com.neptine.mimir.service.floating.FloatingBubblePrefs
import com.neptine.mimir.ui.onboarding.Onboarding
import com.neptine.mimir.ui.permission.PermissionReader
import com.neptine.mimir.ui.permission.PermissionStatus
import com.neptine.mimir.ui.voice.OfflineAsrEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import javax.inject.Inject



/** 日志标签。 */
private const val TAG = "SettingsViewModel"

/** 一条设备能力探针结果。 */
data class CapabilityRow(
    val probeId: String,
    val passed: Boolean,
    val detail: String,
    val deviceModel: String,
    val checkedAt: Long,
)

/** 模型后端的只读摘要；密钥本体不在库里，只有别名。 */
data class ModelSummary(
    val baseUrl: String,
    val apiKeyAlias: String,
    val plannerModel: String,
    val executorModel: String,
    val reviewerModel: String,
)

/**
 * 按 App 的能力行。
 *
 * @property packageName 包名
 * @property label 应用名
 * @property launchable 当前是否可启动（来自 PackagePort）
 * @property taskTotal 历史任务数
 * @property taskDone 其中成功数
 * @property procedureTotal 配方数
 * @property procedureActive 其中 ACTIVE 配方数
 * @property lastUsedAt 最近一次任务更新时间；没有任务时为 0
 */
data class AppCapabilityItem(
    val packageName: String,
    val label: String,
    val launchable: Boolean,
    val taskTotal: Int,
    val taskDone: Int,
    val procedureTotal: Int,
    val procedureActive: Int,
    val lastUsedAt: Long,
)

/** 设置页状态。 */
data class SettingsUiState(
    val privilege: PermissionStatus,
    val accessibility: PermissionStatus,
    val notifications: PermissionStatus,
    /**
     * 省电策略是否已设为「不受限制」。
     *
     * 系统省电会冻结或断开后台应用的网络，壳进程因此拉不起来或连接中断；
     * 这一项决定「特权服务被系统回收」时，用户能不能照着提示恢复。
     */
    val battery: PermissionStatus,
    /** 麦克风权限：悬浮球按住说话需要。 */
    val microphone: PermissionStatus,
    val capabilities: List<CapabilityRow>,
    val model: ModelSummary?,
    val modelLoaded: Boolean,
    val hasApiKey: Boolean,
    val modelEditing: Boolean,
    val appVersion: String,
    val probing: Boolean,
    val modelSaving: Boolean,
    val modelError: String?,
    val modelTesting: Boolean,
    val modelTestResult: String?,
    /** 首次四步引导是否仍然显示。 */
    val guideVisible: Boolean = false,
    /** 按 App 能力矩阵。 */
    val appMatrix: List<AppCapabilityItem> = emptyList(),
    /** 矩阵是否正在刷新。 */
    val appMatrixLoading: Boolean = false,
    /** 本机可启动应用总数；矩阵为空时说明"有记录才列"而不是"一个都没装"。 */
    val launchableCount: Int = 0,
    /** 可启动列表是否真的读到了；读不到时矩阵行只能标"未知".tStatic()，不能标"不可用".tStatic()。 */
    val launchabilityKnown: Boolean = false,
    /** 端侧语音模型是否正在自检。 */
    val asrTesting: Boolean = false,
    /** 端侧语音模型自检结论。 */
    val asrResult: String? = null,
    /** 审计截图占用；null 表示还没读出来。 */
    val storage: AuditStorageUsage? = null,
    /** 是否正在清理截图。 */
    val storageClearing: Boolean = false,
    /** 最近一次清理结果；用于"已清理"回执。 */
    val storageCleared: AuditCleanupResult? = null,
    /** 无线调试配对自检状态（0.3.5 实验入口）。 */
    val adb: AdbPairingHub.State = AdbPairingHub.State(),
    /** 特权服务的细分状态（配对 / 环境 / 进程），用于给用户一句准确的提示。 */
    val privilegeStatus: PrivilegeStatus = PrivilegeStatus.NEED_PAIR,
    /** 壳进程是否已就绪。 */
    val serviceReady: Boolean = false,
    /** 壳进程启动状态。 */
    val service: ShellServiceState = ShellServiceState(),
    /** 悬浮球总开关；默认开启。 */
    val floatingBubbleEnabled: Boolean = true,
    /** 全局悬浮球开关；默认关闭（跟随 Mimir，划掉任务即隐藏）。 */
    val floatingBubbleGlobal: Boolean = false,
)

/**
 * 特权服务相关的四路状态打包。
 *
 * Kotlin 的 combine 最多只有 5 个流的具名重载，设置页已经用到 5 路，
 * 这里把四个相关流先并成一个，避免落到 Array<Any> 的 vararg 重载上。
 *
 * @property adb 配对状态
 * @property ready 壳进程是否已接入
 * @property service 启动过程状态
 * @property privilegeStatus 细分状态
 */
private data class PrivilegeUiBundle(
    val adb: AdbPairingHub.State,
    val ready: Boolean,
    val service: ShellServiceState,
    val privilegeStatus: PrivilegeStatus,
)

/**
 * 设置页里矩阵、语音自检、存储与悬浮球开关四路状态的打包。
 *
 * 外层 combine 已有 5 路参数上限，把这几路先合成一个数据类，
 * 避免落到 `Array<Any>` 的 vararg 重载上。
 *
 * @property matrix 按 App 能力矩阵状态
 * @property asr 语音自检状态
 * @property storage 存储清理状态
 * @property floatingEnabled 悬浮球总开关
 * @property floatingGlobal 全局悬浮球开关
 */
private data class AuxUiBundle(
    val matrix: MatrixState,
    val asr: AsrTestState,
    val storage: StorageState,
    val floatingEnabled: Boolean,
    val floatingGlobal: Boolean,
)

/**
 * 特权服务（壳进程）的启动状态。
 *
 * @property starting 是否正在拉起
 * @property error 最近一次启动失败的原因，null 表示没失败过
 */
data class ShellServiceState(
    val starting: Boolean = false,
    val error: String? = null,
)

/**
 * 设置页状态持有者。
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val configDao: ConfigDao,
    private val taskDao: TaskDao,
    private val skillDao: MemorySkillDao,
    private val transport: DeviceTransport,
    private val permissions: PermissionReader,
    private val probe: CapabilityProbe,
    private val models: ModelConfigRepository,
    private val healthChecker: ModelHealthChecker,
    private val auditJanitor: AuditStorageJanitor,
    private val shellLauncher: ShellLauncher,
    private val shellBridge: ShellBridge,
    private val privilege: PrivilegeMonitor,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val permissionFlow = MutableStateFlow(permissions.snapshot())
    private val modelFlow = MutableStateFlow(ModelSectionState())
    private val probingFlow = MutableStateFlow(false)
    private val guideFlow = MutableStateFlow(Onboarding.needsGuide(context))
    private val matrixFlow = MutableStateFlow(MatrixState())
    private val asrFlow = MutableStateFlow(AsrTestState())
    private val storageFlow = MutableStateFlow(StorageState())
    private val serviceFlow = MutableStateFlow(ShellServiceState())
    private val floatingFlow = MutableStateFlow(FloatingBubblePrefs.isEnabled(context))
    private val floatingGlobalFlow = MutableStateFlow(FloatingBubblePrefs.isGlobal(context))

    init {
        // 配对可能发生在通知栏（另一个执行者），进页面时先对齐一次真实状态。
        AdbPairingHub.refresh(context)
    }


    /**
     * Shizuku 授权结果的回调；只在实例存活期间注册，onCleared 时移除。
     * 不注册就发起请求，用户授权后界面不会刷新。
     */
    private val shizukuListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        permissionFlow.value = permissions.snapshot()
    }

    /** 页面状态。 */
    val state: StateFlow<SettingsUiState> = combine(
        combine(
            permissionFlow,
            configDao.observeCapabilities(),
            modelFlow,
            probingFlow,
            guideFlow,
        ) { current, capabilities, modelSection, probing, guideVisible ->
            SettingsUiState(
                privilege = current.privilege,
                accessibility = current.accessibility,
                notifications = current.notifications,
                battery = current.battery,
                microphone = current.microphone,
                capabilities = capabilities.map { it.toRow() },
                model = modelSection.summary,
                modelLoaded = modelSection.loaded,
                hasApiKey = modelSection.hasApiKey,
                modelEditing = modelSection.editing,
                appVersion = permissions.appVersion(),
                probing = probing,
                modelSaving = modelSection.saving,
                modelError = modelSection.error,
                modelTesting = modelSection.testing,
                modelTestResult = modelSection.testResult,
                guideVisible = guideVisible,
            )
        },
        combine(
            matrixFlow,
            asrFlow,
            storageFlow,
            floatingFlow,
            floatingGlobalFlow,
        ) { matrix, asr, storage, floatingEnabled, floatingGlobal ->
            AuxUiBundle(matrix, asr, storage, floatingEnabled, floatingGlobal)
        },
        combine(
            AdbPairingHub.state,
            shellBridge.ready,
            serviceFlow,
            privilege.status,
        ) { adb, ready, service, privilegeStatus ->
            PrivilegeUiBundle(adb, ready, service, privilegeStatus)
        },
    ) { base, aux, bundle ->
        base.copy(
            // 特权服务的权限状态由实时状态派生。权限快照只在页面恢复时重读，
            // 壳进程在页面停留期间接入时，快照里的旧结论会让对勾、颜色和按钮停在"未就绪"。
            privilege = permissions.privilegePermission(bundle.privilegeStatus),
            appMatrix = aux.matrix.items,
            appMatrixLoading = aux.matrix.loading,
            launchableCount = aux.matrix.launchableCount,
            launchabilityKnown = aux.matrix.launchabilityKnown,
            asrTesting = aux.asr.testing,
            asrResult = aux.asr.result,
            storage = aux.storage.usage,
            storageClearing = aux.storage.clearing,
            storageCleared = aux.storage.cleared,
            floatingBubbleEnabled = aux.floatingEnabled,
            floatingBubbleGlobal = aux.floatingGlobal,
            adb = bundle.adb,
            serviceReady = bundle.ready,
            service = bundle.service,
            privilegeStatus = bundle.privilegeStatus,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(
                privilege = permissionFlow.value.privilege,
                accessibility = permissionFlow.value.accessibility,
                notifications = permissionFlow.value.notifications,
                battery = permissionFlow.value.battery,
                microphone = permissionFlow.value.microphone,
                capabilities = emptyList(),
                model = null,
                modelLoaded = false,
                hasApiKey = false,
                modelEditing = false,
                appVersion = permissions.appVersion(),
                probing = false,
                modelSaving = false,
                modelError = null,
                modelTesting = false,
                modelTestResult = null,
                guideVisible = guideFlow.value,
                floatingBubbleEnabled = floatingFlow.value,
                floatingBubbleGlobal = floatingGlobalFlow.value,
            ),
        )

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuListener) }
        loadModelConfig()
        refreshAppMatrix()
        refreshStorage()
    }

    /**
     * 功能：执行 P1–P5 探针并把结果落库
     * 参数：无
     * 返回：无
     *
     * 结果按 probe_id 覆盖写入，UI 的 device_capability Flow 会自动刷新，不需要回读。
     */
    fun runCapabilityProbe() {
        if (probingFlow.value) return
        viewModelScope.launch {
            probingFlow.value = true
            try {
                val results = probe.runAll()
                val deviceModel = Build.MODEL.orEmpty()
                val checkedAt = System.currentTimeMillis()
                results.forEach { result ->
                    configDao.upsertCapability(
                        CapabilityEntity(
                            probeId = result.probeId.name,
                            passed = result.passed,
                            detail = result.detail,
                            deviceModel = deviceModel,
                            checkedAt = checkedAt,
                        ),
                    )
                }
            } catch (e: Throwable) {
                Log.e(TAG, "设备探针执行失败", e)
            } finally {
                probingFlow.value = false
            }
        }
    }

    /**
     * 功能：重新读取权限状态
     * 参数：无
     * 返回：无
     */
    fun refreshPermissions() {
        permissionFlow.value = permissions.snapshot()
    }

    /**
     * 功能：打开或关闭悬浮球
     * 参数：enabled 是否启用
     * 返回：无
     *
     * 先落盘再通知无障碍服务即时挂载/移除；无障碍服务尚未连接时只保存偏好，
     * 等无障碍服务重新连接后自动按偏好恢复。
     */
    fun setFloatingBubbleEnabled(enabled: Boolean) {
        FloatingBubblePrefs.setEnabled(context, enabled)
        floatingFlow.value = enabled
        MimirAccessibilityService.instance?.syncFloatingBubble()
    }

    /**
     * 功能：打开或关闭全局悬浮球
     * 参数：global 是否在关闭 Mimir 后仍保留悬浮球
     * 返回：无
     *
     * 仅在总开关开启时可切换；先落盘再通知无障碍服务即时挂载/移除。
     */
    fun setFloatingBubbleGlobal(global: Boolean) {
        FloatingBubblePrefs.setGlobal(context, global)
        floatingGlobalFlow.value = global
        MimirAccessibilityService.instance?.syncFloatingBubble()
    }

    /**
     * 功能：结束首次引导
     * 参数：无
     * 返回：无
     *
     * 完成与跳过都走这里：标记写进独立的偏好文件，下次启动不再自动落在设置页。
     */
    fun completeGuide() {
        Onboarding.markDone(context)
        guideFlow.value = false
    }

    /**
     * 功能：刷新按 App 能力矩阵
     * 参数：无
     * 返回：无
     *
     * 数据来自三处：可启动包列表（能力判断）、任务表的包名聚合（用没用过）、
     * 配方表的包名聚合（有没有经验）。只列有任务或配方记录的 App，
     * 不把整机几百个可启动包铺成一屏。
     */
    fun refreshAppMatrix() {
        if (matrixFlow.value.loading) return
        viewModelScope.launch {
            matrixFlow.value = matrixFlow.value.copy(loading = true)
            val launchable = runCatching { transport.packages.launchablePackages() }
            val launchableSet = launchable.getOrDefault(emptyList()).toSet()
            val known = launchable.isSuccess
            val tasks = runCatching { taskDao.packageStats() }.getOrDefault(emptyList())
            val memories = runCatching { skillDao.packageStats() }.getOrDefault(emptyList())
            val rows = (tasks.map { it.packageName } + memories.map { it.packageName })
                .distinct()
                .map { packageName ->
                    val task = tasks.firstOrNull { it.packageName == packageName }
                    val memory = memories.firstOrNull { it.packageName == packageName }
                    AppCapabilityItem(
                        packageName = packageName,
                        label = labelOf(packageName),
                        launchable = packageName in launchableSet,
                        taskTotal = task?.total ?: 0,
                        taskDone = task?.done ?: 0,
                        procedureTotal = memory?.total ?: 0,
                        procedureActive = memory?.active ?: 0,
                        lastUsedAt = maxOf(task?.lastUsedAt ?: 0L, memory?.lastCreatedAt ?: 0L),
                    )
                }
                .sortedWith(
                    compareByDescending<AppCapabilityItem> { it.lastUsedAt }
                        .thenByDescending { it.taskTotal + it.procedureTotal },
                )
                .take(MAX_MATRIX_ROWS)
            matrixFlow.value = MatrixState(
                items = rows,
                loading = false,
                launchableCount = launchableSet.size,
                launchabilityKnown = known,
            )
        }
    }

    /**
     * 功能：刷新审计截图占用（顺带跑一次过期清理）
     * 参数：无
     * 返回：无
     *
     * 先清理再统计：设置页显示的是清理后的真实占用，用户不必先点一次"清理"才看到变化。
     * 清理与统计都失败时保持 null，界面显示"读取中"，不假装是 0。
     */
    fun refreshStorage() {
        viewModelScope.launch {
            runCatching { auditJanitor.sweep() }
            val usage = runCatching { auditJanitor.usage() }.getOrNull()
            storageFlow.value = storageFlow.value.copy(usage = usage)
        }
    }

    /**
     * 功能：清空已完成任务的审计截图
     * 参数：无
     * 返回：无
     *
     * 进行中的任务由仓库按任务状态保留；清理后重新统计一次，回执里带释放的字节数。
     */
    fun clearScreenshots() {
        if (storageFlow.value.clearing) return
        viewModelScope.launch {
            storageFlow.value = storageFlow.value.copy(clearing = true, cleared = null)
            val result = runCatching { auditJanitor.clear() }.getOrNull()
            val usage = runCatching { auditJanitor.usage() }.getOrNull()
            storageFlow.value = StorageState(usage = usage, clearing = false, cleared = result)
        }
    }

    /**
     * 功能：取应用名
     * 参数：packageName 包名
     * 返回：桌面显示名；应用已卸载或读不到时退回包名
     */
    private fun labelOf(packageName: String): String = runCatching {
        val manager = context.packageManager
        manager.getApplicationLabel(manager.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    /**
     * 功能：拉起壳进程（自建特权通道）
     * 参数：无
     * 返回：无；结果写进 serviceFlow，就绪状态由 ShellBridge 广播
     */
    fun startPrivilegeService() {
        if (serviceFlow.value.starting) return
        serviceFlow.value = ShellServiceState(starting = true)
        viewModelScope.launch {
            val result = shellLauncher.start()
            serviceFlow.value = ShellServiceState(
                starting = false,
                error = result.exceptionOrNull()?.message,
            )
            // 配对失效时 start() 会清掉旧密钥；同步一次特权状态，
            // 界面才能从「已配对」切到「还没配对」而不是两行互相矛盾的提示。
            if (!AdbPairingHub.state.value.paired) privilege.refresh()
        }
    }

    /**
     * 功能：清除已保存的 adb 密钥
     * 参数：无
     * 返回：无
     */
    fun clearAdbKey() {
        AdbPairingHub.clearKey(context)
    }

    /**
     * 功能：打开系统无障碍设置页
     * 参数：无
     * 返回：无
     */
    fun openAccessibilitySettings() {
        permissions.openAccessibilitySettings()
    }

    /**
     * 功能：打开本应用通知设置页
     * 参数：无
     * 返回：无
     */
    fun openNotificationSettings() {
        permissions.openAppNotificationSettings()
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
     * 功能：读取模型后端配置
     * 参数：无
     * 返回：无
     *
     * findModelConfig 是一次性 suspend 查询，没有 Flow；只在进入页面与保存后重读。
     */
    private fun loadModelConfig() {
        viewModelScope.launch {
            val config = configDao.findModelConfig()
            modelFlow.value = modelFlow.value.copy(
                summary = config?.let {
                    ModelSummary(
                        baseUrl = it.baseUrl,
                        apiKeyAlias = it.apiKeyAlias,
                        plannerModel = it.plannerModel,
                        executorModel = it.executorModel,
                        reviewerModel = it.reviewerModel,
                    )
                },
                loaded = true,
                hasApiKey = models.hasApiKey(),
            )
        }
    }

    /**
     * 功能：打开模型配置编辑弹窗
     * 参数：无
     * 返回：无
     */
    fun startModelEdit() {
        modelFlow.value = modelFlow.value.copy(editing = true, error = null)
    }

    /**
     * 功能：关闭模型配置编辑弹窗
     * 参数：无
     * 返回：无
     */
    fun cancelModelEdit() {
        modelFlow.value = modelFlow.value.copy(editing = false, error = null)
    }

    /**
     * 功能：保存模型配置
     * 参数：baseUrl 后端地址；planner/executor/reviewer 模型名；apiKey 密钥（留空表示不修改）
     * 返回：无
     *
     * 密钥写进 EncryptedSharedPreferences，表里只留别名；保存失败把原因回填到弹窗，不静默失败。
     */
    fun saveModel(
        baseUrl: String,
        plannerModel: String,
        executorModel: String,
        reviewerModel: String,
        apiKey: String,
    ) {
        if (modelFlow.value.saving) return
        if (baseUrl.isBlank() || executorModel.isBlank()) {
            modelFlow.value = modelFlow.value.copy(error = "base_url 与 executor 模型名不能为空".tStatic())
            return
        }
        modelFlow.value = modelFlow.value.copy(saving = true, error = null)
        viewModelScope.launch {
            runCatching {
                models.save(
                    baseUrl = baseUrl,
                    plannerModel = plannerModel.ifBlank { executorModel },
                    executorModel = executorModel,
                    reviewerModel = reviewerModel.ifBlank { executorModel },
                    apiKey = apiKey.takeIf { it.isNotBlank() },
                )
            }.onSuccess {
                modelFlow.value = modelFlow.value.copy(saving = false, editing = false)
                loadModelConfig()
            }.onFailure { error ->
                modelFlow.value = modelFlow.value.copy(
                    saving = false,
                    error = error.message ?: "保存失败".tStatic(),
                )
            }
        }
    }

    /**
     * 功能：对已保存的模型后端做一次连通性自检
     * 参数：无
     * 返回：无
     *
     * 只发一条最小请求，用来把"连不上"（地址/密钥/网络）与"答得不好"（模型能力）分开。
     * 结果写在页面上，不落库：它是即时诊断，不是设备能力。
     */
    fun testModel() {
        if (modelFlow.value.testing) return
        modelFlow.value = modelFlow.value.copy(testing = true, testResult = null)
        viewModelScope.launch {
            val result = healthChecker.check()
            val text = when (result) {
                is HealthResult.Success ->
                    "连通正常 · %1\$s · %2\$dms · 回复「%3\$s」".tStatic(result.model, result.latencyMs, result.reply)
                is HealthResult.Failure -> "连通失败 · %1\$s".tStatic(result.reason)
            }
            modelFlow.value = modelFlow.value.copy(testing = false, testResult = text)
        }
    }

    /**
     * 功能：对端侧语音模型做一次加载自检
     * 参数：无
     * 返回：无
     *
     * 与模型后端自检同理：把"模型没打进包里 / 原生库与 ABI 不匹配"与"识别得不准"分开。
     * 加载要数秒，放 IO 线程执行，主线程只收结论。
     */
    fun testAsr() {
        if (asrFlow.value.testing) return
        asrFlow.value = AsrTestState(testing = true)
        viewModelScope.launch(Dispatchers.IO) {
            val text = OfflineAsrEngine.selfCheck(context)
            asrFlow.value = AsrTestState(testing = false, result = text)
        }
    }

    override fun onCleared() {
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuListener) }
        super.onCleared()
    }
}

/**
 * 端侧语音模型的自检状态。
 *
 * @property testing 是否正在加载
 * @property result 自检结论；未跑过为 null
 */
private data class AsrTestState(
    val testing: Boolean = false,
    val result: String? = null,
)

/**
 * 设置页里"模型后端"一段的完整状态。
 *
 * @property summary 已保存的配置摘要
 * @property loaded 是否已读过一次配置
 * @property hasApiKey 是否已保存过密钥
 * @property editing 编辑弹窗是否打开
 * @property saving 是否正在保存
 * @property error 上次保存的错误
 */
private data class ModelSectionState(
    val summary: ModelSummary? = null,
    val loaded: Boolean = false,
    val hasApiKey: Boolean = false,
    val editing: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
    val testing: Boolean = false,
    val testResult: String? = null,
)

/**
 * 按 App 能力矩阵的加载状态。
 *
 * @property items 已聚合的行
 * @property loading 是否正在刷新
 * @property launchableCount 可启动包总数
 * @property launchabilityKnown 可启动列表是否读取成功
 */
private data class MatrixState(
    val items: List<AppCapabilityItem> = emptyList(),
    val loading: Boolean = false,
    val launchableCount: Int = 0,
    val launchabilityKnown: Boolean = false,
)

/**
 * 存储分区的状态。
 *
 * @property usage 当前占用；null 表示还没读出来
 * @property clearing 是否正在清理
 * @property cleared 最近一次清理结果；为空表示没有回执
 */
private data class StorageState(
    val usage: AuditStorageUsage? = null,
    val clearing: Boolean = false,
    val cleared: AuditCleanupResult? = null,
)

/** 矩阵最多展示多少行：按最近使用与用量排序后的前几条，避免铺满整屏。 */
private const val MAX_MATRIX_ROWS = 8

/**
 * 功能：把探针实体转成展示模型
 * 参数：无（扩展函数）
 * 返回：CapabilityRow
 */
private fun CapabilityEntity.toRow(): CapabilityRow = CapabilityRow(
    probeId = probeId,
    passed = passed,
    detail = detail,
    deviceModel = deviceModel,
    checkedAt = checkedAt,
)
