package com.example.ui.screens

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.coroutines.cancellation.CancellationException

/**
 * Wraps a full-screen page that is drawn over the main tabs (Timer, Notes, Search and so on).
 *
 * The page slides in a short way from the end edge while it fades in, and does the reverse when
 * it closes. This matches the course detail page, so every page that opens over the tabs moves
 * the same way. The page stays composed while it animates out, so it never vanishes mid-close.
 *
 * Slide directions follow the layout direction on their own, so this works right to left too.
 *
 * @param onPredictiveBack when set, the page closes with the system back gesture and follows the
 * finger while it is swiped: it shrinks a little, rounds its corners and fades. Letting go early
 * springs it back; completing the gesture calls this and the normal exit animation finishes the
 * job. Leave it null for pages that handle back themselves (for example, those with inner steps).
 */
@Composable
internal fun ScreenOverlay(
    visible: Boolean,
    onPredictiveBack: (() -> Unit)? = null,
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
        ) + fadeOut(animationSpec = tween(durationMillis = 160, easing = FastOutLinearInEasing))
    ) {
        if (onPredictiveBack == null) {
            content()
        } else {
            // 0 = resting, 1 = the gesture is fully swiped.
            val backProgress = remember { Animatable(0f) }
            PredictiveBackHandler(enabled = visible) { events ->
                try {
                    events.collect { backProgress.snapTo(it.progress) }
                    onPredictiveBack()
                } catch (e: CancellationException) {
                    // The user let go before the end: spring back to rest, then pass the
                    // cancellation on, as coroutines expect.
                    backProgress.animateTo(0f, tween(durationMillis = 180))
                    throw e
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = backProgress.value
                        val scale = 1f - 0.1f * p
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.25f * p
                        shape = RoundedCornerShape((32f * p).dp)
                        clip = p > 0f
                    }
            ) {
                content()
            }
        }
    }
}
