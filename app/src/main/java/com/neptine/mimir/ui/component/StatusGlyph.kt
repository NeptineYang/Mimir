package com.neptine.mimir.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.neptine.mimir.core.contract.RiskLevel
import com.neptine.mimir.core.contract.TaskState
import com.neptine.mimir.ui.theme.LocalMimirColors

/** 状态形状：形状先于颜色，色盲与灰度下也能区分。 */
enum class StatusShape {
    DoneCircle,
    RunningPie,
    NeedTriangle,
    ConfirmDiamond,
    BlockedSquare,
    FailedCross,
    CancelSquare,
}

/**
 * 功能：把任务状态映射为形状图形
 * 参数：state 任务状态
 * 返回：对应形状
 *
 * 完成=实心圆+勾；执行中=半圆饼；需你=三角；需确认=菱形；
 * 已阻断=红方块；失败=红叉；取消=灰方块。
 */
fun statusShapeOf(state: TaskState): StatusShape = when (state) {
    TaskState.DONE, TaskState.DONE_READBACK, TaskState.VERIFIED_BY_HUMAN -> StatusShape.DoneCircle
    TaskState.CREATED, TaskState.PLANNING, TaskState.EXECUTING,
    TaskState.RECONCILING, TaskState.VERIFYING,
    -> StatusShape.RunningPie
    TaskState.NEED_HUMAN -> StatusShape.NeedTriangle
    TaskState.COMPLETED_UNVERIFIED -> StatusShape.ConfirmDiamond
    TaskState.FAILED -> StatusShape.FailedCross
    TaskState.ABORTED -> StatusShape.CancelSquare
}

/**
 * 功能：渲染状态形状图形
 * 参数：shape 形状；modifier 修饰符；size 边长；onDark 是否深色底（三角反白）
 * 返回：无
 *
 * 只有阻断 / 失败用信号红，其余黑灰；深色底上三角反白，其余不变。
 */
@Composable
fun StatusGlyph(
    shape: StatusShape,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    onDark: Boolean = false,
) {
    val colors = LocalMimirColors.current
    val ink = if (onDark) colors.onDark else colors.ink
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.14f
        when (shape) {
            StatusShape.DoneCircle -> {
                drawCircle(color = ink, radius = w / 2f)
                val check = Path().apply {
                    moveTo(w * 0.28f, h * 0.52f)
                    lineTo(w * 0.44f, h * 0.68f)
                    lineTo(w * 0.74f, h * 0.36f)
                }
                drawPath(check, color = Color.White, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            StatusShape.RunningPie -> {
                drawArc(
                    color = ink,
                    startAngle = 90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    style = Fill,
                )
                drawCircle(color = ink, radius = w / 2f - stroke / 2f, style = Stroke(stroke))
            }
            StatusShape.NeedTriangle -> {
                val tri = Path().apply {
                    moveTo(w / 2f, h * 0.08f)
                    lineTo(w * 0.96f, h * 0.92f)
                    lineTo(w * 0.04f, h * 0.92f)
                    close()
                }
                drawPath(tri, color = ink)
            }
            StatusShape.ConfirmDiamond -> {
                val dia = Path().apply {
                    moveTo(w / 2f, 0f)
                    lineTo(w, h / 2f)
                    lineTo(w / 2f, h)
                    lineTo(0f, h / 2f)
                    close()
                }
                drawPath(dia, color = colors.slate)
            }
            StatusShape.BlockedSquare -> drawRect(color = colors.error)
            StatusShape.FailedCross -> {
                drawLine(colors.error, Offset(w * 0.12f, h * 0.12f), Offset(w * 0.88f, h * 0.88f), stroke, StrokeCap.Round)
                drawLine(colors.error, Offset(w * 0.88f, h * 0.12f), Offset(w * 0.12f, h * 0.88f), stroke, StrokeCap.Round)
            }
            StatusShape.CancelSquare -> drawRect(color = colors.muted)
        }
    }
}

/**
 * 功能：渲染风险等级竖条（1–3 根，3 级信号红）
 * 参数：level 风险等级；modifier 修饰符
 * 返回：无
 *
 * L0 一根弱灰、L1 一根灰、L2A 两根灰、L2B 三根红；高度递增，灰度下可读。
 */
@Composable
fun RiskBars(level: RiskLevel, modifier: Modifier = Modifier) {
    val colors = LocalMimirColors.current
    val (count, color) = when (level) {
        RiskLevel.L0 -> 1 to colors.muted
        RiskLevel.L1 -> 1 to colors.slate
        RiskLevel.L2A -> 2 to colors.slate
        RiskLevel.L2B -> 3 to colors.error
    }
    Canvas(modifier = modifier.size(width = 14.dp, height = 12.dp)) {
        val barW = size.width / 5f
        val gap = barW / 2f
        val heights = listOf(0.4f, 0.7f, 1f)
        repeat(count) { i ->
            val barH = size.height * heights[i]
            drawRect(
                color = color,
                topLeft = Offset(i * (barW + gap), size.height - barH),
                size = Size(barW, barH),
            )
        }
    }
}