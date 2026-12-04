package com.neptine.mimir.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 功能：把 Duet 语义色映射进 Material3 的槽位
 * 参数：无
 * 返回：无
 *
 * surfaceTint 置透明：本设计扁平、不用投影、靠白 / 灰阶交替分层，
 * M3 的 elevation 染色会直接抵消这层意图。信号红只挂 error 槽。
 */
internal val MimirLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF000000),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEFEFEF),
    onPrimaryContainer = Color(0xFF000000),
    inversePrimary = Color(0xFFFFFFFF),

    secondary = Color(0xFF5E5E5E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF3F3F3),
    onSecondaryContainer = Color(0xFF000000),

    tertiary = Color(0xFF282828),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3F3F3),
    onTertiaryContainer = Color(0xFF000000),

    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),

    surfaceVariant = Color(0xFFEFEFEF),
    onSurfaceVariant = Color(0xFF5E5E5E),
    surfaceTint = Color.Transparent,

    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFEFEFEF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F3F3),
    surfaceContainer = Color(0xFFEFEFEF),
    surfaceContainerHigh = Color(0xFFE2E2E2),
    surfaceContainerHighest = Color(0xFFE2E2E2),

    inverseSurface = Color(0xFF000000),
    inverseOnSurface = Color(0xFFFFFFFF),

    error = Color(0xFFE11900),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFF0EE),
    onErrorContainer = Color(0xFFE11900),

    outline = Color(0xFFE2E2E2),
    outlineVariant = Color(0xFFE2E2E2),
    scrim = Color(0xFF000000),
)