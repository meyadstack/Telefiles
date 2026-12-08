package com.telefiles.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

// Brand constants (used for fixed brand accents like gradients / camera frame)
val TelefilesBlue = Color(0xFF0284C7)
val TelefilesBlueDark = Color(0xFF0369A1)
val TelefilesBlueLight = Color(0xFF38BDF8)
val TelefilesBlueSoft = Color(0xFFE0F2FE)
val DangerRed = Color(0xFFDC2626)
val SuccessGreen = Color(0xFF059669)
val Slate900 = Color(0xFF0F172A)

@Immutable
data class TelefilesPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val surfaceSubtle: Color,
    val topBar: Color,
    val navBar: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val placeholder: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentButton: Color,
    val inputBg: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerBorder: Color,
    val success: Color,
    val successSoft: Color,
    val successBorder: Color,
    val successText: Color,
    val chipSelectedBg: Color,
    val chipSelectedText: Color,
    val heroStart: Color,
    val heroEnd: Color,
)

private val LightTelefilesPalette = TelefilesPalette(
    isDark = false,
    canvas = Color(0xFFF4F7FB),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFF8FAFC),
    surfaceSubtle = Color(0xFFF1F5F9),
    topBar = Color(0xFFFFFFFF),
    navBar = Color(0xFFFFFFFF),
    border = Color(0xFFE2E8F0),
    borderStrong = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF334155),
    textMuted = Color(0xFF64748B),
    placeholder = Color(0xFF94A3B8),
    accent = Color(0xFF0284C7),
    accentSoft = Color(0xFFE0F2FE),
    accentButton = Color(0xFF0284C7),
    inputBg = Color(0xFFFFFFFF),
    danger = Color(0xFFDC2626),
    dangerSoft = Color(0xFFFEF2F2),
    dangerBorder = Color(0xFFFECACA),
    success = Color(0xFF059669),
    successSoft = Color(0xFFECFDF5),
    successBorder = Color(0xFFA7F3D0),
    successText = Color(0xFF065F46),
    chipSelectedBg = Color(0xFFE0F2FE),
    chipSelectedText = Color(0xFF0369A1),
    heroStart = Color(0xFF0284C7),
    heroEnd = Color(0xFF0369A1),
)

private val DarkTelefilesPalette = TelefilesPalette(
    isDark = true,
    canvas = Color(0xFF0B1120),
    surface = Color(0xFF131C31),
    surfaceMuted = Color(0xFF1A2540),
    surfaceSubtle = Color(0xFF223052),
    topBar = Color(0xFF0F172A),
    navBar = Color(0xFF0F172A),
    border = Color(0xFF24324D),
    borderStrong = Color(0xFF354A70),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFFCBD5E1),
    textMuted = Color(0xFF94A3B8),
    placeholder = Color(0xFF64748B),
    accent = Color(0xFF38BDF8),
    accentSoft = Color(0xFF12304D),
    accentButton = Color(0xFF0284C7),
    inputBg = Color(0xFF172238),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0xFF35171D),
    dangerBorder = Color(0xFF7F1D1D),
    success = Color(0xFF34D399),
    successSoft = Color(0xFF0F2F28),
    successBorder = Color(0xFF14532D),
    successText = Color(0xFFA7F3D0),
    chipSelectedBg = Color(0xFF12304D),
    chipSelectedText = Color(0xFF38BDF8),
    heroStart = Color(0xFF0C4A6E),
    heroEnd = Color(0xFF075985),
)

val LocalTelefilesColors = staticCompositionLocalOf { LightTelefilesPalette }

private val TelefilesLightColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0369A1),
    secondary = Color(0xFF334155),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0284C7),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFE2E8F0),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
)

private val TelefilesDarkColorScheme = darkColorScheme(
    primary = Color(0xFF0EA5E9),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF12304D),
    onPrimaryContainer = Color(0xFF7DD3FC),
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF12304D),
    onSecondaryContainer = Color(0xFF38BDF8),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF131C31),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1A2540),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF24324D),
    outlineVariant = Color(0xFF24324D),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
)

private fun buildTypography(palette: TelefilesPalette) = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = (-0.3).sp, color = palette.textPrimary),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.2).sp, color = palette.textPrimary),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = palette.textPrimary),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp, color = palette.textPrimary),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, color = palette.textSecondary),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, color = palette.textMuted),
)

@Composable
fun telefilesTextFieldColors(): TextFieldColors {
    val c = LocalTelefilesColors.current
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.textPrimary,
        unfocusedTextColor = c.textPrimary,
        disabledTextColor = c.textMuted,
        cursorColor = c.accent,
        focusedContainerColor = c.inputBg,
        unfocusedContainerColor = c.inputBg,
        disabledContainerColor = c.surfaceMuted,
        focusedBorderColor = c.accent,
        unfocusedBorderColor = c.borderStrong,
        focusedLabelColor = c.accent,
        unfocusedLabelColor = c.textMuted,
        focusedPlaceholderColor = c.placeholder,
        unfocusedPlaceholderColor = c.placeholder,
        focusedLeadingIconColor = c.accent,
        unfocusedLeadingIconColor = c.textMuted,
        focusedTrailingIconColor = c.textSecondary,
        unfocusedTrailingIconColor = c.textMuted,
    )
}

@Composable
fun TelefilesTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable (isDark: Boolean) -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = if (isDark) DarkTelefilesPalette else LightTelefilesPalette
    val colorScheme = if (isDark) TelefilesDarkColorScheme else TelefilesLightColorScheme

    CompositionLocalProvider(LocalTelefilesColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildTypography(palette),
            content = { content(isDark) },
        )
    }
}
