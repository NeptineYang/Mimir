package com.neptine.mimir.ui.screen

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.device.selfhost.PrivilegeStatus
import com.neptine.mimir.observation.AuditCleanupResult
import com.neptine.mimir.observation.AuditStorageUsage
import com.neptine.mimir.ui.component.BlackCard
import com.neptine.mimir.ui.component.ConfirmCard
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.KeyValueRow
import com.neptine.mimir.ui.component.MimirHairline
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.MimirSheet
import com.neptine.mimir.ui.component.MimirSwitch
import com.neptine.mimir.ui.component.Mascot
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.MonoLabel
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.SectionBlock
import com.neptine.mimir.ui.component.SegmentedProgress
import com.neptine.mimir.ui.component.SheetField
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.TextActionButton
import com.neptine.mimir.ui.i18n.LanguagePrefs
import com.neptine.mimir.ui.i18n.UiLanguage
import com.neptine.mimir.ui.i18n.UiLanguageState
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.permission.PermissionStatus
import com.neptine.mimir.ui.permission.privilegeStatusDetail
import com.neptine.mimir.ui.permission.privilegeStatusText
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.theme.MimirType
import com.neptine.mimir.ui.viewmodel.AppCapabilityItem
import com.neptine.mimir.ui.viewmodel.CapabilityRow
import com.neptine.mimir.ui.viewmodel.SettingsUiState
import com.neptine.mimir.ui.viewmodel.SettingsViewModel
import com.neptine.mimir.ui.viewmodel.formatBytes
import com.neptine.mimir.ui.viewmodel.formatTime
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** 存储总量上限：与自动清理规则同口径（300 MB）。 */
private const val STORAGE_CAP_BYTES = 300L * 1024 * 1024

/**
 * 功能：设置页——设备控制面板：引导黑卡 + 权限 + 特权/模型/语音/存储/能力/矩阵
 * 参数：无
 * 返回：无
 *
 * 分节全部展开成长页：设置是"扫一遍确认状态"的地方，折叠会把状态藏起来。
 * 语言切换常驻页眉右侧。
 *
 * 参数：onOpenPairingGuide 进入配对引导页——特权服务的修复入口统一指向那里
 */
@Composable
fun SettingsScreen(onOpenPairingGuide: () -> Unit) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { viewModel.refreshPermissions() }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { viewModel.refreshPermissions() }

    // 从系统设置页返回时立即刷新，不需要用户手动下拉。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
        viewModel.refreshAppMatrix()
    }

    // 语言切换后重算权限与能力矩阵里的派生文案，避免页面上残留旧语言
    LaunchedEffect(UiLanguageState.current) {
        viewModel.refreshPermissions()
        viewModel.refreshAppMatrix()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MimirSpacing.page),
    ) {
        MimirPageHeader(
            title = "设置".t(),
            trailing = { LanguageSwitch() },
        )

        val onOpenNotifications = {
            if (Build.VERSION.SDK_INT >= 33 && state.notifications != PermissionStatus.GRANTED) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.openNotificationSettings()
            }
        }

        if (state.guideVisible) {
            OnboardingCard(
                state = state,
                onFixPrivilege = onOpenPairingGuide,
                onOpenAccessibility = viewModel::openAccessibilitySettings,
                onOpenNotifications = onOpenNotifications,
                onEditModel = viewModel::startModelEdit,
                onDone = viewModel::completeGuide,
            )
        }

        PermissionSection(
            state = state,
            onFixPrivilege = onOpenPairingGuide,
            onOpenAccessibility = viewModel::openAccessibilitySettings,
            onOpenNotifications = onOpenNotifications,
            onOpenBattery = viewModel::openBatterySettings,
        )

        PrivilegeSection(
            state = state,
            onOpenPairingGuide = onOpenPairingGuide,
            onStartService = viewModel::startPrivilegeService,
            onClearKey = viewModel::clearAdbKey,
        )

        ModelSection(
            state = state,
            onEdit = viewModel::startModelEdit,
            onDismissEdit = viewModel::cancelModelEdit,
            onSave = viewModel::saveModel,
            onTest = viewModel::testModel,
        )

        AsrSection(state = state, onTest = viewModel::testAsr)

        FloatingBubbleSection(
            state = state,
            onToggleEnabled = { enabled ->
                viewModel.setFloatingBubbleEnabled(enabled)
                if (enabled && state.microphone != PermissionStatus.GRANTED) {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onToggleGlobal = viewModel::setFloatingBubbleGlobal,
            onOpenAccessibility = viewModel::openAccessibilitySettings,
            onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
        )

        StorageSection(
            usage = state.storage,
            clearing = state.storageClearing,
            cleared = state.storageCleared,
            onClear = viewModel::clearScreenshots,
        )

        CapabilitySection(
            capabilities = state.capabilities,
            probing = state.probing,
            onRunProbe = viewModel::runCapabilityProbe,
        )

        AppMatrixSection(
            state = state,
            onRefresh = viewModel::refreshAppMatrix,
        )

        Spacer(modifier = Modifier.height(MimirSpacing.section))
        Text(
            text = "Mimir %1\$s · build %2\$d · Apache-2.0".t(state.appVersion, buildCode()),
            style = MimirType.Brand,
            color = colors.muted,
        )
        Spacer(modifier = Modifier.height(MimirSpacing.huge))
    }
}

