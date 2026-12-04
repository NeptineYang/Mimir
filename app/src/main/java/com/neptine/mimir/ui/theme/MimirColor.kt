package com.neptine.mimir.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 功能：承载 Mimir Duet（Uber 系黑白胶囊）设计系统的全部语义色
 * 参数：无（由 LightMimirColors 提供实例）
 * 返回：无
 *
 * 色彩纪律：画布与控件只用黑白灰阶；信号红只出现在阻断 / 失败 / 破坏性操作；
 * 吉祥物 PNG 是界面唯一的彩色来源。状态区分靠形状图形（StatusGlyph），不靠色相。
 */
@Immutable
data class MimirColors(
    /** 页面画布：纯白。 */
    val canvas: Color,
    /** 浮层白面：弹窗、底部 Sheet。 */
    val surface: Color,
    /** 正文与标题：纯黑。 */
    val ink: Color,
    /** 主 CTA 填充：纯黑胶囊。 */
    val primary: Color,
    /** 品牌纯黑。 */
    val black: Color,
    /** 次级面：输入框底、未选胶囊、次操作按钮。 */
    val canvasSoft: Color,
    /** 卡片底：比 canvasSoft 更浅一档。 */
    val canvasSofter: Color,
    /** 按压态与细线：灰阶第三档。 */
    val pressed: Color,
    /** 深色卡底：黑卡 / 凭据锁卡 / 黑 banner。 */
    val elevated: Color,
    /** 标准分隔细线。 */
    val hairline: Color,
    /** 次级边线。 */
    val borderLight: Color,
    /** 卡片包边。 */
    val cardBorder: Color,
    /** 占位与弱信息灰。 */
    val muted: Color,
    /** 三级文字灰。 */
    val slate: Color,
    /** 次级正文灰。 */
    val bodyMuted: Color,
    /** 信号红：阻断 / 失败 / 删除。 */
    val error: Color,
    /** 错误提示洗底。 */
    val redWash: Color,
    /** 深色底上的文字。 */
    val onDark: Color,
)

/** 浅色主题令牌实例；全局唯一主题，接管页用 [TakeoverDarkColors] 局部覆盖。 */
val LightMimirColors = MimirColors(
    canvas = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    ink = Color(0xFF000000),
    primary = Color(0xFF000000),
    black = Color(0xFF000000),
    canvasSoft = Color(0xFFEFEFEF),
    canvasSofter = Color(0xFFF3F3F3),
    pressed = Color(0xFFE2E2E2),
    elevated = Color(0xFF282828),
    hairline = Color(0xFFE2E2E2),
    borderLight = Color(0xFFE2E2E2),
    cardBorder = Color(0xFFE2E2E2),
    muted = Color(0xFFAFAFAF),
    slate = Color(0xFF5E5E5E),
    bodyMuted = Color(0xFF5E5E5E),
    error = Color(0xFFE11900),
    redWash = Color(0xFFFFF0EE),
    onDark = Color(0xFFFFFFFF),
)

/**
 * 接管页深色令牌：黑底沉浸，白色手机框与白色处置面板在其上自成浅色岛。
 * 仅供 TakeoverScreen 局部 CompositionLocalProvider 使用，不做全局深色主题。
 */
val TakeoverDarkColors = LightMimirColors.copy(
    canvas = Color(0xFF000000),
    surface = Color(0xFF000000),
    ink = Color(0xFFFFFFFF),
    primary = Color(0xFFFFFFFF),
    canvasSoft = Color(0xFF1F1F1F),
    canvasSofter = Color(0xFF17171C),
    pressed = Color(0xFF282828),
    hairline = Color(0xFF282828),
    borderLight = Color(0xFF282828),
    cardBorder = Color(0xFF282828),
    slate = Color(0xFFAFAFAF),
    bodyMuted = Color(0xFFAFAFAF),
    redWash = Color(0xFF331512),
)

/** 主题令牌入口；组件通过 LocalMimirColors.current 读取。 */
val LocalMimirColors = staticCompositionLocalOf { LightMimirColors }