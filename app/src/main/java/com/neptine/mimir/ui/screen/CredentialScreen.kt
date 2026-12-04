package com.neptine.mimir.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.ui.component.AppField
import com.neptine.mimir.ui.component.BannerKind
import com.neptine.mimir.ui.component.BlackCard
import com.neptine.mimir.ui.component.ConfirmCard
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.MimirBanner
import com.neptine.mimir.ui.component.MimirHairline
import com.neptine.mimir.ui.component.MimirIcons
import com.neptine.mimir.ui.component.MimirPageHeader
import com.neptine.mimir.ui.component.MimirSheet
import com.neptine.mimir.ui.component.MascotExpression
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.SectionHeader
import com.neptine.mimir.ui.component.SheetField
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.CredentialRow
import com.neptine.mimir.ui.viewmodel.CredentialUiState
import com.neptine.mimir.ui.viewmodel.CredentialViewModel
import java.time.Instant
import java.time.ZoneId
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * 功能：凭据页——私密保险箱：黑卡边界说明 + 加密密码列表 + 新增 Sheet
 * 参数：无
 * 返回：无
 *
 * 密码只写进 Keystore 加密存储，列表与提示都不回显正文（掩码点只是装饰）；
 * 凭据页也不参与记忆导出。删除必须二次确认。
 */
@Composable
fun CredentialScreen() {
    val viewModel: CredentialViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current
    var adding by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CredentialRow?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = MimirSpacing.page),
    ) {
        MimirPageHeader(title = "凭据".t())

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            BlackCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                ) {
                    Icon(
                        imageVector = MimirIcons.Lock,
                        contentDescription = null,
                        tint = colors.onDark,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "永远由你本人完成".t(),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onDark,
                    )
                }
                Text(
                    text = "支付 · 身份验证 · 短信验证码 · 人脸 / 指纹".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onDark,
                    modifier = Modifier.padding(top = MimirSpacing.sm),
                )
                Text(
                    text = "这里只保存普通登录密码，由 Android Keystore 加密，不会发送给模型。".t(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.muted,
                    modifier = Modifier.padding(top = MimirSpacing.xxs),
                )
            }

            Notice(state, onDismiss = viewModel::clearNotice)

            if (state.rows.isEmpty()) {
                EmptyState(
                    title = "还没有凭据".t(),
                    hint = "保存后，登录页上模型只能请求「使用哪条凭据」；密码由本地解密填充，不进入 prompt、审计或配方导出。".t(),
                    mascot = MascotExpression.Sleepy,
                    mascotSize = 72.dp,
                )
            } else {
                SectionHeader(title = "已保存 · %1\$d".t(state.rows.size))
                state.rows.forEach { row ->
                    CredentialListRow(row = row, onDelete = { pendingDelete = row })
                }
            }

            Text(
                text = "支付密码、短信验证码、银行卡、人脸/指纹与账号安全设置仍为 L2B，只能由本人操作，任何凭据都不会用于这些步骤。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
                modifier = Modifier.padding(top = MimirSpacing.lg, bottom = MimirSpacing.lg),
            )
        }

        PillButton(
            text = "新增凭据".t(),
            onClick = { adding = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MimirSpacing.md, bottom = MimirSpacing.lg),
        )
    }

    if (adding) {
        CredentialEditorSheet(
            onSave = { packageName, alias, secret ->
                viewModel.save(packageName, alias, secret)
                adding = false
            },
            onCancel = { adding = false },
        )
    }

    pendingDelete?.let { row ->
        ConfirmCard(
            title = "删除这条凭据？".t(),
            body = "「%1\$s」的加密密码将从本机移除，无法恢复。".t(row.accountAlias),
            onDismiss = { pendingDelete = null },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm)) {
                PillButton(
                    text = "取消".t(),
                    onClick = { pendingDelete = null },
                    kind = PillKind.Secondary,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "删除".t(),
                    onClick = {
                        viewModel.delete(row.id)
                        pendingDelete = null
                    },
                    kind = PillKind.Danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 功能：渲染消息 / 错误提示条
 * 参数：state 页面状态；onDismiss 关闭回调
 * 返回：无
 */
@Composable
private fun Notice(state: CredentialUiState, onDismiss: () -> Unit) {
    val text = state.error ?: state.message ?: return
    MimirBanner(
        kind = if (state.error != null) BannerKind.Error else BannerKind.Success,
        text = text,
        actionLabel = "关闭".t(),
        onAction = onDismiss,
        modifier = Modifier.padding(top = MimirSpacing.md),
    )
}

/**
 * 功能：渲染一条凭据（首字 avatar + 别名 + 应用/类型 + 掩码点与创建日期 + 红删除）
 * 参数：row 凭据行；onDelete 请求删除回调
 * 返回：无
 */
@Composable
private fun CredentialListRow(row: CredentialRow, onDelete: () -> Unit) {
    val colors = LocalMimirColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = MimirSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.canvasSoft),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = row.accountAlias.take(1),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.ink,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.accountAlias,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                )
                Text(
                    text = "%1\$s · 账号 + 密码".t(row.appLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.bodyMuted,
                )
                Row(
                    modifier = Modifier.padding(top = MimirSpacing.xxs),
                    horizontalArrangement = Arrangement.spacedBy(MimirSpacing.md),
                ) {
                    Text(
                        text = "••••••••",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                    )
                    Text(
                        text = "创建于 %1\$s".t(formatDate(row.createdAt)),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.muted,
                    )
                }
            }
            Text(
                text = "删除".t(),
                style = MaterialTheme.typography.labelLarge,
                color = colors.error,
                modifier = Modifier
                    .clip(RoundedCornerShape(MimirRadius.pill))
                    .clickable(onClick = onDelete)
                    .padding(horizontal = MimirSpacing.sm, vertical = MimirSpacing.xs),
            )
        }
        MimirHairline()
    }
}

/**
 * 功能：新增凭据底部 Sheet（应用 / 账号别名 / 密码 + Keystore 说明）
 * 参数：onSave 保存回调（包名 / 账号别名 / 密码）；onCancel 取消回调
 * 返回：无
 */
@Composable
private fun CredentialEditorSheet(
    onSave: (String, String, String) -> Unit,
    onCancel: () -> Unit,
) {
    val colors = LocalMimirColors.current
    var packageName by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }

    MimirSheet(onDismiss = onCancel) {
        Text(
            text = "新增凭据".t(),
            style = MaterialTheme.typography.headlineSmall,
            color = colors.ink,
        )
        Column(
            modifier = Modifier.padding(top = MimirSpacing.md),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.md),
        ) {
            AppField(
                packageName = packageName,
                onPick = { packageName = it },
                title = "应用",
            )
            SheetField(
                label = "账号别名".t(),
                value = alias,
                onValueChange = { alias = it },
                placeholder = "工作邮箱".t(),
                singleLine = true,
            )
            SheetField(
                label = "密码".t(),
                value = secret,
                onValueChange = { secret = it },
                singleLine = true,
                password = true,
            )
            Text(
                text = "仅本机 Keystore 加密保存，Agent 填写时不经过模型。".t(),
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
            PillButton(
                text = "保存".t(),
                onClick = { onSave(packageName, alias, secret) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * 功能：把时间戳格式化成日期
 * 参数：millis 时间戳（毫秒）
 * 返回：`2026-11-02` 形式；无效时间为 `-`
 */
private fun formatDate(millis: Long): String =
    if (millis <= 0) {
        "-"
    } else {
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
    }