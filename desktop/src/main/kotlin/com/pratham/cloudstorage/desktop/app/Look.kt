package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteDarkColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteLightColors
import com.pratham.cloudstorage.ui_v2.theme.GraphiteShapes
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.InterV2
import com.pratham.cloudstorage.ui_v2.theme.LocalGraphiteColors
import com.pratham.cloudstorage.ui_v2.theme.SpaceGroteskV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import com.pratham.cloudstorage.ui_v2.theme.graphiteColorScheme

@Composable
fun isDark(mode: ThemeMode) = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }

@Composable
fun EnablitDesktopTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = isDark(mode)
    val colors = if (dark) GraphiteDarkColors else GraphiteLightColors
    CompositionLocalProvider(LocalGraphiteColors provides colors) {
        MaterialTheme(graphiteColorScheme(colors), GraphiteShapes, EnablitTypographyV2) {
            CompositionLocalProvider(LocalContentColor provides colors.text, content = content)
        }
    }
}

val ink: Color @Composable get() = GraphiteTheme.colors.text
val quiet: Color @Composable get() = GraphiteTheme.colors.text2

/** Space Grotesk: headings, buttons, names of things. Sizes are the mock-up's pixels. */
@Composable
fun Head(text: String, size: Float, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.SemiBold, color: Color = LocalContentColor.current,
         line: Float = 1.25f, align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, tracking: Float = 0f) =
    Text(text, modifier, color, style = TextStyle(fontFamily = SpaceGroteskV2, fontWeight = weight, fontSize = size.sp, lineHeight = (size * line).sp, letterSpacing = tracking.sp),
        textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** Inter: everything that is read. */
@Composable
fun Say(text: String, size: Float = 16f, modifier: Modifier = Modifier, color: Color = quiet, weight: FontWeight = FontWeight.Normal,
        align: TextAlign? = null, maxLines: Int = Int.MAX_VALUE, underline: Boolean = false) =
    Text(text, modifier, color, style = TextStyle(fontFamily = InterV2, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.45f).sp, fontFeatureSettings = "tnum",
        textDecoration = if (underline) TextDecoration.Underline else null), textAlign = align, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

@Composable
fun Ic(icon: ImageVector, size: Dp = 20.dp, tint: Color = LocalContentColor.current, modifier: Modifier = Modifier) =
    Icon(icon, contentDescription = null, modifier.size(size), tint)

/** The weather in the window's own colours: in the dark, clouds are light and lines are softer, as in the approved design. */
@Composable
fun Weather(state: WeatherState, size: Dp, modifier: Modifier = Modifier, still: Boolean = rememberReduceMotion()) {
    val c = GraphiteTheme.colors
    val sky = remember(c) { if (c.isDark) c.copy(text = c.outline, surface = c.text2, infoBg = c.tintBlue) else c }
    CompositionLocalProvider(LocalGraphiteColors provides sky) {
        // The words next to it say what it means, so a screen reader doesn't need the picture.
        Box(modifier) { WeatherElement(state, size = size, still = still, contentDescription = null) }
    }
}

fun GraphiteColors.tint(index: Int): Color = when (index.mod(5)) { 0 -> tintMustard; 1 -> tintBlue; 2 -> tintRed; 3 -> tintGreen; else -> tintViolet }

/** Drawn like the shared icons; the phone has no need for these. */
object ComputerIcons {
    val Eject by lazy { line("eject", "M12 4 3 15h18z", "M3 20h18") }
    val Usb by lazy { line("usb", "M8 2h8v6H8z", "M6 8h12v12a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2z") }

    private fun line(name: String, vararg paths: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) }
    }.build()
}
