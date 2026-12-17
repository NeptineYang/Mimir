package com.neptine.mimir.ui.screen

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.device.selfhost.PrivilegeStatus
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.SectionHeader
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.SubPageHeader
import com.neptine.mimir.ui.component.TextActionButton
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.permission.privilegeStatusDetail
import com.neptine.mimir.ui.permission.privilegeStatusText
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.PairingGuideUiState
import com.neptine.mimir.ui.viewmodel.PairingGuideViewModel

/**
 * 功能：配对引导页——把"特权服务没就绪"的原因和下一步摆在一页
 * 参数：onBack 返回上一页
 * 返回：无
 *
 * 结构对照 Shizuku 的无线调试配对指南（AdbPairingTutorialActivity）：先确认通知与网络，
 * 再按三步完成配对。配对码在通知栏输入，全程不需要切回 Mimir——
 * 小米上设置一失去前台，系统的取码对话框就会被关闭。
 */
@Composable
fun PairingGuideScreen(onBack: () -> Unit) {
    val viewModel: PairingGuideViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { viewModel.refresh() }

    // 进入页面与从系统设置返回时都对齐一次：配对可能在通知栏里完成，
    // 通知权限与省电策略也可能刚在系统里被修改。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MimirSpacing.page),
    ) {
        SubPageHeader(title = "配对无线调试".t(), onBack = onBack)

        StatusCard(state = state)

        if (state.status == PrivilegeStatus.READY) {
            PillButton(
                text = "返回".t(),
                onClick = onBack,
                kind = PillKind.Primary,
                modifier = Modifier.padding(top = MimirSpacing.md),
            )
        } else {
            if (!state.notificationsEnabled) {
                NoticeCard(
                    text = "配对码在通知栏里输入，请先允许 Mimir 发送通知。".t(),
                    actionLabel = "允许通知".t(),
                    onAction = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.openNotificationSettings()
                        }
                    },
                )
            }
            if (state.status == PrivilegeStatus.NO_WIFI) {
                NoticeCard(
                    text = "无线调试需要手机连接 Wi-Fi 或以太网，连接后回到本页继续。".t(),
                    actionLabel = "去连接".t(),
                    onAction = viewModel::openWifiSettings,
                )
            }

            // 通知没开就没有输入配对码的地方：步骤与省电引导先不显示，避免用户照着做却走不通
            // （与 Shizuku 配对教程一致：通知不可用时只留"去允许通知"这一条）。
            if (state.notificationsEnabled) {
                if (isMiuiDevice()) {
                    GuideCard(
                        number = null,
                        title = "小米手机：把通知样式切到「安卓」".t(),
                        body = "若通知里看不到输入框，请在系统设置的「通知与控制中心 → 通知样式」里选「安卓」样式；MIUI 样式下内联输入框不会出现。".t(),
                    )
                }

                SectionHeader(title = "配对步骤".t(), emphasized = true)
                if (state.paired) {
                    PairedCard(
                        state = state,
                        onOpenWirelessDebugging = viewModel::openWirelessDebugging,
                        onStartService = viewModel::startService,
                    )
                } else {
                    GuideCard(
                        number = "1",
                        title = "在系统里取配对码".t(),
                        body = "进入「开发者选项 → 无线调试」，点「使用配对码配对设备」，屏幕上会显示 6 位配对码。".t(),
                        hint = "点「无线调试」左侧的文字才会进入详情页，只打开右侧的开关不够。".t(),
                        note = "没有看到「开发者选项」时，先在「关于手机」里连点「版本号」7 次。".t(),
                        actionLabel = "打开开发者选项".t(),
                        onAction = viewModel::openWirelessDebugging,
                    )
                    GuideCard(
                        number = "2",
                        title = "在通知栏输入配对码".t(),
                        body = "保持系统对话框打开，下拉通知栏，在 Mimir 的通知里输入这 6 位数字并发送。".t(),
                    )
                    GuideCard(
                        number = "3",
                        title = "回到 Mimir".t(),
                        body = "配对成功后特权服务会自动启动，不需要再做别的。".t(),
                    )
                }

                if (!state.batteryUnrestricted) {
                    SectionHeader(title = "省电策略".t(), emphasized = true)
                    GuideCard(
                        number = null,
                        title = "把 Mimir 的省电策略设为「无限制」".t(),
                        body = "部分系统（如小米）会限制后台应用联网，可能找不到配对服务，或让特权服务掉线。".t(),
                        actionLabel = "去设置".t(),
                        onAction = viewModel::openBatterySettings,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(MimirSpacing.huge))
    }
}

