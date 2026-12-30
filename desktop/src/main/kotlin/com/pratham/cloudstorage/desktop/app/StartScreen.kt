package com.pratham.cloudstorage.desktop.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.DriveLamp
import com.pratham.cloudstorage.ui_v2.components.DriveOnGround
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.delay

internal enum class Sky { NIGHT, DAWN, DAY, STORM, FOG }

/** One sky, one sentence, one thing to do, and a quiet way past it. Nothing else is in the window until the cloud is on. */
internal class StageLook(val sky: Sky, val weather: WeatherState, val title: String, val line: String, val plugged: Boolean = true, val led: DriveLamp = DriveLamp.OFF,
                        val settings: Boolean = true, val act: @Composable (Acts) -> Unit = {})

/** These have a report of their own, which says what is wrong. */
internal val Stage.problem: AppProblem? get() = when (this) {
    Stage.DriveAway -> "The drive isn't found" to "START_DRIVE_AWAY"
    Stage.FolderGone -> "The folder isn't found" to "START_FOLDER_GONE"
    Stage.NotAllowed -> "The system doesn't allow the drive" to "START_NOT_ALLOWED"
    Stage.NoInternet -> "No internet" to "START_NO_INTERNET"
    is Stage.NeedsKey -> if (gone) "The key is gone" to "START_KEY_GONE" else "The key can't be read" to "START_KEY"
    Stage.DidNotWork -> "The cloud didn't turn on" to "START_FAILED"
    else -> null
}?.let { (title, code) -> AppProblem(title, code, screen = "start") }

@Composable
private fun Report(acts: Acts, stage: Stage) { stage.problem?.let { ReportLink(acts, it) } }

@Composable
private fun Two(content: @Composable () -> Unit) = Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { content() }

/** The app works without the cloud too: other devices, settings, people. Below what there is to do, and quieter. */
@Composable
private fun LookAround(stage: Stage, acts: Acts) =
    Btn(if (stage == Stage.Ready || stage == Stage.Resting) "Look around first" else "Open the app anyway", acts::lookAround, Modifier.padding(top = 6.dp), BtnKind.LINK, color = GraphiteTheme.colors.text)

private val WAKING = listOf("Opening your drive", "Connecting to the internet", "Getting your link")

