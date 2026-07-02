package com.pratham.cloudstorage.designsystem

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.neoBrutalistShadow(
    offsetX: Dp = (-4).dp,
    offsetY: Dp = 4.dp,
    color: Color = Color(0xFF383838)
): Modifier = this.then(
    drawBehind {
        translate(left = offsetX.toPx(), top = offsetY.toPx()) {
            drawRect(color = color, size = size)
        }
    }
)

/**
 * Easy Storage Cloud Design System Shadows / Elevation
 * Matches the values in /src/design-system/tokens.css
 */
object Shadows {
    /** Shadows */
    val XS = "0 1px 2px 0 rgb(0 0 0 / 0.05)"
    val SM = "0 1px 3px 0 rgb(0 0 0 / 0.1), 0 1px 2px -1px rgb(0 0 0 / 0.1)"
    val MD = "0 4px 6px -1px rgb(0 0 0 / 0.1), 0 2px 4px -2px rgb(0 0 0 / 0.1)"
    val LG = "0 10px 15px -3px rgb(0 0 0 / 0.1), 0 4px 6px -2px rgb(0 0 0 / 0.1)"
    val XL = "0 20px 25px -5px rgb(0 0 0 / 0.1), 0 8px 10px -6px rgb(0 0 0 / 0.1)"
    val XXL = "0 25px 50px -12px rgb(0 0 0 / 0.25)"
    val Inner = "inset 0 2px 4px 0 rgb(0 0 0 / 0.06)"
    val None = "0 0 #0000"

    // Convenience properties for common values
    val xs = XS
    val sm = SM
    val md = MD
    val lg = LG
    val xl = XL
    val xxl = XXL
}