/**
 * 功能：读取本机 versionCode 供页脚展示
 * 参数：无
 * 返回：versionCode；读不到时为 0
 */
@Composable
private fun buildCode(): Long {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        }.getOrDefault(0L)
    }
}

/**
 * 功能：页眉右侧的语言切换（中文 / EN 文字按钮）
 * 参数：无
 * 返回：无
 *
 * 语言是"看得懂才找得到"的前提，放在页眉常驻，不藏进分节。
 */
@Composable
private fun LanguageSwitch() {
    val colors = LocalMimirColors.current
    val context = LocalContext.current
    val language = UiLanguageState.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "中文",
            style = MaterialTheme.typography.labelLarge,
            color = if (language == UiLanguage.ZH) colors.ink else colors.muted,
            modifier = Modifier
                .clip(RoundedCornerShape(MimirRadius.pill))
                .clickable { selectLanguage(context, UiLanguage.ZH) }
                .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xs),
        )
        Text(text = "/", style = MaterialTheme.typography.labelLarge, color = colors.muted)
        Text(
            text = "EN",
            style = MaterialTheme.typography.labelLarge,
            color = if (language == UiLanguage.EN) colors.ink else colors.muted,
            modifier = Modifier
                .clip(RoundedCornerShape(MimirRadius.pill))
                .clickable { selectLanguage(context, UiLanguage.EN) }
                .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xs),
        )
    }
}

/** 功能：写入语言选择；参数：context 上下文、language 目标语言；返回：无。 */
private fun selectLanguage(context: Context, language: UiLanguage) {
    if (UiLanguageState.current == language) return
    UiLanguageState.current = language
    LanguagePrefs.write(context, language)
}

/**
 * 功能：设置页与配对引导页共用的灰底卡片修饰符
 * 参数：无
 * 返回：圆角 16 + canvasSofter 底 + 16 内边距的修饰符
 */
@Composable
internal fun settingsCard(): Modifier = Modifier
    .fillMaxWidth()
    .clip(RoundedCornerShape(MimirRadius.md))
    .background(LocalMimirColors.current.canvasSofter)
    .padding(MimirSpacing.lg)

/**
 * 功能：渲染首次使用的四步引导黑卡（吉祥物 + 进度 + 四步勾选 + 完成/稍后）
 * 参数：state 设置页状态；四个配置动作；onDone 完成或跳过
 * 返回：无
 *
 * 四步顺序固定：先 shell 级权限，再读屏与回报通道，最后配模型。
 * 任何一步未完成都允许跳过，但文案写明"跳过只是隐藏"。
 */
