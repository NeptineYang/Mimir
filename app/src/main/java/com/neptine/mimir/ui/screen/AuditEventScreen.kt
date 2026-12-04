package com.neptine.mimir.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.neptine.mimir.ui.component.AuditStepDetail
import com.neptine.mimir.ui.component.BlackCard
import com.neptine.mimir.ui.component.EmptyState
import com.neptine.mimir.ui.component.LocalShowToast
import com.neptine.mimir.ui.component.LoadingBlock
import com.neptine.mimir.ui.component.PillButton
import com.neptine.mimir.ui.component.PillKind
import com.neptine.mimir.ui.component.RiskBars
import com.neptine.mimir.ui.component.StatusGlyph
import com.neptine.mimir.ui.component.StatusShape
import com.neptine.mimir.ui.component.SubPageHeader
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.AuditEventUiState
import com.neptine.mimir.ui.viewmodel.AuditEventViewModel
import com.neptine.mimir.ui.viewmodel.formatTime
import androidx.compose.runtime.getValue

/**
 * 功能：单条审计事件的证据页（黑头卡 + 三组证据字段 + 模型输出）
 * 参数：onBack 返回列表；onOpenTask 跳到该任务的完整回放
 * 返回：无
 *
 * 黑头卡回答"这条事件是什么处置、属于谁、什么时候"；
 * 灰底证据面板才是原始材料。事件随任务删除时给明确空态。
 */
@Composable
fun AuditEventScreen(
    onBack: () -> Unit,
    onOpenTask: (String) -> Unit,
) {
    val viewModel: AuditEventViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalMimirColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MimirSpacing.page),
    ) {
        SubPageHeader(title = "审计证据".t(), onBack = onBack)

        when (val current = state) {
            AuditEventUiState.Loading -> LoadingBlock(label = "正在读取证据…".t())
            AuditEventUiState.Missing -> EmptyState(
                title = "该事件已不存在".t(),
                hint = "审计记录可能随任务一起被删除。".t(),
            )
            is AuditEventUiState.Loaded -> {
                val step = current.detail.step
                val risk = step.riskLevel
                // 写入值是 BLOCKED；BLOCK/DENY 为旧版与复核取值，一并兼容
                val blocked = step.decision == "BLOCKED" ||
                    step.decision == "BLOCK" ||
                    step.decision == "DENY"
                val needsYou = step.decision == "NEED_HUMAN" ||
                    step.decision == "CONFIRM" ||
                    step.decision == "NEED_CONFIRM"
                val context = LocalContext.current
                val showToast = LocalShowToast.current
                val copyMsg = "已复制任务标识 %1\$s".t(current.detail.taskId.take(8))
                BlackCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
                    ) {
                        StatusGlyph(
                            shape = when {
                                blocked -> StatusShape.BlockedSquare
                                needsYou -> StatusShape.NeedTriangle
                                else -> StatusShape.ConfirmDiamond
                            },
                            size = 12.dp,
                            onDark = true,
                        )
                        Text(
                            text = when {
                                blocked -> "已阻断".t()
                                needsYou -> "需确认".t()
                                else -> step.decision
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (blocked) colors.error else colors.onDark,
                        )
                        if (risk != null) RiskBars(level = risk)
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "步 %1\$d · %2\$s".t(step.stepIndex, formatTime(step.timestamp)),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.muted,
                        )
                    }
                    Text(
                        text = current.detail.task?.inputText ?: current.detail.taskId,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onDark,
                        modifier = Modifier.padding(top = MimirSpacing.sm),
                    )
                    Text(
                        text = "%1\$s · %2\$s".t(
                            current.detail.taskId.take(8),
                            formatTime(step.timestamp),
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.muted,
                        modifier = Modifier
                            .padding(top = MimirSpacing.xxs)
                            .clip(RoundedCornerShape(MimirRadius.pill))
                            .clickable {
                                val clipboard = context.getSystemService(ClipboardManager::class.java)
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("taskId", current.detail.taskId),
                                )
                                showToast(copyMsg)
                            }
                            .padding(horizontal = MimirSpacing.xs, vertical = MimirSpacing.xxs),
                    )
                }

                Column(modifier = Modifier.padding(top = MimirSpacing.lg)) {
                    AuditStepDetail(step = step)
                }

                PillButton(
                    text = "查看任务全部步骤".t(),
                    onClick = { onOpenTask(current.detail.taskId) },
                    kind = PillKind.Outline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = MimirSpacing.md),
                )
            }
        }

        Spacer(modifier = Modifier.height(MimirSpacing.huge))
    }
}