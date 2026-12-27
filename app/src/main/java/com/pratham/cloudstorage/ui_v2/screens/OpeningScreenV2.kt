package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DriveInfo
import com.pratham.cloudstorage.ui_v2.components.DriveLamp
import com.pratham.cloudstorage.ui_v2.components.DriveOnGround
import com.pratham.cloudstorage.ui_v2.components.Boot
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.StatusBarGround
import kotlinx.coroutines.delay

/*
 * While the cloud is off, the app opens with one sky, one sentence and one thing to do; the tabs and everything else
 * come into the picture when the cloud is on. The same as on the computer (desktop/.../StartScreen.kt, Journey.kt).
 * "Look around first" leads past it, for whoever only wants to see the app or to open another device.
 */

private val SOFT: Easing = CubicBezierEasing(.22f, 1f, .36f, 1f)
private val POP: Easing = CubicBezierEasing(.3f, 1.35f, .5f, 1f)
private val FLIGHT: Easing = CubicBezierEasing(.5f, 0f, .15f, 1f)
private val DROP: Easing = CubicBezierEasing(.5f, 0f, .8f, .4f)

/** Whether the opening screen is up, and how far the app is on its way in or out. */
class Opening(up: Boolean) {
    enum class Way { NONE, ARRIVING, LEAVING }
    /** The opening screen is what the person sees. False as soon as the app begins to arrive. */
    var up by mutableStateOf(up); internal set
    /** "Your cloud is on!", for a moment before the app arrives. */
    var awake by mutableStateOf(false); internal set
    var way by mutableStateOf(Way.NONE); internal set
    var ms by mutableFloatStateOf(0f); internal set
    internal var card by mutableStateOf<Rect?>(null)
    internal var sky by mutableStateOf<Rect?>(null)

    /** 0 to 1 of a piece of the way, past its own easing. */
    internal fun piece(from: Int, lasts: Int, easing: Easing): Float =
        ((ms - from) / lasts).coerceIn(0f, 1f).let { if (it <= 0f) 0f else if (it >= 1f) 1f else easing.transform(it) }

    companion object { const val AWAKE_MS = 900L; const val ARRIVES_MS = 1_500; const val LEAVES_MS = 900; const val FLIES_MS = 800; const val SEEN_MS = 1_000 }
}

val LocalOpening = staticCompositionLocalOf { Opening(false) }

/**
 * Follows the cloud. [off]: it is off, or going off. [aside]: something else is open or asked for, such as another
 * device or a scanned code, and the opening screen would only be in the way. [setup] lies over all of it.
 * [covered]: the start-up screen is still up, and the way in waits for it.
 */
@Composable
fun rememberOpening(running: Boolean, off: Boolean, aside: Boolean, setup: Boolean, covered: Boolean = false): Pair<Opening, () -> Unit> {
    var past by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(!running) }
    val opening = remember { Opening(saved && !aside && !running) }
    val still = rememberReduceMotion()
    // Past it until the cloud was on again; then turning it off brings the opening screen back.
    LaunchedEffect(running, aside) { if (running) past = false else if (aside) past = true }
    val inside = running || past || aside
    LaunchedEffect(inside, off, setup, covered) {
        suspend fun go(way: Opening.Way, lasts: Int) {
            if (still) return
            opening.ms = 0f; opening.way = way
            try { animate(0f, lasts.toFloat(), animationSpec = tween(lasts, easing = LinearEasing)) { ms, _ -> opening.ms = ms } } finally { opening.way = Opening.Way.NONE }
        }
        when {
            setup -> { opening.up = !running; saved = opening.up }
            inside && opening.up -> if (!covered) {
                saved = false
                if (running && !past && !aside) try { opening.awake = true; delay(Opening.AWAKE_MS) } finally { opening.awake = false }
                opening.way = if (still || aside) Opening.Way.NONE else Opening.Way.ARRIVING; opening.up = false
                if (!aside) go(Opening.Way.ARRIVING, Opening.ARRIVES_MS)
            }
            inside -> saved = false
            !inside && off && !opening.up -> { saved = true; if (!still) { opening.ms = 0f; opening.way = Opening.Way.LEAVING }; opening.up = true; go(Opening.Way.LEAVING, Opening.LEAVES_MS) }
        }
    }
    return opening to { past = true }
}

/** The page under the opening screen: it comes into the picture from the top down. */
fun Modifier.arrives(opening: Opening, ground: Color): Modifier = if (opening.way != Opening.Way.ARRIVING) this else drawWithContent {
    drawContent()
    val soft = size.height * .35f; val edge = (size.height + soft) * opening.piece(380, 1_000, FastOutSlowInEasing)
    drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), edge - soft, edge))
}

