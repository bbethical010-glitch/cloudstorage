package com.pratham.cloudstorage.ui_v2.components.weather

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.theme.GraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/*
 * The Weather element, ported from docs/design/redesign/v2/element.js (DRAW.weather) into Compose Canvas.
 * Geometry is the approved 200×200 drawing; timings and keyframes match its CSS. Graphite recolour:
 * no hard shadow, outlines in the text colour, mustard for sun/moon/stars/bolt, info blue for rain,
 * neutral for fog and the error colour for the "needs you" badge. Frame 0 of every animation is the
 * rest pose, which is also the still version used for reduced motion.
 */

private const val OUTLINE = 2.5f
private val EASE = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val EASE_IN = CubicBezierEasing(0.42f, 0f, 1f, 1f)

private val CLOUD = parse("M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z")
private val MOON = parse("M112 36a56 56 0 1 0 0 112a70 70 0 0 1 0-112z")
private val HORIZON_SUN = parse("M52 136a48 48 0 0 1 96 0z")
private val ARROW = parse("M100 184V150M84 164l16-16 16 16")
private val BOLT = parse("M108 108l-18 38h28l-16 44")
private val WIND = listOf("M24 138h104a16 16 0 0 0 0-32", "M24 162h128a12 12 0 0 1 0 24", "M40 186h72").map(::parse)

private fun parse(d: String): Path = PathParser().parsePathString(d).toPath()

/** True when the system asks for no animation (Settings → Accessibility → Remove animations). */
@Composable
fun rememberReduceMotion(): Boolean {
    if (LocalInspectionMode.current) return false
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/**
 * Draws the weather for [state]. TalkBack reads "Status: <title>. <line>". With [still] (or the system's
 * remove-animations setting) it draws the rest pose without running any animation.
 */
@Composable
fun WeatherElement(
    state: WeatherState,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
    still: Boolean = rememberReduceMotion(),
    contentDescription: String? = "Status: ${state.title}. ${state.line}",
) {
    val c = GraphiteTheme.colors
    val t = rememberWeatherTimeline(still)
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
    ) {
        scale(this.size.minDimension / 200f, pivot = Offset.Zero) {
            drawWeather(state, c, t)
        }
    }
}

/**
 * One clock per kind of motion, each 0..1 and exactly 0 (the rest pose) when still. Staggered items
 * (raindrops, snowflakes, wind lines, fog bands, stars) share their kind's clock and apply their CSS
 * animation-delay as a phase shift, so the element runs at most 12 animations.
 */
private class WeatherTimeline(
    val drift: State<Float>, val turn: State<Float>, val pulse: State<Float>, val rain: State<Float>,
    val snow: State<Float>, val flash: State<Float>, val wind: State<Float>, val fog: State<Float>,
    val twinkle: State<Float>, val rise: State<Float>, val arrow: State<Float>, val hop: State<Float>,
)

private val REST: State<Float> = object : State<Float> { override val value = 0f }
private val STILL_TIMELINE = WeatherTimeline(REST, REST, REST, REST, REST, REST, REST, REST, REST, REST, REST, REST)

@Composable
private fun rememberWeatherTimeline(still: Boolean): WeatherTimeline {
    if (still) return STILL_TIMELINE
    val anim = rememberInfiniteTransition(label = "weather")
    @Composable
    fun loop(ms: Int, easing: Easing = LinearEasing, mode: RepeatMode = RepeatMode.Restart): State<Float> =
        anim.animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = easing), mode), label = "weather-$ms")
    return WeatherTimeline(
        drift = loop(6000), turn = loop(48000), pulse = loop(3000), rain = loop(800), snow = loop(2200),
        flash = loop(3000), wind = loop(2400), fog = loop(3400), twinkle = loop(2000),
        rise = loop(3000, EASE, RepeatMode.Reverse), arrow = loop(2000), hop = loop(2200),
    )
}

/** Phase shifted by a CSS animation-delay expressed as a fraction of the loop. */
private fun State<Float>.shifted(fraction: Float): Float =
    if (this === REST) 0f else ((value + 1f - fraction) % 1f) // still: every item at its rest pose

