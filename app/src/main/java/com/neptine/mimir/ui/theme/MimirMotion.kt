package com.neptine.mimir.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/**
 * 页面转场的时长与曲线。
 *
 * 参照 Material 3 motion：一级页用 fade-through，二级页用 shared-axis X，
 * 接管页用 shared-axis Y；返回比进入略快。数值集中在这里，避免每个页面各写一套。
 */
object MimirMotion {

    /** 一级页（抽屉切换）进入时长。 */
    const val tabEnterMs = 180

    /** 一级页退出时长。 */
    const val tabExitMs = 120

    /** 二级页压入/父页退场的主时长。 */
    const val pageMs = 280

    /** 二级页返回/父页回归的主时长。 */
    const val pagePopMs = 220

    /** 接管页进入时长。 */
    const val takeoverMs = 280

    /** 接管页退出时长。 */
    const val takeoverPopMs = 220

    /** 系统关闭动画时的交叉淡入时长。 */
    const val reducedMs = 120

    /** Material 3 emphasized decelerate：用于进入与回归。 */
    val emphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Material 3 emphasized accelerate：用于退出。 */
    val emphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 标准曲线：一级页淡入淡出。 */
    val standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
