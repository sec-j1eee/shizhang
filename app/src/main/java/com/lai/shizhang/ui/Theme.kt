package com.lai.shizhang.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 配色跟「拾记」保持一致：暖纸色调，不用安卓默认的紫蓝。
 *
 * 记账 App 容易做成后台管理系统——表格、灰底、密密麻麻的数字。
 * 但每天打开看的是「今天还能花多少」，这件事该有点温度。
 * 所以底色是米白纸，主色是暖褐，数字用衬线感的字重压住。
 */
val WarmLight = lightColorScheme(
    primary = Color(0xFF8A6A4B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFF3E3D0),
    onPrimaryContainer = Color(0xFF3A2A18),
    secondary = Color(0xFF6E7A5C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E9D9),
    onSecondaryContainer = Color(0xFF2A3122),
    tertiary = Color(0xFF9A6A5A),
    background = Color(0xFFFCF9F4),
    onBackground = Color(0xFF352F27),
    surface = Color(0xFFFFFDF9),
    onSurface = Color(0xFF352F27),
    surfaceVariant = Color(0xFFF1EBE1),
    onSurfaceVariant = Color(0xFF6B6255),
    outline = Color(0xFFD8CDBC),
    outlineVariant = Color(0xFFE8E0D4),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

val WarmDark = darkColorScheme(
    primary = Color(0xFFDDBB95),
    onPrimary = Color(0xFF422B12),
    primaryContainer = Color(0xFF5C4026),
    onPrimaryContainer = Color(0xFFF7DFC7),
    secondary = Color(0xFFBFC9AB),
    onSecondary = Color(0xFF2A3222),
    secondaryContainer = Color(0xFF3F4833),
    onSecondaryContainer = Color(0xFFDBE5C6),
    tertiary = Color(0xFFD8B09E),
    background = Color(0xFF1A1815),
    onBackground = Color(0xFFE9E2D8),
    surface = Color(0xFF221F1B),
    onSurface = Color(0xFFE9E2D8),
    surfaceVariant = Color(0xFF2E2A24),
    onSurfaceVariant = Color(0xFFBBB2A4),
    outline = Color(0xFF6A6155),
    outlineVariant = Color(0xFF3D3830),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF5C1A16),
    onErrorContainer = Color(0xFFF9DEDC)
)

/**
 * 语义色：日常池用墨绿，娱乐池用琥珀。
 *
 * 这两个颜色不在 Material 色板里，是记账场景专属的：
 * 绿=克制、可继续；琥珀=攒下来的、可以享受。
 *
 * 注意 soft 系列用**半透明**而不是浅色实体：
 * 浅米色在深色主题下会变成一条刺眼的白条。半透明能和底色自然混合，
 * 亮暗两套主题都不用改。强调色本身取中间调，两边都够对比度。
 */
object PoolColors {
    val Daily = Color(0xFF4E8B72)
    val DailySoft = Color(0x263F6B57)
    val Fun = Color(0xFFC08A3E)
    val FunSoft = Color(0x28B8792B)
    val Over = Color(0xFFC06055)
    val OverSoft = Color(0x26A5433A)
    val Fixed = Color(0xFF8A8578)
    val FixedSoft = Color(0x1F6B6660)
    val Income = Color(0xFF5E9159)
}

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontSize = 40.sp,
        lineHeight = 46.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = (-1).sp
    ),
    headlineMedium = TextStyle(
        fontSize = 27.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun ShiZhangTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (dark) WarmDark else WarmLight,
        typography = AppTypography,
        content = content
    )
}
