package com.roni.mintlink.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.roni.mintlink.data.ThemeMode

// Warm cream / deep olive / sage palette, matching the design previews.
// Deliberately no purple or blue "AI" colours anywhere in the app.
val Cream = Color(0xFFFAF6EC)
val CreamCard = Color(0xFFFFFDF6)
val Olive = Color(0xFF4A5D23)
val OliveDeep = Color(0xFF3E4F1D)
val Sage = Color(0xFF9DB38A)
val SageSoft = Color(0xFFE3EAD3)
val Ink = Color(0xFF23281A)
val InkSoft = Color(0xFF5A6150)
val SandLine = Color(0xFFE2D9C4)
val Clay = Color(0xFFB0562F)

val DarkBg = Color(0xFF171B11)
val DarkCard = Color(0xFF222819)
val DarkCardSoft = Color(0xFF2A331F)
val DarkInk = Color(0xFFF2EDDC)
val DarkInkSoft = Color(0xFFB9C0A4)
val DarkLine = Color(0xFF39422A)
val OliveBright = Color(0xFFA9C47C)

private val LightColors = lightColorScheme(
    primary = Olive,
    onPrimary = Cream,
    primaryContainer = SageSoft,
    onPrimaryContainer = OliveDeep,
    secondary = Sage,
    onSecondary = Ink,
    secondaryContainer = SageSoft,
    onSecondaryContainer = Ink,
    background = Cream,
    onBackground = Ink,
    surface = CreamCard,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF1EAD8),
    onSurfaceVariant = InkSoft,
    outline = SandLine,
    outlineVariant = SandLine,
    error = Clay,
    onError = Cream,
)

private val DarkColors = darkColorScheme(
    primary = OliveBright,
    onPrimary = Color(0xFF1D2610),
    primaryContainer = DarkCardSoft,
    onPrimaryContainer = DarkInk,
    secondary = Sage,
    onSecondary = DarkBg,
    secondaryContainer = DarkCardSoft,
    onSecondaryContainer = DarkInk,
    background = DarkBg,
    onBackground = DarkInk,
    surface = DarkCard,
    onSurface = DarkInk,
    surfaceVariant = DarkCardSoft,
    onSurfaceVariant = DarkInkSoft,
    outline = DarkLine,
    outlineVariant = DarkLine,
    error = Color(0xFFE08A63),
    onError = Color(0xFF2A1408),
)

private val AppTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
    ),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.5.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
)

@Composable
fun MintLinkTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}
