/*
 * From Uiverse.io by SelfMadeSystem - https://uiverse.io/SelfMadeSystem/pretty-treefrog-77
 * MIT License, Copyright (c) SelfMadeSystem (SelfMadeSystem)
 *
 * Adapted for Compose. The original draws "you": two letters whose stroke is drawn, erased and redrawn
 * (dashArray + dashOffset, 2 s) and an "o" ring that spins in 270° steps (8 s) while its gradient stays
 * still. Here the same motion draws "enablit" in geometric Bauhaus lowercase, and the spinning ring is the
 * bowl of the "a". Colours come from the Graphite tokens (signal red, yellow, info blue) instead of the
 * original purple, cyan and magenta.
 */
package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.delay

/** The loader's timing, as pure functions of the clock so it can be unit-tested. Units follow the SVG's pathLength 360. */
internal object EnablitLoaderMotion {
    const val DASH_MS = 2_000
    const val SPIN_MS = 8_000
    const val PATTERN = 360f

    /** CSS `ease-in-out`. */
    private val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    private val letterFrames = arrayOf(
        floatArrayOf(0f, 1f, 359f, 0f),
        floatArrayOf(0f, 359f, 1f, 0f),
        floatArrayOf(359f, 1f, 0f, 0f),
    )
    private val ringFrames = arrayOf(floatArrayOf(270f, 90f), floatArrayOf(0f, 360f), floatArrayOf(270f, 90f))

    private fun lerpF(a: Float, b: Float, t: Float) = a + (b - a) * t

    private fun keyframes(frames: Array<FloatArray>, f: Float): FloatArray {
        val half = if (f < 0.5f) 0 else 1
        val t = easeInOut.transform(((f - half * 0.5f) / 0.5f).coerceIn(0f, 1f))
        return FloatArray(frames[0].size) { lerpF(frames[half][it], frames[half + 1][it], t) }
    }

    /** `dashArray` keyframes at fraction [f] of the 2 s cycle: [dash, gap, dash, gap]. */
    fun letterDash(f: Float): FloatArray = keyframes(letterFrames, f)

    /** `spinDashArray` keyframes at fraction [f] of the 2 s cycle: [dash, gap]. */
    fun ringDash(f: Float): FloatArray = keyframes(ringFrames, f)

    /** `dashOffset`: 365 → 5, linear. */
    fun dashOffset(f: Float): Float = 365f - 360f * f

    /** The ring while the word draws itself in once: it closes as it turns, and is whole at the end. */
    fun ringDrawnIn(p: Float): FloatArray = floatArrayOf(PATTERN * p, PATTERN * (1 - p))

    /** `spin`: 270° turns, each eased over 1 s and then held for 1 s, across the 8 s cycle. */
    fun spinDegrees(s: Float): Float {
        val scaled = s.coerceIn(0f, 1f) * 8f
        val seg = scaled.toInt().coerceAtMost(7)
        val base = 270f * ((seg + 1) / 2)
        return if (seg % 2 == 0) base + 270f * easeInOut.transform(scaled - seg) else base
    }

    /**
     * The drawn stretches of a path, in 0..360 path units, for a dash [pattern] that sums to 360 and is shifted by
     * [shift] (the dash offset, less any rotation). Zero-length dashes come back as empty ranges: with round caps
     * they draw a dot, as they do in the browser.
     */
    fun visibleRanges(pattern: FloatArray, shift: Float): List<ClosedFloatingPointRange<Float>> {
        val out = ArrayList<ClosedFloatingPointRange<Float>>(4)
        var pos = 0f
        pattern.forEachIndexed { i, len ->
            if (i % 2 == 0) {
                val start = ((pos - shift) % PATTERN + PATTERN) % PATTERN
                val end = start + len
                if (end <= PATTERN) out += start..end else {
                    out += start..PATTERN
                    out += 0f..(end - PATTERN)
                }
            }
            pos += len
        }
        return out
    }
}

private enum class Tone { RED, BLUE, YELLOW, RING }

/** One stroke group of a letter: its sub-paths share one 360-unit dash pattern, like a single SVG path. */
private class Piece(val contours: List<Path>, val tone: Tone, val spin: Boolean, val width: Float) {
    private val measures = contours.map { PathMeasure().apply { setPath(it, false) } }
    private val lengths = measures.map { it.length }
    private val total = lengths.sum()

