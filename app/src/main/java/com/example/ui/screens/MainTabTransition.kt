package com.example.ui.screens

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/** How long the old tab takes to fade out. The new tab starts fading in right after. */
private const val TAB_FADE_OUT_MS = 90

/** How long the new tab takes to fade in. */
private const val TAB_FADE_IN_MS = 210

/** The slide runs for the whole transition, so the movement never stops before the fade does. */
private const val TAB_SLIDE_MS = TAB_FADE_OUT_MS + TAB_FADE_IN_MS

/** The tab only drifts a short way (a tenth of the screen), so it feels like a nudge, not a page turn. */
private const val TAB_SLIDE_FRACTION = 10

/**
 * The transition between two pages of the bottom bar (main tabs, or More pages that sit in the bar).
 *
 * The old tab fades out while drifting a little towards where you came from, then the new tab fades
 * in while drifting into place. Going to a tab on the right moves the content left and the other
 * way round, so the motion matches the order of the tabs in the bottom bar. Because it is a
 * short drift with a fade, it looks the same whether you move one tab or four.
 *
 * @param isRtl true when the layout is right to left, where the bottom bar is mirrored too.
 * @param positionOf where a tab sits in the bottom bar, counting from the start. The bar can be
 * rearranged by the person.
 */
internal fun <T> AnimatedContentTransitionScope<T>.mainTabTransition(
    isRtl: Boolean,
    positionOf: (T) -> Int
): ContentTransform {
    val movesForward = positionOf(targetState) >= positionOf(initialState)
    // 1 means the new tab arrives from the right; -1 means from the left.
    val direction = if (movesForward != isRtl) 1 else -1

    val enter = slideInHorizontally(
        animationSpec = tween(durationMillis = TAB_SLIDE_MS, easing = FastOutSlowInEasing),
        initialOffsetX = { fullWidth -> direction * fullWidth / TAB_SLIDE_FRACTION }
    ) + fadeIn(
        animationSpec = tween(
            durationMillis = TAB_FADE_IN_MS,
            delayMillis = TAB_FADE_OUT_MS,
            easing = LinearOutSlowInEasing
        )
    )
    val exit = slideOutHorizontally(
        animationSpec = tween(durationMillis = TAB_SLIDE_MS, easing = FastOutSlowInEasing),
        targetOffsetX = { fullWidth -> -direction * fullWidth / TAB_SLIDE_FRACTION }
    ) + fadeOut(
        animationSpec = tween(durationMillis = TAB_FADE_OUT_MS, easing = FastOutLinearInEasing)
    )
    return enter togetherWith exit
}