internal fun lookOf(stage: Stage, view: View): StageLook {
    val name = view.drive.name.ifEmpty { "your drive" }
    val computer = if (view.mac) "Your Mac" else "Windows"
    return when (stage) {
        Stage.Ready -> StageLook(Sky.NIGHT, WeatherState.Off, "All set.", "Turn on your cloud to open $name from anywhere.", settings = false) { TurnOn(it) }
        Stage.Resting -> StageLook(Sky.NIGHT, WeatherState.Off, "Your cloud is resting", "Turn it on to open $name from anywhere.") { TurnOn(it) }
        Stage.DriveAway -> StageLook(Sky.NIGHT, WeatherState.Off, "Your drive isn’t plugged in", "Plug in $name to turn on your cloud.", plugged = false) { acts ->
            Two { Btn("Use another drive", { acts.ask(Ask.AnotherDrive) }); Report(acts, stage) } }
        Stage.DriveRemoved -> StageLook(Sky.NIGHT, WeatherState.Off, "You can unplug it now", "Plug it in again to turn on your cloud.", plugged = false) { acts -> Two { Btn("Use another drive", { acts.ask(Ask.AnotherDrive) }) } }
        Stage.AlmostRemoved -> StageLook(Sky.NIGHT, WeatherState.Off, "One more step", "Everything is saved. Click the USB icon next to the clock, choose $name, then unplug it.")
        Stage.FolderGone -> StageLook(Sky.STORM, WeatherState.NoFolder, "Can’t find your folder", "Put the folder $name back where it was, or choose another one.") { acts ->
            Two { Btn("Choose another", { acts.ask(Ask.AnotherDrive) }); Report(acts, stage) } }
        Stage.NotAllowed -> StageLook(Sky.STORM, WeatherState.Needs, "Needs your help", "$computer isn’t letting Enablit use the drive." + if (view.mac) " Allow “Removable Volumes”." else " Allow it in your settings.") { acts ->
            Two { Btn("Open settings", acts::allowInSystem, kind = BtnKind.PRIMARY, big = true); Report(acts, stage) } }
        Stage.NoInternet -> StageLook(Sky.FOG, WeatherState.Offline, "Waiting for a connection", "Your cloud turns on by itself once this computer is connected. Any Wi-Fi will do, even one without internet.") { acts ->
            Two { Btn("Stop waiting", { acts.turnOff() }); Report(acts, stage) } }
        is Stage.NeedsKey -> if (stage.gone) StageLook(Sky.STORM, WeatherState.Needs, "Enablit lost its key", "You need a new link to go on. The old one won’t work any more. Your files are fine.") { acts ->
            Two { Btn("Get a new link", { acts.ask(Ask.NewLink) }, kind = BtnKind.PRIMARY, big = true); Report(acts, stage) } }
            else StageLook(Sky.STORM, WeatherState.Needs, "Enablit needs its key", if (view.mac) "Your Mac is asking if Enablit may use it. Try again and choose Always Allow. Your files are fine."
                else "Windows couldn’t open it. Sign out of Windows and in again, then try once more. Your files are fine.") { acts ->
            Two { Btn("Try again", acts::turnOn, kind = BtnKind.PRIMARY, big = true); Report(acts, stage) } }
        Stage.DidNotWork -> StageLook(Sky.STORM, WeatherState.Needs, "That didn’t work", "Your cloud couldn’t turn on. Your files are fine.") { acts ->
            Two { Btn("Try again", acts::turnOn, kind = BtnKind.PRIMARY, big = true); Report(acts, stage) } }
        is Stage.Waking -> StageLook(Sky.DAWN, WeatherState.Starting, if (stage.slow) "Still waking up…" else "Waking up…", if (stage.slow) "This can take up to half a minute." else WAKING[stage.step],
            led = DriveLamp.WAITING, settings = false) { acts ->
            ThreeSteps(stage.step)
            if (stage.slow) Btn("Stop", { acts.turnOff() }, Modifier.padding(top = 16.dp))
        }
        Stage.Awake -> StageLook(Sky.DAY, WeatherState.On, "Your cloud is on!", "${name.replaceFirstChar { it.uppercase() }} is online.", led = DriveLamp.ON, settings = false)
    }
}

@Composable
private fun TurnOn(acts: Acts) {
    val c = GraphiteTheme.colors
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState(); val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(6.dp)
    Row(Modifier.padding(top = 12.dp).focusLine(source, 6.dp).lifted(5.dp, 6.dp, pressed).clip(shape).background(if (hover) c.primaryHover else c.primary).border(outlined(), shape)
        .press(source, onClick = acts::turnOn).padding(42.dp, 17.dp), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
        Ic(Lucide.Power, 22.dp, c.onPrimary); Head("Turn on my cloud", 22f, color = c.onPrimary, line = 1.45f)
    }
}

/** Three real steps: each fills when what it says is done, and the one going on only gets near its end. */
@Composable
private fun ThreeSteps(step: Int) {
    val c = GraphiteTheme.colors
    Row(Modifier.padding(top = 12.dp).width(330.dp).semantics { contentDescription = "Step ${step + 1} of 3" }, Arrangement.spacedBy(8.dp)) {
        repeat(3) { n ->
            var full by remember { mutableStateOf(0f) }
            LaunchedEffect(step) { full = if (n < step) 1f else if (n == step) .85f else 0f }
            val still = rememberReduceMotion()
            val part by androidx.compose.animation.core.animateFloatAsState(full, tween(if (still) 0 else if (n < step) 200 else 1_000, easing = SOFT), label = "step")
            val shape = RoundedCornerShape(7.dp)
            Box(Modifier.weight(1f).height(14.dp).clip(shape).background(c.surface)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(c.secondary))
                Box(Modifier.fillMaxSize().border(outlined(), shape))
            }
        }
    }
}

