package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically

/**
 * How one screen gives way to the next across the app (owner request 2026-12-22): a fade-through. The old screen
 * fades out quickly, then the new one fades in while rising a few pixels. The web console does the same
 * (`.gs-screen-in` in v2-theme.css). With the system's remove-animations setting the change is instant.
 */
object ScreenMotion {
    const val ENTER_MS = 220
    const val ENTER_DELAY_MS = 70
    const val EXIT_MS = 110
    /** The rise, as a fraction of the screen's height (about 12–16 dp on a phone). */
    const val RISE_FRACTION = 1f / 56f

    fun transform(reduceMotion: Boolean): ContentTransform =
        if (reduceMotion) ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = null)
        else ContentTransform(
            targetContentEnter = fadeIn(tween(ENTER_MS, delayMillis = ENTER_DELAY_MS)) +
                slideInVertically(tween(ENTER_MS + 40, delayMillis = ENTER_DELAY_MS, easing = FastOutSlowInEasing)) { (it * RISE_FRACTION).toInt() },
            initialContentExit = fadeOut(tween(EXIT_MS)),
            sizeTransform = null,
        )
}

/** Fade-through between screens; see [ScreenMotion]. */
fun <S> AnimatedContentTransitionScope<S>.screenFadeThrough(reduceMotion: Boolean): ContentTransform =
    ScreenMotion.transform(reduceMotion)
