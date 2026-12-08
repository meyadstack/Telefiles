package com.telefiles.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val TelefilesBlue = Color(0xFF0284C7)
val TelefilesBlueDark = Color(0xFF0369A1)
val TelefilesBlueSoft = Color(0xFFE0F2FE)
val Slate900 = Color(0xFF0F172A)
val Slate700 = Color(0xFF334155)
val Slate500 = Color(0xFF64748B)
val Slate200 = Color(0xFFE2E8F0)
val Slate50 = Color(0xFFF8FAFC)
val DangerRed = Color(0xFFDC2626)
val SuccessGreen = Color(0xFF059669)

private val TelefilesColorScheme = lightColorScheme(
    primary = TelefilesBlue,
    onPrimary = Color.White,
    primaryContainer = TelefilesBlueSoft,
    onPrimaryContainer = TelefilesBlueDark,
    secondary = Slate700,
    onSecondary = Color.White,
    background = Color.White,
    onBackground = Slate900,
    surface = Color.White,
    onSurface = Slate900,
    surfaceVariant = Slate50,
    onSurfaceVariant = Slate500,
    outline = Slate200,
    error = DangerRed,
    onError = Color.White,
)

private val TelefilesTypography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

@Composable
fun TelefilesTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TelefilesColorScheme,
        typography = TelefilesTypography,
        content = content,
    )
}
