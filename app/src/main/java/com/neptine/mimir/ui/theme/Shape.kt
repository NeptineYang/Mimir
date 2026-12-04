package com.neptine.mimir.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * 圆角刻度（Duet 设计系统）：胶囊 999、卡片 16、提示条 12、输入框 8。
 * 胶囊只用于按钮与 chips；卡片与面板用 16，不用更小的圆角包大卡片。
 */
object MimirRadius {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 16.dp
    val xl = 20.dp
    val pill = 9999.dp
    val full = 9999.dp

    /** 提示条 / banner。 */
    val banner = 12.dp

    /** 输入框。 */
    val input = 8.dp
}

/** Material3 圆角槽位；只覆盖用得到的五档。 */
val MimirShapes = Shapes(
    extraSmall = RoundedCornerShape(MimirRadius.xs),
    small = RoundedCornerShape(MimirRadius.sm),
    medium = RoundedCornerShape(MimirRadius.md),
    large = RoundedCornerShape(MimirRadius.lg),
    extraLarge = RoundedCornerShape(MimirRadius.xl),
)