@Composable
private fun OnboardingCard(
    state: SettingsUiState,
    onFixPrivilege: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenNotifications: () -> Unit,
    onEditModel: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val modelReady = state.modelLoaded && state.model != null && state.hasApiKey
    val readyCount = listOf(
        state.privilege == PermissionStatus.GRANTED,
        state.accessibility == PermissionStatus.GRANTED,
        state.notifications == PermissionStatus.GRANTED,
        modelReady,
    ).count { it }
    val allReady = readyCount == 4

    BlackCard(modifier = Modifier.padding(bottom = MimirSpacing.md)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            Mascot(expression = MascotExpression.Idle, size = 40.dp)
            Column {
                Text(
                    text = "先完成 4 步配置".t(),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onDark,
                )
                Text(
                    text = "%1\$d / 4 已完成".t(readyCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
        }
        SegmentedProgress(
            progress = readyCount / 4f,
            segments = 4,
            height = 4.dp,
            fill = colors.onDark,
            track = colors.elevated,
            modifier = Modifier.padding(top = MimirSpacing.md),
        )
        Column(modifier = Modifier.padding(top = MimirSpacing.md)) {
            GuideStepRow(
                title = "特权服务".t(),
                ready = state.privilege == PermissionStatus.GRANTED,
                actionLabel = "去处理".t(),
                onAction = onFixPrivilege,
            )
            GuideStepRow(
                title = "无障碍服务".t(),
                ready = state.accessibility == PermissionStatus.GRANTED,
                actionLabel = "去开启".t(),
                onAction = onOpenAccessibility,
            )
            GuideStepRow(
                title = "通知".t(),
                ready = state.notifications == PermissionStatus.GRANTED,
                actionLabel = "去允许".t(),
                onAction = onOpenNotifications,
            )
            GuideStepRow(
                title = "模型后端".t(),
                ready = modelReady,
                actionLabel = "去配置".t(),
                onAction = onEditModel,
            )
        }
        Row(
            modifier = Modifier.padding(top = MimirSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            PillButton(
                text = "完成".t(),
                onClick = onDone,
                kind = PillKind.White,
                enabled = allReady,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "稍后再说".t(),
                style = MaterialTheme.typography.labelLarge,
                color = colors.muted,
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .clickable(onClick = onDone)
                    .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.sm),
            )
        }
        if (!allReady) {
            Text(
                text = "跳过只是隐藏这张引导，不会替你完成配置。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
    }
}

/**
 * 功能：渲染引导里的一步（圆勾/空圈 + 标题 + 就绪说明 + 操作）
 * 参数：title 步骤名；ready 是否已就绪；actionLabel 未就绪时的操作文案；onAction 操作回调
 * 返回：无
 */
@Composable
private fun GuideStepRow(
    title: String,
    ready: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MimirSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        StatusGlyph(
            shape = if (ready) StatusShape.DoneCircle else StatusShape.CancelSquare,
            size = 14.dp,
            onDark = true,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onDark,
            )
            Text(
                text = if (ready) "已授权".t() else "未完成".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        if (!ready) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onDark,
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .background(colors.elevated)
                    .clickable(onClick = onAction)
                    .padding(horizontal = MimirSpacing.md, vertical = MimirSpacing.xs),
            )
        }
    }
}

/**
 * 功能：渲染权限状态四行
 * 参数：state 设置页状态；特权/无障碍/通知/省电策略四个处理动作回调
 * 返回：无
 */
@Composable
private fun PermissionSection(
    state: SettingsUiState,
    onFixPrivilege: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenBattery: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val ready = listOf(
        state.privilege,
        state.accessibility,
        state.notifications,
        state.battery,
    ).count { it == PermissionStatus.GRANTED }
    SectionBlock(
        title = "权限状态".t(),
        emphasized = true,
        trailing = {
            Text(
                text = "%1\$d / 4 已就绪".t(ready),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        },
    ) {
        PermissionRow(
            name = "特权服务".t(),
            status = state.privilege,
            statusLabel = privilegeStatusText(state.privilegeStatus),
            detail = privilegeStatusDetail(state.privilegeStatus),
            actionLabel = if (state.privilege == PermissionStatus.GRANTED) "管理".t() else "去处理".t(),
            onAction = onFixPrivilege,
        )
        PermissionRow(
            name = "无障碍服务".t(),
            status = state.accessibility,
            detail = "只读取副屏上目标 App 的控件文本，不读你主屏的内容。".t(),
            actionLabel = if (state.accessibility == PermissionStatus.GRANTED) "管理".t() else "去开启".t(),
            onAction = onOpenAccessibility,
        )
        PermissionRow(
            name = "通知".t(),
            status = state.notifications,
            detail = "人工交接与完成报告的唯一通道；会以横幅弹出提醒。".t(),
            actionLabel = if (state.notifications == PermissionStatus.GRANTED) "管理".t() else "去允许".t(),
            onAction = onOpenNotifications,
        )
        PermissionRow(
            name = "省电策略".t(),
            status = state.battery,
            statusLabel = if (state.battery == PermissionStatus.GRANTED) "无限制".t() else "受限制".t(),
            detail = if (state.battery == PermissionStatus.GRANTED) {
                "系统不会因省电限制 Mimir 的后台联网。".t()
            } else {
                "系统省电会限制后台联网，可能让特权服务启动失败或掉线；请把省电策略设为「无限制」。".t()
            },
            actionLabel = if (state.battery == PermissionStatus.GRANTED) "管理".t() else "去设置".t(),
            onAction = onOpenBattery,
        )
    }
}

/**
 * 功能：渲染一行权限状态（形状图形 + 名称/状态 + 说明 + 操作）
 * 参数：name 权限名；status 当前状态；detail 说明；actionLabel 操作文案；onAction 操作回调；
 *       statusLabel 自定义状态文案
 * 返回：无
 */
@Composable
private fun PermissionRow(
    name: String,
    status: PermissionStatus,
    detail: String,
    actionLabel: String?,
    onAction: () -> Unit,
    statusLabel: String? = null,
) {
    val colors = LocalMimirColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MimirSpacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            StatusGlyph(
                shape = when (status) {
                    PermissionStatus.GRANTED -> StatusShape.DoneCircle
                    PermissionStatus.DENIED -> StatusShape.FailedCross
                    PermissionStatus.UNAVAILABLE -> StatusShape.CancelSquare
                },
                size = 14.dp,
                modifier = Modifier.padding(top = 3.dp, end = MimirSpacing.sm),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(MimirSpacing.xxs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = statusLabel ?: status.label(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status == PermissionStatus.GRANTED) colors.bodyMuted else colors.error,
                    )
                }
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                )
            }
            if (actionLabel != null) {
                TextActionButton(
                    text = actionLabel,
                    onClick = onAction,
                    modifier = Modifier.padding(start = MimirSpacing.md),
                )
            }
        }
        MimirHairline()
    }
}

