package com.pratham.cloudstorage.ui_v2.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** The light on the drive: dark, blinking while the cloud wakes up, or green. */
enum class DriveLamp { OFF, WAITING, ON }

private val GLIDE = CubicBezierEasing(.22f, 1f, .36f, 1f)

/** The person's drive lies on the ground, on its cable or not. Under the sky of the start screen, on the phone and on the computer. */
@Composable
fun DriveOnGround(plugged: Boolean, lamp: DriveLamp, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val still = rememberReduceMotion()
    val blink = if (lamp == DriveLamp.WAITING && !still) rememberInfiniteTransition(label = "lamp").animateFloat(1f, .25f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "lamp").value else 1f
    val fade by animateFloatAsState(if (plugged) 1f else 0f, tween(if (still) 0 else 420, easing = GLIDE), label = "plug")
    Canvas(modifier.fillMaxWidth().height(130.dp)) {
        val u = 1.dp.toPx(); val mid = size.width / 2
        fun x(v: Float) = mid + (v - 540f) * u
        drawRect(c.surface, Offset(0f, 88 * u), Size(size.width, 60 * u))
        drawLine(c.outline, Offset(0f, 88 * u), Offset(size.width, 88 * u), 2 * u)
        val pull = 120f * (1 - fade)
        drawLine(c.outline, Offset(0f, 74 * u), Offset(x(442f - pull), 74 * u), 6 * u)
        val plug = Offset(x(438f - pull), 61 * u)
        drawRoundRect(c.secondary, plug, Size(26 * u, 26 * u), CornerRadius(4 * u)); drawRoundRect(c.outline, plug, Size(26 * u, 26 * u), CornerRadius(4 * u), Stroke(2.5f * u))
        val box = Offset(x(464f), 30 * u); val around = Size(152 * u, 57 * u); val round = CornerRadius(9 * u)
        if (plugged) {
            drawRoundRect(c.surfaceRaised, box, around, round); drawRoundRect(c.outline, box, around, round, Stroke(2.5f * u))
            drawLine(c.outline.copy(alpha = .5f), Offset(x(480f), 46 * u), Offset(x(534f), 46 * u), 2.5f * u, StrokeCap.Round)
            val light = Offset(x(596f), 70 * u)
            drawCircle(when (lamp) { DriveLamp.OFF -> c.surface3; DriveLamp.WAITING -> c.secondary.copy(alpha = blink); DriveLamp.ON -> c.success }, 6 * u, light); drawCircle(c.outline, 6 * u, light, style = Stroke(2 * u))
        } else drawRoundRect(c.outline.copy(alpha = .6f), box, around, round, Stroke(2.5f * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * u, 7 * u))))
    }
}