/** The bar with the tabs, from below. */
fun Modifier.barArrives(opening: Opening): Modifier = if (opening.way == Opening.Way.NONE) this else graphicsLayer {
    val p = if (opening.way == Opening.Way.ARRIVING) opening.piece(480, 460, SOFT) else 1 - opening.piece(0, 260, FastOutSlowInEasing)
    translationY = size.height * (1 - p); alpha = if (p <= 0f) 0f else 1f
}

/** One tab after the other. */
fun Modifier.tabArrives(opening: Opening, n: Int): Modifier = if (opening.way != Opening.Way.ARRIVING) this else graphicsLayer {
    val p = opening.piece(620 + n * 70, 460, POP)
    alpha = p.coerceIn(0f, 1f); translationY = 16.dp.toPx() * (1 - p); scaleX = .9f + .1f * p; scaleY = scaleX
}

/** The weather's place on Home. While it is on its way, the one that flies is drawn instead. */
@Composable
fun Modifier.weatherPlace(): Modifier {
    val opening = LocalOpening.current
    return onGloballyPositioned { opening.card = it.boundsInRoot() }.graphicsLayer {
        alpha = if (opening.way == Opening.Way.ARRIVING && opening.ms < Opening.FLIES_MS || opening.way == Opening.Way.LEAVING) 0f else 1f
    }
}

