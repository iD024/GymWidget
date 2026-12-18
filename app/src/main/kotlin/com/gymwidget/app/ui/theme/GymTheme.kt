package com.gymwidget.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Graphite and lime design tokens.
 */
object GymColors {
    val Canvas = Color(0xFF0D0F10)
    val Surface = Color(0xFF191C1E)
    val SurfaceRecessed = Color(0xFF25292C)
    val Border = Color(0xFF313638)
    val BorderStrong = Color(0xFF535B60)

    val Ink = Color(0xFFF5F7F8)
    val Muted = Color(0xFFB2BABD)
    val Subtle = Color(0xFF949DA2)

    val Accent = Color(0xFFC1F76A)
    val OnAccent = Color(0xFF0D0F10)
    val Rest = Color(0xFFB1CCFF)
    val RestSurface = Color(0xFF182435)
    val Success = Color(0xFF80E2B4)
    val DangerSurface = Color(0xFF3C2026)
    val DangerText = Color(0xFFFFA7AD)
}

private val GymColorScheme = darkColorScheme(
    primary = GymColors.Accent,
    primaryContainer = GymColors.SurfaceRecessed,
    onPrimaryContainer = GymColors.Accent,
    onPrimary = GymColors.OnAccent,
    secondary = GymColors.Rest,
    onSecondary = GymColors.Canvas,
    tertiary = GymColors.Success,
    background = GymColors.Canvas,
    onBackground = GymColors.Ink,
    surface = GymColors.Surface,
    onSurface = GymColors.Ink,
    surfaceVariant = GymColors.SurfaceRecessed,
    onSurfaceVariant = GymColors.Muted,
    outline = GymColors.Border,
    outlineVariant = GymColors.BorderStrong,
    error = GymColors.DangerText,
    errorContainer = GymColors.DangerSurface,
)

private val GymShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
)

val EyebrowStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Bold,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 1.4.sp,
    color = GymColors.Muted,
)

val TabularMetricStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Bold,
    fontSize = 30.sp,
    lineHeight = 36.sp,
    letterSpacing = (-0.4).sp,
    fontFeatureSettings = "tnum",
    color = GymColors.Ink,
)

val TabularBodyStyle = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = FontWeight.Medium,
    fontSize = 14.sp,
    lineHeight = 20.sp,
    fontFeatureSettings = "tnum",
    color = GymColors.Muted,
)

val CodeInputStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Normal,
    fontSize = 11.sp,
    lineHeight = 15.sp,
    color = GymColors.Ink,
)

private val GymTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.5).sp,
        color = GymColors.Ink,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.2).sp,
        color = GymColors.Ink,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = GymColors.Ink,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = GymColors.Ink,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = GymColors.Muted,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun GymWidgetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GymColorScheme,
        typography = GymTypography,
        shapes = GymShapes,
        content = content,
    )
}
