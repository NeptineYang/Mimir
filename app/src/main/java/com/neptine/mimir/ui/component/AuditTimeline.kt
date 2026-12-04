package com.neptine.mimir.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.neptine.mimir.ui.i18n.UiLanguageState
import com.neptine.mimir.ui.i18n.t
import com.neptine.mimir.ui.i18n.tStatic
import com.neptine.mimir.ui.theme.LocalMimirColors
import com.neptine.mimir.ui.theme.MimirRadius
import com.neptine.mimir.ui.theme.MimirSpacing
import com.neptine.mimir.ui.viewmodel.AuditRow
import com.neptine.mimir.ui.viewmodel.formatTime

/**
 * 功能：渲染审计时间轴上的一步（圆点 + 步序 + 标题 + 元信息 + 风险条 + 处置）
 * 参数：step 审计步骤；selected 是否为当前展开证据的一步；title 主标题；
 *       showActionKind 标题是否用等宽动作名（回放页）；showGeneration 是否显示副屏代次；
 *       onClick 点击回调，null 表示只看摘要
 * 返回：无
 *
 * 历史页与"按任务回放"共用这一行。左侧圆点串成垂直时间轴，
 * 展开证据的那一步圆点反白成空心，与设计稿的单步展开态一致。
 */
@Composable
fun AuditStepRow(
    step: AuditRow,
    selected: Boolean = false,
    title: String = step.actionKind,
    showActionKind: Boolean = false,
    showGeneration: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalMimirColors.current
    // 元信息只在字段或语言变化时重算：同一行重组（选中态切换）不再重新格式化时间与拼接。
    val language = UiLanguageState.current
    val meta = remember(
        step.timestamp,
        step.displayGeneration,
        step.actionKind,
        showGeneration,
        showActionKind,
        language,
    ) {
        buildList {
            add(formatTime(step.timestamp))
            if (showGeneration) add("副屏代次 g%1\$d".tStatic(step.displayGeneration))
            if (!showActionKind && step.actionKind.isNotEmpty()) add(step.actionKind)
        }.joinToString(" · ")
    }
    // 系统行（记忆注入/重规划）没有动作名：回退到自述/子目标/结论，不留空标题
    val displayTitle = title.ifBlank {
        step.summary?.takeIf { it.isNotBlank() }
            ?: step.subGoal.takeIf { it.isNotBlank() }
            ?: step.outcome
            ?: step.decision
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = MimirSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(16.dp)
                .fillMaxHeight()
                .drawWithCache {
                    // 尺寸变化时才重算 dp→px：滚动时每帧只重画，不再做单位换算与对象分配。
                    val x = 4.dp.toPx()
                    val dotRadius = 4.dp.toPx()
                    val dotCenterY = 6.dp.toPx()
                    val lineWidth = 1.dp.toPx()
                    val ring = Stroke(1.5.dp.toPx())
                    val lineColor = colors.pressed
                    val dotColor = colors.ink
                    onDrawBehind {
                        drawLine(
                            color = lineColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = lineWidth,
                        )
                        if (selected) {
                            drawCircle(
                                color = dotColor,
                                radius = dotRadius,
                                center = Offset(x, dotCenterY),
                                style = ring,
                            )
                        } else {
                            drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, dotCenterY))
                        }
                    }
                },
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = MimirSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.xxs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MimirSpacing.sm),
            ) {
                Text(
                    text = "%02d".format(step.stepIndex),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.muted,
                )
                Text(
                    text = displayTitle,
                    style = if (showActionKind) {
                        MaterialTheme.typography.labelMedium
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    color = colors.ink,
                )
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
        }
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(MimirSpacing.xs),
        ) {
            step.riskLevel?.let { RiskBars(level = it) }
            Text(
                text = step.decision,
                style = MaterialTheme.typography.bodySmall,
                color = colors.bodyMuted,
            )
        }
    }
}

/**
 * 功能：渲染某一步的完整证据面板（动作 / 风险与处置 / 证据 三组字段 + 模型输出）
 * 参数：step 选中的审计步骤
 * 返回：无
 *
 * 灰底圆角面板从时间轴里浮出来；截图只给路径（不引入图像加载库），
 * 与设计稿一致：证据页的"前帧"是一行 mono 路径而不是缩略图。
 */
@Composable
fun AuditStepDetail(step: AuditRow) {
    val colors = LocalMimirColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = MimirSpacing.md)
            .clip(RoundedCornerShape(MimirRadius.md))
            .background(colors.canvasSofter)
            .padding(MimirSpacing.lg),
    ) {
        Text(
            text = "第 %1\$d 步证据".t(step.stepIndex),
            style = MaterialTheme.typography.titleSmall,
            color = colors.ink,
        )
        EvidenceGroup(label = "动作".t())
        KeyValueRow(key = "当前步骤".t(), value = step.subGoal)
        KeyValueRow(key = "动作与参数".t(), value = step.paramsDigest, mono = true)
        KeyValueRow(
            key = "系统返回".t(),
            value = when (step.systemReturnValue) {
                true -> "ok".t()
                false -> "false（注入失败，可重试与否取决于幂等性）".t()
                null -> "—"
            },
            mono = true,
        )
        KeyValueRow(key = "意图状态".t(), value = step.intentStatus ?: "—", mono = true)
        KeyValueRow(key = "动作结果".t(), value = step.outcome ?: "—", mono = true)
        KeyValueRow(key = "幂等分类".t(), value = step.idempotency, mono = true)
        EvidenceGroup(label = "风险与处置".t())
        KeyValueRow(key = "风险等级".t(), value = step.riskLevel?.name ?: "—", mono = true)
        KeyValueRow(key = "处置结论".t(), value = step.decision, mono = true)
        KeyValueRow(key = "复核理由".t(), value = step.reviewReason ?: "—")
        KeyValueRow(key = "授权标识".t(), value = step.grantId ?: "—", mono = true)
        EvidenceGroup(label = "证据".t())
        KeyValueRow(key = "目标文本".t(), value = step.targetText ?: "—")
        KeyValueRow(key = "元素指纹".t(), value = step.targetFingerprint ?: "—", mono = true)
        KeyValueRow(key = "图像 token".t(), value = "${step.imageTokens}", mono = true)
        KeyValueRow(key = "验证证据".t(), value = step.verificationEvidence ?: "—")
        KeyValueRow(key = "前帧".t(), value = step.screenshotBefore ?: "—", mono = true)
        KeyValueRow(key = "后帧".t(), value = step.screenshotAfter ?: "—", mono = true)

        Text(
            text = "模型输出".t(),
            style = MaterialTheme.typography.bodySmall,
            color = colors.bodyMuted,
            modifier = Modifier.padding(top = MimirSpacing.md),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = MimirSpacing.sm)
                .clip(RoundedCornerShape(MimirRadius.input))
                .background(colors.canvas)
                .horizontalScroll(rememberScrollState())
                .padding(MimirSpacing.md),
        ) {
            Text(
                text = step.modelOutput,
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink,
                softWrap = false,
                maxLines = 1,
            )
        }
    }
}

/**
 * 功能：证据面板内的分组小标
 * 参数：label 组名
 * 返回：无
 */
@Composable
private fun EvidenceGroup(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = LocalMimirColors.current.muted,
        modifier = Modifier.padding(top = MimirSpacing.md, bottom = MimirSpacing.xxs),
    )
}