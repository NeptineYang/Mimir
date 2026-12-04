package com.neptine.mimir.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.neptine.mimir.R

/**
 * 是否为正文与标题启用打包字体。
 *
 * 打包的 Inter 变量字体只有拉丁字形，中文必然回落到系统字体（Noto Sans CJK SC）。
 * 若真机上发现中英字面对比过大，把这里置 false：正文与标题退回系统字体，
 * 只保留 JetBrains Mono（数字/技术值）一族，是最小割裂的退路。
 */
private const val UseBundledText = true

/**
 * 功能：构造 Inter 变量字体的一个字重实例
 * 参数：weight 字重数值（400/500/700）
 * 返回：带 wght 轴变体设置的 Font
 *
 * 变量字体必须显式给 FontVariation，否则不同字重会落到同一个默认实例。
 */
private fun interInstance(weight: Int): Font = Font(
    resId = R.font.inter_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/**
 * 正文族：Inter（变量字体 400/500/700）。缺字时由系统 fallback 补中文。
 * 中文页标题也走这一族（headline 槽），保证中英混排字面一致。
 */
val InterText: FontFamily = if (UseBundledText) {
    FontFamily(interInstance(400), interInstance(500), interInstance(700))
} else {
    FontFamily.Default
}

/**
 * 展示族：Inter Display 角色由同一 Inter 变量字体承担（opsz+wght 轴）。
 * 只用于纯拉丁与数字（统计大数字、编号、时间），含中文的标题一律走 InterText。
 */
val InterDisplay = FontFamily(interInstance(500), interInstance(700))

/** 数字/技术值族：JetBrains Mono。承载 mono 13 的元数据、代码与标识。 */
val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
)

/**
 * 功能：提供 15 个 Material3 排版槽位
 * 参数：无
 * 返回：无
 *
 * 按 Duet tokens 落槽：页标题 30/700、区块标题 20/700、列表标题 16/500、
 * 正文 14/400 行高 20、辅助 12/400、mono 13。display 槽仅限纯拉丁数字。
 */
val MimirTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp,
    ),
    displaySmall = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterText,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
    ),
)

/** 排版槽位之外的专用样式；只放无法用槽位表达的场景。 */
object MimirType {

    /**
     * 数字样式：等宽数字 + Medium 字重。
     * 数值（步数、token、时间戳）单独成 Text，避免与中文混排后宽度随字数跳动。
     */
    val Numeric = TextStyle(
        fontFamily = InterDisplay,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
    )

    /** 技术值样式：JetBrains Mono 13，承载元数据、代码、标识（tap(#18)、T-0412）。 */
    val Mono = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    )

    /** 版本脚注：mono 小字号，用于抽屉底与设置页脚。 */
    val Brand = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.5.sp,
    )
}