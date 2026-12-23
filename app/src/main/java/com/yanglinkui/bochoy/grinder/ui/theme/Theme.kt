package com.yanglinkui.bochoy.grinder.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object BochoyColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF12181F)
    val Ink = Color(0xFFEFF2F6)
    val Muted = Color(0xFF9CA6B0)
    val Accent = Color(0xFF59A6FF)
    val AccentDark = Color(0xFF92C9FF)
    val BlueSoft = Color(0xFF172C46)
    val Line = Color(0xFF2A3440)
    val Danger = Color(0xFFE54C4A)
    val NavBackground = Color(0xF5091018)
    val Warm = Color(0xFFA3CFFD)
    val WarmBackground = Color(0xFF1A2F49)
    val Star = Color(0xFFAD6E00)
    val SecondaryButton = Color(0xFF17202B)
    val SegmentedBackground = Color(0xFF141B24)
    val ToastBackground = Color(0xF5292A35)
    val BeanActionsBackground = Color(0xF5050C14)
    val SliderTrack = Color(0xFF151E29)
    val SliderDisabled = Color(0xFF3F4955)
}

private val FixedDarkColors = darkColorScheme(
    primary = BochoyColors.Accent,
    onPrimary = Color.Black,
    primaryContainer = BochoyColors.BlueSoft,
    onPrimaryContainer = BochoyColors.AccentDark,
    secondary = BochoyColors.AccentDark,
    onSecondary = Color.Black,
    secondaryContainer = BochoyColors.SecondaryButton,
    onSecondaryContainer = BochoyColors.Ink,
    background = BochoyColors.Background,
    onBackground = BochoyColors.Ink,
    surface = BochoyColors.Surface,
    onSurface = BochoyColors.Ink,
    surfaceVariant = BochoyColors.SecondaryButton,
    onSurfaceVariant = BochoyColors.Muted,
    outline = BochoyColors.Line,
    error = BochoyColors.Danger,
    onError = Color.White,
    errorContainer = BochoyColors.Danger,
    onErrorContainer = Color.White,
    scrim = Color.Black,
)

private val AppTypography = Typography(
    headlineLarge = Typography().headlineLarge.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 34.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-1.2).sp,
    ),
    headlineMedium = Typography().headlineMedium.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.6).sp,
    ),
    titleLarge = Typography().titleLarge.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = Typography().titleMedium.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = Typography().bodyLarge.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 16.sp,
    ),
    bodyMedium = Typography().bodyMedium.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
    ),
    labelSmall = Typography().labelSmall.copy(
        fontFamily = FontFamily.SansSerif,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    ),
)

private val AppShapes = androidx.compose.material3.Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun BochoyGrinderTheme(content: @Composable () -> Unit) {
    // Intentionally fixed: dynamic Material You color and a light scheme are out of scope.
    MaterialTheme(
        colorScheme = FixedDarkColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
