package com.pratham.cloudstorage.desktop.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion

/*
 * Turning the cloud on: the weather flies from the start screen to its card, and the app arrives around it, the parts
 * that matter most first. Turning it off is the same way back, but quicker. Times are those of the approved mock-up.
 */

internal val SOFT: Easing = CubicBezierEasing(.22f, 1f, .36f, 1f)
internal val POP: Easing = CubicBezierEasing(.3f, 1.35f, .5f, 1f)
private val AWAY: Easing = CubicBezierEasing(.42f, 0f, 1f, 1f)
internal val FLIGHT: Easing = CubicBezierEasing(.5f, 0f, .15f, 1f)
internal val DROP: Easing = CubicBezierEasing(.5f, 0f, .8f, .4f)

enum class Way { NONE, ARRIVING, LEAVING }

/** In the order they arrive. [at] in milliseconds; several of the same kind follow each other by [apart]. */
enum class Part(val at: Int, val apart: Int = 40, val lasts: Int = 560) {
    HERO(430), SIDE(620, lasts = 480), SIDE_BUTTON(720), DRIVE(840), LINK(960), HEAD(1080), FILES(1140, 60), DOCK(1560), PAGE(430)
}

class Journey {
    var way by mutableStateOf(Way.NONE)
    var ms by mutableFloatStateOf(0f)
    /** Where the weather is on Home and on the start screen. */
    var card by mutableStateOf<Rect?>(null)
    var sky by mutableStateOf<Rect?>(null)

    /** 0 to 1 of a piece of the way, past its own easing. */
    fun piece(from: Int, lasts: Int, easing: Easing): Float = ((ms - from) / lasts).coerceIn(0f, 1f).let { if (it <= 0f) 0f else if (it >= 1f) 1f else easing.transform(it) }

    companion object { const val ARRIVES_MS = 2_360; const val LEAVES_MS = 1_180; const val FLIES_MS = 900 }
}

val LocalJourney = staticCompositionLocalOf { Journey() }

/** A part of the app that arrives and leaves by itself. Costs nothing while nothing moves. */
@Composable
fun Modifier.part(part: Part, n: Int = 0): Modifier {
    val journey = LocalJourney.current
    if (journey.way == Way.NONE) return this
    return graphicsLayer {
        if (journey.way == Way.ARRIVING) {
            val side = part == Part.SIDE || part == Part.SIDE_BUTTON
            val p = journey.piece(part.at + n * part.apart, part.lasts, if (side) SOFT else POP)
            alpha = p.coerceIn(0f, 1f)
            when (part) {
                Part.SIDE -> translationX = -60.dp.toPx() * (1 - p)
                Part.SIDE_BUTTON -> translationX = -14.dp.toPx() * (1 - p)
                else -> { translationY = 26.dp.toPx() * (1 - p); val s = .94f + .06f * p; scaleX = s; scaleY = s }
            }
        } else {
            val p = journey.piece(if (part == Part.PAGE) 0 else (Part.DOCK.ordinal - part.ordinal) * 22, 220, AWAY)
            alpha = 1 - p; translationY = 14.dp.toPx() * p; val s = 1 - .03f * p; scaleX = s; scaleY = s
        }
    }
}

/** The weather's place on Home. While it is on its way, the one that flies is drawn instead. */
@Composable
fun Modifier.weatherCard(): Modifier {
    val journey = LocalJourney.current
    return onGloballyPositioned { journey.card = it.boundsInRoot() }.graphicsLayer {
        alpha = when (journey.way) { Way.ARRIVING -> if (journey.ms < Journey.FLIES_MS) 0f else 1f; Way.LEAVING -> 0f; Way.NONE -> 1f }
    }
}

/** What is new comes up a little and fades in, whenever [key] changes. */
@Composable
fun Modifier.rises(key: Any?, by: Float = 10f, ms: Int = 380): Modifier {
    if (rememberReduceMotion()) return this
    val shown = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { shown.animateTo(1f, tween(ms, easing = SOFT)) }
    return graphicsLayer { alpha = shown.value.coerceIn(0f, 1f); translationY = by.dp.toPx() * (1 - shown.value) }
}