/**
 * 功能：渲染「特权服务」分节——状态、配对入口与启动
 * 参数：state 设置页状态；onOpenPairingGuide 进入配对引导页；onStartService 手动拉起壳进程；
 *       onClearKey 清除 adb 密钥
 * 返回：无
 *
 * 配对的分步说明与系统跳转都在配对引导页里：那里的步骤会随状态变化，
 * 本页只保留一句去向，避免两处说明各说各的。
 */
@Composable
private fun PrivilegeSection(
    state: SettingsUiState,
    onOpenPairingGuide: () -> Unit,
    onStartService: () -> Unit,
    onClearKey: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val adb = state.adb

    SectionBlock(title = "特权服务".t(), emphasized = true) {
        Column(modifier = settingsCard()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                StatusGlyph(
                    shape = if (state.privilegeStatus == PrivilegeStatus.READY) {
                        StatusShape.DoneCircle
                    } else {
                        StatusShape.CancelSquare
                    },
                    size = 14.dp,
                )
                Text(
                    text = privilegeStatusText(state.privilegeStatus),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
            }
            Text(
                text = privilegeStatusDetail(state.privilegeStatus),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.xxs),
            )
            if (!adb.paired) {
                Text(
                    text = "还没配对：点「配对无线调试」，按分步引导完成。配对码在通知栏里输入，全过程不需要切回 Mimir。".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            }
            adb.result?.let { text ->
                Text(
                    text = "配对结果：%1\$s".t(text),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            }
            Row(
                modifier = Modifier.padding(top = MimirSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PillButton(
                    text = "启动服务".t(),
                    onClick = onStartService,
                    kind = PillKind.Primary,
                    height = MimirSpacing.buttonMd,
                    enabled = adb.paired && !state.service.starting,
                )
                PillButton(
                    text = when {
                        adb.busy -> "配对中…".t()
                        adb.paired -> "重新配对".t()
                        else -> "配对无线调试".t()
                    },
                    onClick = onOpenPairingGuide,
                    kind = PillKind.Outline,
                    height = MimirSpacing.buttonMd,
                    enabled = !adb.busy,
                )
            }
            if (adb.paired) {
                Text(
                    text = "清除密钥".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                    modifier = Modifier
                        .padding(top = MimirSpacing.sm)
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable(onClick = onClearKey)
                        .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xxs),
                )
            }
            state.service.error?.let { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            }
        }
    }
}

/**
 * 功能：渲染模型后端分节（配置摘要 + 连通测试 + 编辑 Sheet）
 * 参数：state 设置页状态；编辑/保存/测试回调
 * 返回：无
 */
@Composable
private fun ModelSection(
    state: SettingsUiState,
    onEdit: () -> Unit,
    onDismissEdit: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
    onTest: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val configured = state.model

    SectionBlock(title = "模型后端".t(), emphasized = true) {
        Column(modifier = settingsCard()) {
            if (!state.modelLoaded) {
                Text(
                    text = "读取中".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            } else if (configured == null) {
                EmptyState(
                    title = "尚未配置模型后端".t(),
                    hint = "点编辑，填 base_url、模型名与 API Key。密钥存 EncryptedSharedPreferences，表里只留别名，不上传、不进日志。".t(),
                )
            } else {
                KeyValueRow(key = "规划".t(), value = configured.plannerModel, mono = true)
                KeyValueRow(key = "执行".t(), value = configured.executorModel, mono = true)
                KeyValueRow(key = "复核".t(), value = configured.reviewerModel, mono = true)
                KeyValueRow(key = "base_url", value = configured.baseUrl, mono = true)
                KeyValueRow(
                    key = "API Key",
                    value = if (state.hasApiKey) "已加密保存 · %1\$s".t(configured.apiKeyAlias) else "未保存".t(),
                    mono = true,
                )
            }
            Row(
                modifier = Modifier.padding(top = MimirSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                state.modelTestResult?.let { result ->
                    val ok = result.startsWith("连通正常") || result.startsWith("Connection OK")
                    StatusGlyph(
                        shape = if (ok) StatusShape.DoneCircle else StatusShape.FailedCross,
                        size = 12.dp,
                    )
                    Text(
                        text = result,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) colors.bodyMuted else colors.error,
                        modifier = Modifier.weight(1f),
                    )
                } ?: Spacer(modifier = Modifier.weight(1f))
                TextActionButton(
                    text = if (state.modelTesting) "测试中".t() else "测试".t(),
                    onClick = onTest,
                    enabled = state.modelLoaded && !state.modelTesting && state.hasApiKey,
                )
                PillButton(
                    text = "编辑".t(),
                    onClick = onEdit,
                    kind = PillKind.Primary,
                    height = MimirSpacing.buttonSm,
                    enabled = state.modelLoaded && !state.modelEditing,
                )
            }
        }
    }

    if (state.modelEditing) {
        ModelEditSheet(
            state = state,
            onDismiss = onDismissEdit,
            onSave = onSave,
        )
    }
}

/**
 * 功能：模型后端编辑底部 Sheet
 * 参数：state 设置页状态；关闭与保存回调
 * 返回：无
 */
@Composable
private fun ModelEditSheet(
    state: SettingsUiState,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String) -> Unit,
) {
    val summary = state.model
    var baseUrl by remember { mutableStateOf(summary?.baseUrl.orEmpty()) }
    var planner by remember { mutableStateOf(summary?.plannerModel.orEmpty()) }
    var executorModel by remember { mutableStateOf(summary?.executorModel.orEmpty()) }
    var reviewer by remember { mutableStateOf(summary?.reviewerModel.orEmpty()) }
    var apiKey by remember { mutableStateOf("") }

    MimirSheet(onDismiss = { if (!state.modelSaving) onDismiss() }) {
        Text(
            text = "模型后端".t(),
            style = MaterialTheme.typography.headlineSmall,
            color = LocalMimirColors.current.ink,
        )
        Column(
            modifier = Modifier.padding(top = MimirSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            SheetField(
                label = "base_url",
                value = baseUrl,
                onValueChange = { baseUrl = it },
                placeholder = "https://api.example.com/v1",
                singleLine = true,
                mono = true,
            )
            SheetField(
                label = "执行模型".t(),
                value = executorModel,
                onValueChange = { executorModel = it },
                singleLine = true,
                mono = true,
            )
            SheetField(
                label = "规划模型".t(),
                value = planner,
                onValueChange = { planner = it },
                placeholder = "留空沿用执行模型".t(),
                singleLine = true,
                mono = true,
            )
            SheetField(
                label = "复核模型".t(),
                value = reviewer,
                onValueChange = { reviewer = it },
                placeholder = "留空沿用执行模型".t(),
                singleLine = true,
                mono = true,
            )
            SheetField(
                label = if (state.hasApiKey) "API Key（留空则不修改）".t() else "API Key",
                value = apiKey,
                onValueChange = { apiKey = it },
                singleLine = true,
                password = true,
            )
            if (state.modelError != null) {
                Text(
                    text = state.modelError,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalMimirColors.current.error,
                )
            }
            PillButton(
                text = if (state.modelSaving) "保存中".t() else "保存".t(),
                onClick = { onSave(baseUrl, planner, executorModel, reviewer, apiKey) },
                enabled = !state.modelSaving,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 功能：渲染端侧语音识别分节
 * 参数：state 设置页状态；onTest 自检回调
 * 返回：无
 *
 * 端侧模型没有"连通性"可测，自检是加载一次并报耗时：把"模型没打进包 / ABI 不匹配"
 * 提前暴露，而不是等上台按了麦克风才发现。
 */
@Composable
private fun AsrSection(
    state: SettingsUiState,
    onTest: () -> Unit,
) {
    val colors = LocalMimirColors.current
    SectionBlock(title = "语音识别".t(), emphasized = true) {
        Column(modifier = settingsCard()) {
            KeyValueRow(key = "引擎 / 模型".t(), value = "sherpa-onnx · zh-en-streaming", mono = true)
            Row(
                modifier = Modifier.padding(top = MimirSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                state.asrResult?.let { result ->
                    val ok = !result.startsWith("加载失败")
                    StatusGlyph(
                        shape = if (ok) StatusShape.DoneCircle else StatusShape.FailedCross,
                        size = 12.dp,
                    )
                    Text(
                        text = result,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) colors.bodyMuted else colors.error,
                        modifier = Modifier.weight(1f),
                    )
                } ?: Spacer(modifier = Modifier.weight(1f))
                TextActionButton(
                    text = if (state.asrTesting) "自检中".t() else "自检".t(),
                    onClick = onTest,
                    enabled = !state.asrTesting,
                )
            }
        }
    }
}

/**
 * 功能：渲染悬浮球分节——总开关、全局开关、交互说明与无障碍/麦克风缺项提示
 * 参数：state 设置页状态；onToggleEnabled 总开关切换回调；onToggleGlobal 全局开关切换回调；
 *       onOpenAccessibility 去开无障碍；onRequestMic 申请麦克风权限
 * 返回：无
 */
@Composable
private fun FloatingBubbleSection(
    state: SettingsUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleGlobal: (Boolean) -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestMic: () -> Unit,
) {
    val colors = LocalMimirColors.current
    SectionBlock(title = "悬浮球".t(), emphasized = true) {
        Column(modifier = settingsCard()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "是否开启悬浮球".t(),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.ink,
                    )
                    Text(
                        text = "总开关：关闭后悬浮球不再显示。开启后：按住说话，松开预览；预览时单击发送，按住重新识别，点击文字可改字；双击悬浮球打开 Mimir。".t(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bodyMuted,
                        modifier = Modifier.padding(top = MimirSpacing.xxs),
                    )
                }
                MimirSwitch(
                    checked = state.floatingBubbleEnabled,
                    onCheckedChange = onToggleEnabled,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = MimirSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "全局悬浮球".t(),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.floatingBubbleEnabled) colors.ink else colors.muted,
                    )
                    Text(
                        text = "开启后不论 Mimir 是否打开，悬浮球一直都在；关闭后仅在 Mimir 开启时显示，划掉或关闭 Mimir 进程后悬浮球消失。".t(),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bodyMuted,
                        modifier = Modifier.padding(top = MimirSpacing.xxs),
                    )
                }
                MimirSwitch(
                    checked = state.floatingBubbleGlobal,
                    onCheckedChange = onToggleGlobal,
                    enabled = state.floatingBubbleEnabled,
                )
            }
            if (state.floatingBubbleEnabled && state.accessibility != PermissionStatus.GRANTED) {
                FloatingHintRow(
                    text = "无障碍服务未开启，悬浮球不会显示".t(),
                    actionLabel = "去开启".t(),
                    onAction = onOpenAccessibility,
                )
            }
            if (state.floatingBubbleEnabled && state.microphone != PermissionStatus.GRANTED) {
                FloatingHintRow(
                    text = "未授予麦克风权限，按住悬浮球无法收音".t(),
                    actionLabel = "去授权".t(),
                    onAction = onRequestMic,
                )
            }
        }
    }
}

/**
 * 功能：渲染悬浮球分节里的一行缺项提示与操作
 * 参数：text 提示文案；actionLabel 操作文案；onAction 操作回调
 * 返回：无
 */
@Composable
private fun FloatingHintRow(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.error,
            modifier = Modifier.weight(1f),
        )
        TextActionButton(text = actionLabel, onClick = onAction)
    }
}

