package com.telefiles.app.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

object TelefilesMotion {
    /** Smooth decelerating curve (Apple/Material emphasized feel). */
    val SmoothOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Balanced ease-in-out for symmetric transitions (theme, toggles). */
    val SmoothInOut = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    const val TAB_DURATION_MS = 320
    const val FOLDER_DURATION_MS = 340
    const val FADE_DURATION_MS = 280
    const val THEME_DURATION_MS = 360
    const val IMAGE_CROSSFADE_MS = 320
}

fun tabTransitionSpec(forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    val enter = slideInHorizontally(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS, easing = TelefilesMotion.SmoothOut),
        initialOffsetX = { fullWidth -> (fullWidth * 0.10f * dir).toInt() },
    ) + fadeIn(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS, easing = TelefilesMotion.SmoothOut),
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS - 40, easing = TelefilesMotion.SmoothInOut),
        targetOffsetX = { fullWidth -> (-fullWidth * 0.08f * dir).toInt() },
    ) + fadeOut(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS - 60, easing = TelefilesMotion.SmoothInOut),
    )
    return enter togetherWith exit
}

fun folderTransitionSpec(forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    val enter = slideInHorizontally(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS, easing = TelefilesMotion.SmoothOut),
        initialOffsetX = { fullWidth -> (fullWidth * 0.22f * dir).toInt() },
    ) + fadeIn(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS, easing = TelefilesMotion.SmoothOut),
    ) + scaleIn(
        initialScale = if (forward) 0.97f else 1.02f,
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS, easing = TelefilesMotion.SmoothOut),
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS - 40, easing = TelefilesMotion.SmoothInOut),
        targetOffsetX = { fullWidth -> (-fullWidth * 0.16f * dir).toInt() },
    ) + fadeOut(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS - 60, easing = TelefilesMotion.SmoothInOut),
    ) + scaleOut(
        targetScale = if (forward) 0.97f else 0.98f,
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS - 40, easing = TelefilesMotion.SmoothInOut),
    )
    return enter togetherWith exit
}

fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.975f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "press_scale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