@Composable
fun OpeningScreenV2(
    opening: Opening,
    /** The start-up screen still lies over it. */
    covered: Boolean,
    weather: WeatherState,
    drive: DriveInfo?,
    /** The tap was heard and the cloud is still on its way off or on. */
    busy: Boolean,
    /** A failed start is said on a card over this screen, with a way to try again and to report it. */
    said: Boolean,
    onTurnOn: () -> Unit,
    onLookAround: () -> Unit,
    onLookAgain: () -> Unit,
    onSelectFolder: () -> Unit,
    /** What needs the person most, the same as on Home. */
    notice: @Composable () -> Unit,
) {
    val c = GraphiteTheme.colors
    val still = rememberReduceMotion()
    val gone = weather == WeatherState.NoFolder
    // Anything a running cloud can be is "on" here: the app arrives and Home says the rest.
    // Tapped while the cloud is still on its way off: it turns on as soon as it can, and the screen says so at once.
    // A second tap while it is on its way on is nothing: it would turn the cloud off again.
    var wanted by remember { mutableStateOf(false) }
    LaunchedEffect(wanted, busy) { if (wanted && !busy) { wanted = false; if (weather in RESTS) onTurnOn() } }
    val shown = when { wanted && weather == WeatherState.Off -> WeatherState.Starting; opening.awake || opening.way == Opening.Way.ARRIVING && weather !in RESTS -> WeatherState.On; weather in RESTS || weather == WeatherState.Starting -> weather; else -> WeatherState.Starting }
    val sky by animateColorAsState(when (shown) { WeatherState.On -> c.tintBlue; WeatherState.Starting -> c.tintMustard; WeatherState.Needs, WeatherState.NoFolder -> c.tintRed; else -> c.tintViolet },
        tween(if (still) 0 else 700, easing = FastOutSlowInEasing), label = "sky")
    val name = drive?.name ?: "your drive"
    val (title, line) = when (shown) {
        WeatherState.On -> "Your cloud is on!" to if (weather == WeatherState.On || weather == WeatherState.Busy) "${drive?.name ?: "Your drive"} is online." else "Getting $name online…"
        WeatherState.Starting -> shown.line to shown.hint
        WeatherState.NoFolder -> shown.line to if (drive?.external == true) "Plug $name back in to turn on your cloud." else "Choose the folder again to turn on your cloud."
        WeatherState.Needs -> shown.line to "Your cloud didn't turn on. Your files are fine."
        else -> shown.line to "Turn it on to open $name from anywhere."
    }
    val clear = when (opening.way) { Opening.Way.NONE -> 1f; Opening.Way.ARRIVING -> 1 - opening.piece(0, 600, FastOutSlowInEasing); Opening.Way.LEAVING -> opening.piece(80, 460, FastOutSlowInEasing) }
    // The strip behind the clock comes with the page, as the start-up screen fades.
    val bared by animateFloatAsState(if (covered) 0f else 1f, if (still) snap() else tween(Boot.FADES_MS, delayMillis = Boot.WORD_GOES_MS - 50), label = "bared")
    StatusBarGround(sky.copy(alpha = clear * bared).compositeOver(c.bg))
    // On its way out it is only a picture. The app under it can be used as soon as it can be seen: a tap that was
    // meant for this screen must not open something there.
    val picture = opening.way == Opening.Way.ARRIVING
    val seen = picture && opening.ms >= Opening.SEEN_MS
    BoxWithConstraints(Modifier.fillMaxSize().background(sky.copy(alpha = clear)).then(if (picture) Modifier.clearAndSetSemantics { } else Modifier).then(if (seen) Modifier else Modifier.pointerInput(Unit) { })) {
        val high = maxHeight
        // On its side there is only room for the words.
        val flat = high < 480.dp
        // Where the words need the whole height and more, the drive would lie behind them.
        val scroll = rememberScrollState()
        if (!flat) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer {
            alpha = if (scroll.maxValue in 1 until Int.MAX_VALUE) 0f else 1f
            translationY = size.height * when (opening.way) { Opening.Way.NONE -> 0f; Opening.Way.ARRIVING -> opening.piece(0, 500, DROP); Opening.Way.LEAVING -> 1 - opening.piece(200, 500, SOFT) }
        }) {
            DriveOnGround(!gone, when (shown) { WeatherState.On -> DriveLamp.ON; WeatherState.Starting -> DriveLamp.WAITING; else -> DriveLamp.OFF })
            Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(c.surface))
        }
        val words = Modifier.graphicsLayer {
            when (opening.way) {
                Opening.Way.NONE -> Unit
                Opening.Way.ARRIVING -> opening.piece(0, 240, FastOutSlowInEasing).let { alpha = 1 - it; translationY = -14.dp.toPx() * it }
                Opening.Way.LEAVING -> opening.piece(400, 380, SOFT).let { alpha = it; translationY = 14.dp.toPx() * (1 - it) }
            }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().then(if (picture) Modifier else Modifier.verticalScroll(scroll)).heightIn(min = high).padding(horizontal = 24.dp).padding(top = 12.dp, bottom = if (flat) 24.dp else 150.dp),
            Arrangement.spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Box(words.fillMaxWidth()) { if (!picture && !opening.awake) notice() }
            Box(Modifier.size((high * if (gone) .2f else .3f).coerceIn(96.dp, 220.dp)).onGloballyPositioned { if (opening.way == Opening.Way.NONE || opening.sky == null) opening.sky = it.boundsInRoot() }.graphicsLayer {
                val card = opening.card; val mine = opening.sky
                val p = when (opening.way) { Opening.Way.NONE -> 0f; Opening.Way.ARRIVING -> opening.piece(0, Opening.FLIES_MS, FLIGHT); Opening.Way.LEAVING -> 1 - opening.piece(60, 640, SOFT) }
                if (picture && opening.ms >= Opening.FLIES_MS) alpha = 0f
                if (p > 0f && card != null && mine != null && mine.width > 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    val s = 1 + (card.width / mine.width - 1) * p
                    translationX = (card.left - mine.left) * p; translationY = (card.top - mine.top) * p; scaleX = s; scaleY = s
                } else if (p > 0f) alpha = 1 - p
            }) { BoxWithConstraints { WeatherElement(shown, size = maxWidth, contentDescription = null) } }
            Column(words.widthIn(max = 480.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                Text(title, style = EnablitTypographyV2.headlineLarge, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Text(line, style = EnablitTypographyV2.bodyLarge, color = c.text, textAlign = TextAlign.Center)
            }
            Column(words.widthIn(max = 420.dp).padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                when (shown) {
                    WeatherState.On, WeatherState.Starting -> Unit
                    WeatherState.NoFolder -> {
                        GButton("Look again", onLookAgain, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.RefreshCw, fullWidth = true)
                        GButton("Choose another drive or folder", onSelectFolder, icon = Lucide.FolderOpen, fullWidth = true)
                        ReportProblemLink(AppProblem(WeatherState.NoFolder.line, "STORAGE_GONE"))
                    }
                    else -> if (!said || shown != WeatherState.Needs) {
                        GButton(if (shown == WeatherState.Needs) "Try again" else "Turn on my cloud", { if (!busy) onTurnOn() else if (weather == WeatherState.Off) wanted = true }, Modifier.padding(end = 3.dp, bottom = 3.dp), style = GButtonStyle.Primary, icon = Lucide.Power, fullWidth = true)
                        if (shown == WeatherState.Needs) ReportProblemLink(AppProblem(WeatherState.Needs.line, "CLOUD_NOT_RUNNING"))
                    }
                }
                if (!opening.awake && !picture) GTextLink(if (shown == WeatherState.Off) "Look around first" else "Open the app anyway", onLookAround)
            }
        }
    }
}

private val RESTS = setOf(WeatherState.Off, WeatherState.NoFolder, WeatherState.Needs)