/**
 * 功能：渲染审计截图的存储与清理分节
 * 参数：usage 当前占用；clearing 是否正在清理；cleared 最近一次清理结果；onClear 清理回调
 * 返回：无
 *
 * 清理只删已结束任务，进行中的任务仍需要回放画面，不能一起删；因此二次确认。
 */
@Composable
private fun StorageSection(
    usage: AuditStorageUsage?,
    clearing: Boolean,
    cleared: AuditCleanupResult?,
    onClear: () -> Unit,
) {
    val colors = LocalMimirColors.current
    var confirming by remember { mutableStateOf(false) }

    SectionBlock(title = "存储".t(), emphasized = true) {
        Column(modifier = settingsCard()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "审计截图占用".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = usage?.let { formatBytes(it.bytes) } ?: "读取中".t(),
                    style = MaterialTheme.typography.displaySmall,
                    color = colors.ink,
                )
            }
            SegmentedProgress(
                progress = usage?.let { it.bytes.toFloat() / STORAGE_CAP_BYTES } ?: 0f,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
            Text(
                text = "自动清理：超过 30 天的截图自动删除，总量上限 300 MB。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
            Text(
                text = "保留：进行中的任务不受影响。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.xxs),
            )
            Row(
                modifier = Modifier.padding(top = MimirSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                cleared?.let { result ->
                    Text(
                        text = if (result.deletedDirs == 0) {
                            "没有可清理的截图".t()
                        } else {
                            "已清理 %1\$s".t(formatBytes(result.freedBytes))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.bodyMuted,
                        modifier = Modifier.weight(1f),
                    )
                } ?: Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = if (clearing) "清理中".t() else "立即清理".t(),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.error,
                    modifier = Modifier
                        .clip(RoundedCornerShape(MimirRadius.pill))
                        .clickable(enabled = !clearing && (usage?.files ?: 0) > 0) { confirming = true }
                        .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xxs),
                )
            }
        }
    }

    if (confirming) {
        ConfirmCard(
            title = "清理审计截图".t(),
            body = "将删除已结束任务的全部审计截图，进行中的任务保留。".t(),
            onDismiss = { confirming = false },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                PillButton(
                    text = "取消".t(),
                    onClick = { confirming = false },
                    kind = PillKind.Secondary,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "清理".t(),
                    onClick = {
                        confirming = false
                        onClear()
                    },
                    kind = PillKind.Danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 功能：渲染设备能力 P1–P5 分节
 * 参数：capabilities 探针结果；probing 是否检测中；onRunProbe 重新检测
 * 返回：无
 */
@Composable
private fun CapabilitySection(
    capabilities: List<CapabilityRow>,
    probing: Boolean,
    onRunProbe: () -> Unit,
) {
    val colors = LocalMimirColors.current
    SectionBlock(
        title = "设备能力检测".t(),
        emphasized = true,
        trailing = {
            TextActionButton(
                text = if (probing) "检测中".t() else "重新检测".t(),
                onClick = onRunProbe,
                enabled = !probing,
            )
        },
    ) {
        Column(modifier = settingsCard()) {
            if (capabilities.isEmpty()) {
                Text(
                    text = "尚未检测（P1–P5）".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                )
                Text(
                    text = "P1 虚拟屏 / P2 定向注入 / P3 定向取帧 / P4 无障碍可见性 / P5 零干扰输入。点重新检测，逐项结果会写进本机数据库。".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = MimirSpacing.xxs),
                )
            } else {
                capabilities.forEach { capability ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = MimirSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
                    ) {
                        MonoLabel(text = capability.probeId, color = colors.ink)
                        Text(
                            text = probeName(capability.probeId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.ink,
                            modifier = Modifier.weight(1f),
                        )
                        StatusGlyph(
                            shape = if (capability.passed) StatusShape.DoneCircle else StatusShape.FailedCross,
                            size = 12.dp,
                        )
                        Text(
                            text = if (capability.passed) "通过".t() else "不支持".t(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (capability.passed) colors.bodyMuted else colors.error,
                        )
                    }
                }
                val last = capabilities.first()
                Text(
                    text = "%1\$s · %2\$s".t(last.deviceModel, formatTime(last.checkedAt)),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
            }
            Text(
                text = "P5 需要人工配合：主屏持续打字时观察副屏输入是否抢焦点。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
    }
}

/**
 * 功能：探针编号的中文名
 * 参数：probeId P1–P5
 * 返回：展示用名称
 */
@Composable
private fun probeName(probeId: String): String = when (probeId) {
    "P1" -> "虚拟屏创建".t()
    "P2" -> "副屏输入注入".t()
    "P3" -> "副屏截图".t()
    "P4" -> "无障碍可见性".t()
    "P5" -> "零干扰输入".t()
    else -> probeId
}

/**
 * 功能：渲染按 App 能力矩阵分节
 * 参数：state 设置页状态；onRefresh 刷新回调
 * 返回：无
 *
 * 三态：可执行 = 可启动 + 配置就绪；需本人 = 可启动但还没配齐；
 * 不可执行 = 可启动列表里没有它。读不到可启动列表时写"未知"。
 */
@Composable
private fun AppMatrixSection(
    state: SettingsUiState,
    onRefresh: () -> Unit,
) {
    val colors = LocalMimirColors.current
    val readyNow = state.privilege == PermissionStatus.GRANTED &&
        state.accessibility == PermissionStatus.GRANTED &&
        state.modelLoaded &&
        state.model != null &&
        state.hasApiKey

    SectionBlock(
        title = "按 App 能力矩阵".t(),
        emphasized = true,
        trailing = {
            TextActionButton(
                text = if (state.appMatrixLoading) "刷新中".t() else "刷新".t(),
                onClick = onRefresh,
                enabled = !state.appMatrixLoading,
            )
        },
    ) {
        Column(modifier = settingsCard()) {
            if (state.appMatrix.isEmpty()) {
                Text(
                    text = "暂无可评估的 App。跑一个任务或新建一条配方后，这里会按 App 汇总任务数、配方数与可执行状态。".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                )
            } else {
                state.appMatrix.forEach { item ->
                    AppMatrixRow(item = item, readyNow = readyNow, launchabilityKnown = state.launchabilityKnown)
                }
            }
        }
    }
}

/**
 * 功能：渲染矩阵里的一行（名称 + 统计 + 三态标记）
 * 参数：item App 行；readyNow 四项配置是否就绪；launchabilityKnown 可启动列表是否读到
 * 返回：无
 */
@Composable
private fun AppMatrixRow(
    item: AppCapabilityItem,
    readyNow: Boolean,
    launchabilityKnown: Boolean,
) {
    val colors = LocalMimirColors.current
    val shape = when {
        !launchabilityKnown -> StatusShape.CancelSquare
        !item.launchable -> StatusShape.FailedCross
        readyNow -> StatusShape.DoneCircle
        else -> StatusShape.NeedTriangle
    }
    val capability = when {
        !launchabilityKnown -> "未知".t()
        !item.launchable -> "不可执行".t()
        readyNow -> "可执行".t()
        else -> "需本人".t()
    }
    val capabilityColor = when (shape) {
        StatusShape.FailedCross -> colors.error
        StatusShape.DoneCircle -> colors.bodyMuted
        else -> colors.bodyMuted
    }
    val recent = if (item.lastUsedAt > 0) formatTime(item.lastUsedAt) else "未使用".t()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MimirSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Text(
                    text = "%1\$d 任务 · %2\$d 配方 · 最近 %3\$s".t(
                        item.taskTotal,
                        item.procedureTotal,
                        recent,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                )
            }
            StatusGlyph(shape = shape, size = 12.dp)
            Text(
                text = capability,
                style = MaterialTheme.typography.bodySmall,
                color = capabilityColor,
            )
        }
        MimirHairline()
    }
}

/**
 * 功能：权限状态的中文标签
 * 参数：无（扩展函数）
 * 返回：展示用短标签
 */
@Composable
private fun PermissionStatus.label(): String = when (this) {
    PermissionStatus.GRANTED -> "已就绪".t()
    PermissionStatus.DENIED -> "未授权".t()
    PermissionStatus.UNAVAILABLE -> "未运行".t()
}