/** Piecewise ease-in-out between keyframes [(t, v)], t ascending in 0..1. */
private fun keyframes(p: Float, vararg frames: Pair<Float, Float>): Float {
    for (i in 0 until frames.size - 1) {
        val (t0, v0) = frames[i]
        val (t1, v1) = frames[i + 1]
        if (p in t0..t1) {
            val f = if (t1 == t0) 1f else EASE.transform((p - t0) / (t1 - t0))
            return v0 + (v1 - v0) * f
        }
    }
    return frames.last().second
}

private fun DrawScope.drawWeather(s: WeatherState, c: GraphiteColors, t: WeatherTimeline) {
    when (s) {
        WeatherState.Off -> {
            translate(-24f, 14f) { fillAndOutline(MOON, c.secondary, c) }
            listOf(Triple(150f, 46f, 0f), Triple(166f, 74f, .25f), Triple(134f, 26f, .5f), Triple(174f, 50f, .75f)).forEachIndexed { i, (x, y, d) ->
                val p = t.twinkle.shifted(d)
                val k = keyframes(p, 0f to 1f, .5f to .6f, 1f to 1f)
                val a = keyframes(p, 0f to 1f, .5f to .3f, 1f to 1f)
                scale(k, pivot = Offset(x, y)) {
                    val star = Path().apply { moveTo(x, y - 7); lineTo(x + 3, y); lineTo(x, y + 7); lineTo(x - 3, y); close() }
                    drawPath(star, c.secondary.copy(alpha = a))
                    drawPath(star, c.text.copy(alpha = a), style = Stroke(2f, join = StrokeJoin.Round))
                }
            }
        }
        WeatherState.Starting -> {
            drawLine(c.text, Offset(24f, 136f), Offset(176f, 136f), OUTLINE, StrokeCap.Round)
            val dy = 30f * (1f - t.rise.value)
            clipRect(0f, 0f, 200f, 134f) {
                translate(0f, dy) {
                    rays(100f, 136f, 58f, 70f, 7, c, 0f)
                    fillAndOutline(HORIZON_SUN, c.secondary, c)
                }
            }
            translate(0f, keyframes(t.arrow.value, 0f to 0f, .5f to -8f, 1f to 0f)) {
                drawPath(ARROW, c.text, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        WeatherState.On -> {
            sunAt(66f, 62f, 24f, c, t)
            cloud(14f, 40f, c.surface, c, t)
        }
        WeatherState.Busy -> {
            cloud(0f, -10f, c.surface, c, t)
            listOf(64f to 0f, 88f to .375f, 112f to .75f, 136f to .1875f).forEachIndexed { i, (x, d) ->
                val p = EASE_IN.transform(t.rain.shifted(d))
                drawLine(c.info.copy(alpha = .9f * (1f - p)), Offset(x, 136f + 44f * p), Offset(x, 152f + 44f * p), 6f, StrokeCap.Round)
            }
        }
        WeatherState.Waiting -> {
            cloud(0f, -26f, c.surface2, c, t)
            WIND.forEachIndexed { i, path -> drawWindLine(path, t.wind.shifted(i * 0.125f), c) }
        }
        WeatherState.Local -> {
            sunAt(116f, 44f, 18f, c, t)
            cloud(0f, 40f, c.surface, c, t)
        }
        WeatherState.NoFolder -> {
            cloud(0f, -16f, c.surface, c, t)
            val p = t.flash.value
            val a = when {
                p < .20f -> 1f; p < .22f -> 1f - (p - .20f) / .02f * .85f; p < .56f -> .15f; p < .58f -> .15f + (p - .56f) / .02f * .85f
                p < .66f -> 1f; p < .68f -> 1f - (p - .66f) / .02f * .85f; p < .96f -> .15f; else -> .15f + (p - .96f) / .04f * .85f
            }
            drawPath(BOLT, c.secondary.copy(alpha = a))
            drawPath(BOLT, c.text.copy(alpha = a), style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            badge(c, t)
        }
        WeatherState.Offline -> {
            listOf(Triple(52f, 28f, 0f), Triple(76f, 32f, .147f), Triple(100f, 24f, .294f), Triple(124f, 30f, .441f), Triple(148f, 20f, .235f)).forEachIndexed { i, (y, w, d) ->
                val p = t.fog.shifted(d)
                val dx = keyframes(p, 0f to 0f, .5f to 12f, 1f to 0f)
                val a = keyframes(p, 0f to .9f, .5f to .35f, 1f to .9f)
                drawLine(c.neutral.copy(alpha = a), Offset(100f - w * 2 + dx, y), Offset(100f + w * 2 + dx, y), 9f, StrokeCap.Round)
            }
        }
        WeatherState.Needs -> {
            cloud(0f, -18f, c.infoBg, c, t)
            listOf(64f to 0f, 88f to .227f, 112f to .091f, 136f to .318f, 76f to .455f, 124f to .182f).forEachIndexed { i, (x, d) ->
                val p = EASE_IN.transform(t.snow.shifted(d))
                val side = if (i % 2 == 1) -1f else 1f
                val dx = keyframes(p, 0f to 0f, .5f to 8f * side, 1f to 0f)
                val a = .9f * (1f - p)
                val center = Offset(x + dx, 140f + 48f * p)
                drawCircle(c.surface.copy(alpha = a), 5.5f, center)
                drawCircle(c.text.copy(alpha = a), 5.5f, center, style = Stroke(2.5f))
            }
            badge(c, t)
        }
    }
}

private fun DrawScope.fillAndOutline(path: Path, fill: Color, c: GraphiteColors) {
    drawPath(path, fill)
    drawPath(path, c.text, style = Stroke(OUTLINE, join = StrokeJoin.Round))
}

private fun DrawScope.cloud(x: Float, y: Float, fill: Color, c: GraphiteColors, t: WeatherTimeline) {
    val dx = keyframes(t.drift.value, 0f to 0f, .25f to 6f, .75f to -6f, 1f to 0f)
    translate(x + dx, y) { fillAndOutline(CLOUD, fill, c) }
}

private fun DrawScope.rays(cx: Float, cy: Float, r1: Float, r2: Float, n: Int, c: GraphiteColors, turnDegrees: Float) {
    rotate(turnDegrees, pivot = Offset(cx, cy)) {
        for (i in 0 until n) {
            rotate(i * 360f / n, pivot = Offset(cx, cy)) {
                drawLine(c.text, Offset(cx, cy - r1), Offset(cx, cy - r2), 5f, StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.sunAt(cx: Float, cy: Float, r: Float, c: GraphiteColors, t: WeatherTimeline) {
    rays(cx, cy, r + 9, r + 19, 8, c, 360f * t.turn.value)
    val k = keyframes(t.pulse.value, 0f to 1f, .5f to 1.15f, 1f to 1f)
    drawCircle(c.secondary.copy(alpha = .35f), (r + 6) * k, Offset(cx, cy))
    drawCircle(c.secondary, r, Offset(cx, cy))
    drawCircle(c.text, r, Offset(cx, cy), style = Stroke(OUTLINE))
}

private fun DrawScope.badge(c: GraphiteColors, t: WeatherTimeline) {
    val dy = keyframes(t.hop.value, 0f to 0f, .4f to -8f, .6f to 0f, 1f to 0f)
    translate(0f, dy) {
        val tri = Path().apply { moveTo(166f, 10f); lineTo(194f, 58f); lineTo(138f, 58f); close() }
        drawPath(tri, c.errorFill)
        drawPath(tri, c.text, style = Stroke(OUTLINE, join = StrokeJoin.Round))
        drawRoundRect(c.onError, Offset(163.5f, 27f), androidx.compose.ui.geometry.Size(5f, 17f), androidx.compose.ui.geometry.CornerRadius(2f))
        drawCircle(c.onError, 3f, Offset(166f, 50f))
    }
}

/** CSS wind: dasharray "1 1" on pathLength 1; offset 0 → -1 (erase from the start) then 1 → 0 (draw in). */
private fun DrawScope.drawWindLine(path: Path, p: Float, c: GraphiteColors) {
    val measure = PathMeasure().apply { setPath(path, false) }
    val length = measure.length
    val (start, end) = if (p < .35f) (EASE.transform(p / .35f) to 1f) else (0f to EASE.transform((p - .35f) / .65f))
    if (end - start <= 0.001f) return
    val segment = Path()
    measure.getSegment(start * length, end * length, segment, true)
    drawPath(segment, c.text, style = Stroke(5f, cap = StrokeCap.Round))
}
