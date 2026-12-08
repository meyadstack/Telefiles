package com.telefiles.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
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

val TelefilesBlue = Color(0xFF2451EC)
val TelefilesBlueLight = Color(0xFF5A84FF)
val DangerRed = Color(0xFFDC2626)
val Slate900 = Color(0xFF111114)

private val ThemeEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

@Immutable
data class TelefilesPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfacePill: Color,
    val surfaceMuted: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val placeholder: Color,
    val primaryButtonBg: Color,
    val primaryButtonText: Color,
    val accent: Color,
    val accentSoft: Color,
    val mintSoft: Color,
    val mintBorder: Color,
    val mintText: Color,
    val success: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerBorder: Color,
    val navActiveBg: Color,
)

private val LightTelefilesPalette = TelefilesPalette(
    isDark = false,
    canvas = Color(0xFFF4F4F6),
    surface = Color(0xFFFFFFFF),
    surfacePill = Color(0xFFEFEFF2),
    surfaceMuted = Color(0xFFF7F7F9),
    border = Color(0x14111114),
    borderStrong = Color(0x29111114),
    textPrimary = Color(0xFF111114),
    textSecondary = Color(0xFF4B4B52),
    textMuted = Color(0xFF71717A),
    placeholder = Color(0xFF8E8E93),
    primaryButtonBg = Color(0xFF111114),
    primaryButtonText = Color(0xFFFFFFFF),
    accent = Color(0xFF2451EC),
    accentSoft = Color(0xFFEBEFFF),
    mintSoft = Color(0xFFE4F7BF),
    mintBorder = Color(0xFFB5DF6E),
    mintText = Color(0xFF1A5A1A),
    success = Color(0xFF16A34A),
    danger = Color(0xFFDC2626),
    dangerSoft = Color(0xFFFEF0F0),
    dangerBorder = Color(0xFFFACBCB),
    navActiveBg = Color(0xFFEBEBEF),
)

private val DarkTelefilesPalette = TelefilesPalette(
    isDark = true,
    canvas = Color(0xFF0A0A0C),
    surface = Color(0xFF16161A),
    surfacePill = Color(0xFF232329),
    surfaceMuted = Color(0xFF1D1D22),
    border = Color(0x16FFFFFF),
    borderStrong = Color(0x2CFFFFFF),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFFB4B4BE),
    textMuted = Color(0xFF8E8E99),
    placeholder = Color(0xFF767682),
    primaryButtonBg = Color(0xFFF5F5F7),
    primaryButtonText = Color(0xFF111114),
    accent = Color(0xFF5A84FF),
    accentSoft = Color(0xFF182446),
    mintSoft = Color(0xFF172C1B),
    mintBorder = Color(0xFF2B5934),
    mintText = Color(0xFF86EFAC),
    success = Color(0xFF4ADE80),
    danger = Color(0xFFF87171),
    dangerSoft = Color(0xFF2D1619),
    dangerBorder = Color(0xFF5E2329),
    navActiveBg = Color(0xFF26262E),
)

val LocalTelefilesColors = staticCompositionLocalOf { LightTelefilesPalette }

@Composable
private fun animColor(target: Color, label: String): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 280, easing = ThemeEasing),
        label = label,
    )
    return color
}

@Composable
private fun animatedPalette(target: TelefilesPalette): TelefilesPalette = TelefilesPalette(
    isDark = target.isDark,
    canvas = animColor(target.canvas, "canvas"),
    surface = animColor(target.surface, "surface"),
    surfacePill = animColor(target.surfacePill, "surfacePill"),
    surfaceMuted = animColor(target.surfaceMuted, "surfaceMuted"),
    border = animColor(target.border, "border"),
    borderStrong = animColor(target.borderStrong, "borderStrong"),
    textPrimary = animColor(target.textPrimary, "textPrimary"),
    textSecondary = animColor(target.textSecondary, "textSecondary"),
    textMuted = animColor(target.textMuted, "textMuted"),
    placeholder = animColor(target.placeholder, "placeholder"),
    primaryButtonBg = animColor(target.primaryButtonBg, "primaryButtonBg"),
    primaryButtonText = animColor(target.primaryButtonText, "primaryButtonText"),
    accent = animColor(target.accent, "accent"),
    accentSoft = animColor(target.accentSoft, "accentSoft"),
    mintSoft = animColor(target.mintSoft, "mintSoft"),
    mintBorder = animColor(target.mintBorder, "mintBorder"),
    mintText = animColor(target.mintText, "mintText"),
    success = animColor(target.success, "success"),
    danger = animColor(target.danger, "danger"),
    dangerSoft = animColor(target.dangerSoft, "dangerSoft"),
    dangerBorder = animColor(target.dangerBorder, "dangerBorder"),
    navActiveBg = animColor(target.navActiveBg, "navActiveBg"),
)

/**
 * Keep Typography colors Unspecified so LocalContentColor always governs Buttons,
 * Snackbars, Menus, Chips, and Light <-> Dark theme switches with zero invisible text.
 */
private val TelefilesTypography = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
)

@Composable
fun telefilesTextFieldColors(containerColor: Color? = null): TextFieldColors {
    val c = LocalTelefilesColors.current
    val bg = containerColor ?: c.surfacePill
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = c.textPrimary,
        unfocusedTextColor = c.textPrimary,
        disabledTextColor = c.textMuted,
        cursorColor = c.textPrimary,
        focusedContainerColor = bg,
        unfocusedContainerColor = bg,
        disabledContainerColor = c.surfaceMuted,
        focusedBorderColor = c.borderStrong,
        unfocusedBorderColor = Color.Transparent,
        focusedLabelColor = c.textPrimary,
        unfocusedLabelColor = c.textMuted,
        focusedPlaceholderColor = c.placeholder,
        unfocusedPlaceholderColor = c.placeholder,
        focusedLeadingIconColor = c.textPrimary,
        unfocusedLeadingIconColor = c.textMuted,
        focusedTrailingIconColor = c.textPrimary,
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
    val palette = animatedPalette(if (isDark) DarkTelefilesPalette else LightTelefilesPalette)
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.primaryButtonBg,
            onPrimary = palette.primaryButtonText,
            primaryContainer = palette.surfacePill,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.textSecondary,
            onSecondary = palette.canvas,
            secondaryContainer = palette.surfacePill,
            onSecondaryContainer = palette.textPrimary,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfacePill,
            onSurfaceVariant = palette.textMuted,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfacePill,
            surfaceContainerLowest = palette.canvas,
            inverseSurface = palette.primaryButtonBg,
            inverseOnSurface = palette.primaryButtonText,
            inversePrimary = palette.accent,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = Color(0xFF450A0A),
        )
    } else {
        lightColorScheme(
            primary = palette.primaryButtonBg,
            onPrimary = palette.primaryButtonText,
            primaryContainer = palette.surfacePill,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.textSecondary,
            onSecondary = Color.White,
            secondaryContainer = palette.surfacePill,
            onSecondaryContainer = palette.textPrimary,
            background = palette.canvas,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfacePill,
            onSurfaceVariant = palette.textMuted,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfacePill,
            surfaceContainerLowest = palette.canvas,
            inverseSurface = palette.primaryButtonBg,
            inverseOnSurface = palette.primaryButtonText,
            inversePrimary = palette.accent,
            outline = palette.border,
            outlineVariant = palette.border,
            error = palette.danger,
            onError = Color.White,
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = TelefilesTypography,
    ) {
        CompositionLocalProvider(
            LocalTelefilesColors provides palette,
            LocalContentColor provides palette.textPrimary,
        ) {
            content(isDark)
        }
    }
}
