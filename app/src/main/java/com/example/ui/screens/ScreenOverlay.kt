package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable

/**
 * Wraps a full-screen page that is drawn over the main tabs (Timer, Notes, Search and so on).
 *
 * The page slides in a short way from the end edge while it fades in, and does the reverse when
 * it closes. This matches the course detail page, so every page that opens over the tabs moves
 * the same way. The page stays composed while it animates out, so it never vanishes mid-close.
 *
 * Slide directions follow the layout direction on their own, so this works right to left too.
 */
@Composable
internal fun ScreenOverlay(
    visible: Boolean,
    content: @Composable AnimatedVisibilityScope.() -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInHorizontally(
            animationSpec = tween(durationMillis = 260, easing = LinearOutSlowInEasing),
            initialOffsetX = { it / 5 }
        ) + fadeIn(animationSpec = tween(durationMillis = 200, easing = LinearOutSlowInEasing)),
        exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = 200, easing = FastOutLinearInEasing),
            targetOffsetX = { it / 5 }
        ) + fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing)),
        content = content
    )
}
