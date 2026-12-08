package com.telefiles.app.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
    /** Unified ease-out curve (unslop: one calm curve across the whole app, zero bounce). */
    val SmoothOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val SmoothInOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    const val PRESS_DURATION_MS = 140
    const val TAB_DURATION_MS = 300
    const val FOLDER_DURATION_MS = 320
    const val FADE_DURATION_MS = 240
    const val IMAGE_CROSSFADE_MS = 280
}

fun tabTransitionSpec(forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    val enter = slideInHorizontally(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS, easing = TelefilesMotion.SmoothOut),
        initialOffsetX = { fullWidth -> (fullWidth * 0.08f * dir).toInt() },
    ) + fadeIn(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS, easing = TelefilesMotion.SmoothOut),
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS - 60, easing = TelefilesMotion.SmoothOut),
        targetOffsetX = { fullWidth -> (-fullWidth * 0.06f * dir).toInt() },
    ) + fadeOut(
        animationSpec = tween(TelefilesMotion.TAB_DURATION_MS - 80, easing = TelefilesMotion.SmoothOut),
    )
    return enter togetherWith exit
}

fun folderTransitionSpec(forward: Boolean): ContentTransform {
    val dir = if (forward) 1 else -1
    val enter = slideInHorizontally(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS, easing = TelefilesMotion.SmoothOut),
        initialOffsetX = { fullWidth -> (fullWidth * 0.18f * dir).toInt() },
    ) + fadeIn(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS, easing = TelefilesMotion.SmoothOut),
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS - 60, easing = TelefilesMotion.SmoothOut),
        targetOffsetX = { fullWidth -> (-fullWidth * 0.12f * dir).toInt() },
    ) + fadeOut(
        animationSpec = tween(TelefilesMotion.FOLDER_DURATION_MS - 80, easing = TelefilesMotion.SmoothOut),
    )
    return enter togetherWith exit
}

fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.98f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = tween(
            durationMillis = TelefilesMotion.PRESS_DURATION_MS,
            easing = TelefilesMotion.SmoothOut,
        ),
        label = "press_scale",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