    /** Adds the part between [u0] and [u1] (path units) to [dst], across sub-paths. */
    fun segment(u0: Float, u1: Float, dst: Path) {
        val d0 = u0 / EnablitLoaderMotion.PATTERN * total
        val d1 = u1 / EnablitLoaderMotion.PATTERN * total
        var base = 0f
        measures.forEachIndexed { i, m ->
            val a = (d0 - base).coerceIn(0f, lengths[i])
            val b = (d1 - base).coerceIn(0f, lengths[i])
            if (b > a) m.getSegment(a, b, dst, true)
            base += lengths[i]
        }
    }

    /** Where [u] (path units) falls, for a zero-length dash. */
    fun position(u: Float): Offset {
        var d = u / EnablitLoaderMotion.PATTERN * total
        measures.forEachIndexed { i, m ->
            if (d <= lengths[i]) return m.getPosition(d)
            d -= lengths[i]
        }
        return measures.last().getPosition(lengths.last())
    }
}

/** Word geometry, in 64-unit-high glyph space: x-height 26, baseline 58, ascender 6, stroke 8. */
private const val WORD_WIDTH = 262f
private const val WORD_HEIGHT = 64f
private val I_DOT = Offset(214f, 8f) to Size(8f, 8f)

private fun contours(dx: Float, vararg d: String): List<Path> =
    d.map { PathParser().parsePathString(it).toPath().apply { translate(Offset(dx, 0f)) } }

private fun buildWord(): List<Piece> = listOf(
    // e: bar, then the bowl counter-clockwise to an opening at the lower right
    Piece(contours(0f, "M4 42 H36 A16 16 0 1 0 31.31 53.31"), Tone.RED, spin = false, width = 8f),
    // n: stem and arch
    Piece(contours(50f, "M4 26 V58", "M4 42 A14 14 0 0 1 32 42 V58"), Tone.BLUE, spin = false, width = 8f),
    // a: the spinning ring (the original's "o") and a stem
    Piece(contours(96f, "M20 26 A16 16 0 1 1 20 58 A16 16 0 1 1 20 26"), Tone.RING, spin = true, width = 9f),
    Piece(contours(96f, "M36 26 V58"), Tone.YELLOW, spin = false, width = 8f),
    // b: ascender and bowl
    Piece(contours(146f, "M4 6 V58", "M4 42 A16 16 0 1 1 36 42 A16 16 0 1 1 4 42"), Tone.RED, spin = false, width = 8f),
    // l
    Piece(contours(196f, "M4 6 V58"), Tone.BLUE, spin = false, width = 8f),
    // i (its dot is a still red square, drawn separately)
    Piece(contours(214f, "M4 26 V58"), Tone.YELLOW, spin = false, width = 8f),
    // t: stem with a foot, and the cross bar
    Piece(contours(232f, "M12 10 V50 A8 8 0 0 0 20 58 H26", "M4 26 H24"), Tone.RED, spin = false, width = 8f),
)

/**
 * "enablit" drawn with the Uiverse loader's motion. [startMs] picks where in the cycle it starts: 1 000 ms is the
 * moment the letters are gone, so the word draws itself in. With [still] (or the system's remove-animations
 * setting) the whole word is drawn without motion.
 */
@Composable
fun EnablitLoader(
    modifier: Modifier = Modifier,
    still: Boolean = rememberReduceMotion(),
    startMs: Int = 1_000,
    /** 0 to 1: the word draws itself in once and then stays whole, instead of the endless loop. */
    drawnIn: (() -> Float)? = null,
) {
    val colors = GraphiteTheme.colors
    val word = remember { buildWord() }
    val brushes = remember(colors) {
        fun vertical(bottom: Color, top: Color) = Brush.linearGradient(listOf(bottom, top), start = Offset(0f, 62f), end = Offset(0f, 2f))
        mapOf(
            Tone.RED to vertical(colors.primary, colors.primaryHover),
            Tone.BLUE to vertical(colors.info, lerp(colors.info, colors.text, 0.3f)),
            Tone.YELLOW to vertical(colors.secondary, colors.secondaryHover),
            // The original's yellow-to-magenta ring: here yellow to signal red. It stays still while the ring turns.
            Tone.RING to vertical(colors.secondary, colors.primary),
        )
    }
    val dotColor = colors.primary
    val clock = if (still || drawnIn != null) null else {
        val t by rememberInfiniteTransition(label = "enablit-loader").animateFloat(
            initialValue = 0f,
            targetValue = EnablitLoaderMotion.SPIN_MS.toFloat(),
            animationSpec = infiniteRepeatable(tween(EnablitLoaderMotion.SPIN_MS, easing = LinearEasing), RepeatMode.Restart),
            label = "clock",
        )
        t
    }

    Canvas(
        modifier
            // The limit goes first, or the width above it would win: 80 % of the screen, and 340 dp at most.
            .widthIn(max = 425.dp)
            .fillMaxWidth(0.8f)
            .aspectRatio(WORD_WIDTH / WORD_HEIGHT)
    ) {
        val k = size.width / WORD_WIDTH
        withTransform({ scale(k, k, pivot = Offset.Zero) }) {
            val ms = clock?.let { (it + startMs) % EnablitLoaderMotion.SPIN_MS }
            val p = if (still) null else drawnIn?.invoke()?.takeIf { it < 1f }
            word.forEach { piece -> if (p != null) drawPieceIn(piece, brushes.getValue(piece.tone), p) else drawPiece(piece, brushes.getValue(piece.tone), ms) }
            drawRect(dotColor, topLeft = I_DOT.first, size = I_DOT.second)
        }
    }
}

