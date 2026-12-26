package com.airdive.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val SkyBackground = Color(0xFF070B14)
val SkySurface = Color(0xFF0F172A)
val SkySurfaceElevated = Color(0xFF162036)
val SkyBorder = Color(0xFF24324D)
val SkyCyan = Color(0xFF38BDF8)
val SkyCyanSoft = Color(0xFF0C4A6E)
val SkyAmber = Color(0xFFF59E0B)
val SkyEmerald = Color(0xFF34D399)
val SkyCoral = Color(0xFFFB7185)
val SkyTextPrimary = Color(0xFFF8FAFC)
val SkyTextSecondary = Color(0xFF94A3B8)

private val AirDiveColorScheme = darkColorScheme(
    primary = SkyCyan,
    onPrimary = Color(0xFF041C2C),
    primaryContainer = SkyCyanSoft,
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = SkyAmber,
    onSecondary = Color(0xFF281600),
    tertiary = SkyEmerald,
    background = SkyBackground,
    onBackground = SkyTextPrimary,
    surface = SkySurface,
    onSurface = SkyTextPrimary,
    surfaceVariant = SkySurfaceElevated,
    onSurfaceVariant = SkyTextSecondary,
    outline = SkyBorder,
    error = SkyCoral
)

private val AirDiveTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        color = SkyTextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = SkyTextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = SkyTextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = SkyTextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = SkyTextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.2.sp
    )
)

@Composable
fun AirDiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AirDiveColorScheme,
        typography = AirDiveTypography,
        content = content
    )
}