@Composable
fun StartScreen(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    val look = lookOf(view.stage, view)
    val journey = LocalJourney.current
    val still = rememberReduceMotion()
    val sky by animateColorAsState(when (look.sky) { Sky.NIGHT -> c.tintViolet; Sky.DAWN -> c.tintMustard; Sky.DAY -> c.tintBlue; Sky.STORM -> c.tintRed; Sky.FOG -> c.surface3 },
        tween(if (still) 0 else 900, easing = FastOutSlowInEasing), label = "sky")
    // The app is under it while one goes and the other comes: only the sky itself is see-through.
    val clear = when (journey.way) { Way.NONE -> 1f; Way.ARRIVING -> 1 - journey.piece(0, 700, FastOutSlowInEasing); Way.LEAVING -> journey.piece(120, 600, FastOutSlowInEasing) }
    Box(Modifier.fillMaxSize().background(sky.copy(alpha = clear)).then(if (journey.way == Way.ARRIVING) Modifier else Modifier.stopsClicks())) {
        DriveOnGround(look.plugged, look.led, Modifier.align(Alignment.BottomCenter).graphicsLayer {
            translationY = 140.dp.toPx() * when (journey.way) { Way.NONE -> 0f; Way.ARRIVING -> journey.piece(0, 560, DROP); Way.LEAVING -> 1 - journey.piece(260, 560, SOFT) }
        })
        Column(Modifier.fillMaxSize().padding(bottom = 112.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Box(Modifier.size(236.dp).onGloballyPositioned { if (journey.way == Way.NONE || journey.sky == null) journey.sky = it.boundsInRoot() }.graphicsLayer {
                val card = journey.card; val mine = journey.sky
                val p = when (journey.way) { Way.NONE -> 0f; Way.ARRIVING -> journey.piece(0, Journey.FLIES_MS, FLIGHT); Way.LEAVING -> 1 - journey.piece(80, 760, SOFT) }
                if (journey.way == Way.ARRIVING && journey.ms >= Journey.FLIES_MS) alpha = 0f
                if (p > 0f && card != null && mine != null && mine.width > 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    val s = 1 + (card.width / mine.width - 1) * p
                    translationX = (card.left - mine.left) * p; translationY = (card.top - mine.top) * p; scaleX = s; scaleY = s
                } else if (p > 0f) alpha = 1 - p // Left from another page than Home: there is nowhere to fly from.
            }) {
                val source = remember { MutableInteractionSource() }
                val tap = view.stage == Stage.Ready || view.stage == Stage.Resting
                Box((if (tap) Modifier.focusLine(source, 118.dp).press(source, onClick = acts::turnOn).semantics { contentDescription = "Turn on my cloud" } else Modifier).rises(look.weather, 22f, 700)) { Weather(look.weather, 236.dp) }
            }
            Column(Modifier.widthIn(max = 680.dp).heightIn(min = 178.dp).graphicsLayer {
                when (journey.way) {
                    Way.NONE -> Unit
                    Way.ARRIVING -> journey.piece(0, 260, FastOutSlowInEasing).let { alpha = 1 - it; translationY = -14.dp.toPx() * it }
                    Way.LEAVING -> journey.piece(480, 420, SOFT).let { alpha = it; translationY = 14.dp.toPx() * (1 - it) }
                }
            }.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Head(look.title, 46f, Modifier.rises(look.title), FontWeight.Bold, line = 1.12f, align = TextAlign.Center, tracking = -.46f)
                Say(look.line, 19f, Modifier.rises(look.line).widthIn(max = 590.dp), align = TextAlign.Center)
                Column(Modifier.rises(look.title), horizontalAlignment = Alignment.CenterHorizontally) { look.act(acts); if (view.stage !is Stage.Waking && view.stage != Stage.Awake) LookAround(view.stage, acts) }
            }
        }
        if (look.settings && view.update != null) Btn("A new version is ready", acts::getUpdate, Modifier.align(Alignment.TopStart).padding(top = 16.dp, start = 20.dp).graphicsLayer {
            if (journey.way == Way.LEAVING) alpha = journey.piece(760, 400, FastOutSlowInEasing)
        }, BtnKind.LINK, size = 15f)
        Row(Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 20.dp).graphicsLayer { if (journey.way == Way.LEAVING) alpha = journey.piece(760, 400, FastOutSlowInEasing) }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (view.stage.problem == null && view.stage != Stage.Awake) Btn("Report a problem", acts::reportByHand, kind = BtnKind.LINK, size = 15f)
            if (look.settings) IconBtn(Lucide.Settings, "Settings", { acts.openSettings(true) })
        }
    }
}