private fun DrawScope.drawPiece(piece: Piece, brush: Brush, ms: Float?) {
    val stroke = Stroke(width = piece.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (ms == null) {
        piece.contours.forEach { drawPath(it, brush, style = stroke) }
        return
    }
    val f = (ms % EnablitLoaderMotion.DASH_MS) / EnablitLoaderMotion.DASH_MS
    val shift = if (piece.spin) {
        // Turning a clockwise ring by θ° moves its dashes θ units along it (pathLength 360 = one turn).
        EnablitLoaderMotion.dashOffset(f) - EnablitLoaderMotion.spinDegrees(ms / EnablitLoaderMotion.SPIN_MS)
    } else EnablitLoaderMotion.dashOffset(f)
    drawDashes(piece, brush, stroke, if (piece.spin) EnablitLoaderMotion.ringDash(f) else EnablitLoaderMotion.letterDash(f), shift)
}

/** The second half of the letters' cycle, from nothing to the whole word. */
private fun DrawScope.drawPieceIn(piece: Piece, brush: Brush, p: Float) {
    val stroke = Stroke(width = piece.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (piece.spin) drawDashes(piece, brush, stroke, EnablitLoaderMotion.ringDrawnIn(p), -270f * p)
    else (0.5f + p / 2).let { drawDashes(piece, brush, stroke, EnablitLoaderMotion.letterDash(it), EnablitLoaderMotion.dashOffset(it)) }
}

private fun DrawScope.drawDashes(piece: Piece, brush: Brush, stroke: Stroke, pattern: FloatArray, shift: Float) {
    val path = Path()
    EnablitLoaderMotion.visibleRanges(pattern, shift).forEach { r ->
        if (r.endInclusive - r.start < 0.05f) {
            drawCircle(brush, radius = piece.width / 2f, center = piece.position(r.start))
        } else piece.segment(r.start, r.endInclusive, path)
    }
    drawPath(path, brush, style = stroke)
}

/** How long the start-up screen takes. The owner found 1.2 s and a quick fade too short to notice (2026-12-27). */
internal object Boot { const val DRAWS_MS = 1_500; const val HOLDS_MS = 700L; const val STILL_MS = 1_500L; const val WORD_GOES_MS = 300; const val FADES_MS = 600 }

/**
 * The start-up screen: the Enablit loader on the app background, over the first screen while it builds. It draws
 * the word in once and shows it whole for a moment. Then the word goes, and after it the page comes. A tap skips it.
 */
@Composable
fun BootScreenV2(visible: Boolean, onDone: () -> Unit) {
    val still = rememberReduceMotion()
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Counted in frames that were drawn, so a slow start of the app takes nothing away from it.
        if (still) delay(Boot.STILL_MS) else { drawn.animateTo(1f, tween(Boot.DRAWS_MS, easing = LinearEasing)); delay(Boot.HOLDS_MS) }
        onDone()
    }
    // Never two texts on top of each other.
    val word by animateFloatAsState(if (visible) 1f else 0f, tween(if (still) 0 else Boot.WORD_GOES_MS), label = "word")
    AnimatedVisibility(visible = visible, enter = EnterTransition.None, exit = fadeOut(tween(Boot.FADES_MS, delayMillis = Boot.WORD_GOES_MS - 50))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(GraphiteTheme.colors.bg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone)
                .semantics { contentDescription = "Enablit is starting" },
            contentAlignment = Alignment.Center,
        ) {
            EnablitLoader(Modifier.graphicsLayer { alpha = word }, still = still, drawnIn = { drawn.value })
        }
    }
}