/**
 * 功能：渲染特权服务的当前状态（状态图形 + 状态名 + 说明 + 最近一次配对结果）
 * 参数：state 页面状态
 * 返回：无
 */
@Composable
private fun StatusCard(state: PairingGuideUiState) {
    val colors = LocalMimirColors.current
    val ready = state.status == PrivilegeStatus.READY
    Column(modifier = settingsCard()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            StatusGlyph(
                shape = if (ready) StatusShape.DoneCircle else StatusShape.CancelSquare,
                size = 14.dp,
            )
            Text(
                text = privilegeStatusText(state.status),
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
        }
        Text(
            text = privilegeStatusDetail(state.status),
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.padding(top = MimirSpacing.xxs),
        )
        state.result?.let { text ->
            Text(
                text = "配对结果：%1\$s".t(text),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
    }
}

/**
 * 功能：渲染一条阻断配对的前置条件提示（红底 + 说明 + 去处理按钮）
 * 参数：text 说明文案；actionLabel 按钮文案；onAction 按钮回调
 * 返回：无
 */
@Composable
private fun NoticeCard(
    text: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = LocalMimirColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.md)
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.redWash)
            .padding(MimirSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
    ) {
        StatusGlyph(shape = StatusShape.BlockedSquare, size = 12.dp)
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.weight(1f),
        )
        TextActionButton(text = actionLabel, onClick = onAction)
    }
}

/**
 * 功能：渲染已配对但服务未就绪时的处理卡（按状态给出打开无线调试或启动服务）
 * 参数：state 页面状态；onOpenWirelessDebugging 打开系统无线调试页；onStartService 启动壳进程
 * 返回：无
 */
@Composable
private fun PairedCard(
    state: PairingGuideUiState,
    onOpenWirelessDebugging: () -> Unit,
    onStartService: () -> Unit,
) {
    val wirelessOff = state.status == PrivilegeStatus.WIRELESS_OFF
    GuideCard(
        number = null,
        title = "已配对".t(),
        body = if (wirelessOff) {
            "无线调试没有打开，打开后特权服务会自动启动。".t()
        } else {
            "启动特权服务后即可下发任务。".t()
        },
        actionLabel = if (wirelessOff) "打开开发者选项".t() else if (state.service.starting) "启动中…".t() else "启动服务".t(),
        actionEnabled = !state.service.starting,
        onAction = if (wirelessOff) onOpenWirelessDebugging else onStartService,
        error = state.service.error,
    )
}

/**
 * 功能：渲染一张引导卡（可选的步骤序号 + 标题 + 说明 + 提示 + 去处理按钮）
 * 参数：number 步骤序号，null 表示不是步骤；title 标题；body 说明；modifier 修饰符；
 *       hint 需要突出的提示；note 补充说明；actionLabel 按钮文案，null 表示没有按钮；
 *       actionEnabled 按钮是否可用；onAction 按钮回调；error 需要显示的失败原因
 * 返回：无
 */
@Composable
private fun GuideCard(
    number: String?,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    note: String? = null,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: () -> Unit = {},
    error: String? = null,
) {
    val colors = LocalMimirColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = MimirSpacing.md)
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
            .padding(MimirSpacing.lg),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
        ) {
            number?.let { StepNumber(number = it) }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.ink,
            )
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.padding(top = MimirSpacing.xs),
        )
        hint?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = colors.ink,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
        note?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
        error?.let { text ->
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                modifier = Modifier.padding(top = MimirSpacing.sm),
            )
        }
        actionLabel?.let { label ->
            PillButton(
                text = label,
                onClick = onAction,
                kind = PillKind.Outline,
                height = MimirSpacing.buttonSm,
                enabled = actionEnabled,
                modifier = Modifier.padding(top = MimirSpacing.md),
            )
        }
    }
}

/**
 * 功能：判断当前设备是不是小米（MIUI / HyperOS）
 * 参数：无
 * 返回：小米系设备为 true
 *
 * 只判厂商名：小米、Redmi、POCO 的 Build.MANUFACTURER 都是 "Xiaomi"。
 * 用厂商名而不是隐藏的系统属性，免得为了一条提示引入 hidden-api 桩。
 */
private fun isMiuiDevice(): Boolean =
    Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)

/**
 * 功能：渲染步骤序号圆标（黑底白字）
 * 参数：number 步骤序号
 * 返回：无
 */
@Composable
private fun StepNumber(number: String) {
    val colors = LocalMimirColors.current
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(colors.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onDark,
        )
    }
}
