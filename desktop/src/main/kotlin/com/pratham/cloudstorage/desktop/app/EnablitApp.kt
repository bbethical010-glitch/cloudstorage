package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.isSystemInDarkTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import androidx.compose.runtime.key
import androidx.compose.ui.window.Popup
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.BootScreenV2
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.rememberReduceMotion
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.delay

/** The whole window. [journey] is given only to draw a moment of it (see `ScreensTest`). */
@Composable
fun EnablitApp(view: View, acts: Acts, journey: Journey? = null) = EnablitDesktopTheme(view.look) {
    val c = GraphiteTheme.colors
    val way = journey ?: remember { Journey() }
    val still = rememberReduceMotion()
    var was by remember { mutableStateOf(view.inside) }
    // Set while composing, not after: one frame of the finished page before it arrives would be a flash.
    if (journey == null && was != view.inside) {
        was = view.inside; way.ms = 0f
        way.way = when { still -> Way.NONE; view.inside -> Way.ARRIVING; view.phase == Phase.OFF -> Way.LEAVING; else -> Way.NONE }
    }
    if (journey == null) LaunchedEffect(view.inside) {
        val lasts = when (way.way) { Way.NONE -> return@LaunchedEffect; Way.ARRIVING -> Journey.ARRIVES_MS; Way.LEAVING -> Journey.LEAVES_MS }
        animate(0f, lasts.toFloat(), animationSpec = tween(lasts, easing = LinearEasing)) { ms, _ -> way.ms = ms }
        way.way = Way.NONE
    }
    val dark = isDark(view.look); val system = isSystemInDarkTheme()
    // Back to what the computer itself shows is back to following it.
    CompositionLocalProvider(LocalJourney provides way, LocalLightDark provides { acts.chooseLook(if (!dark == system) ThemeMode.SYSTEM else if (dark) ThemeMode.LIGHT else ThemeMode.DARK) }) {
        Box(Modifier.fillMaxSize().background(c.bg)) {
            if (view.update?.needed == true && view.phase in setOf(Phase.SETUP, Phase.OFF, Phase.ON)) UpdateNeeded(view, acts)
            else if (view.askAge && (view.phase == Phase.OFF || view.phase == Phase.ON)) AgeScreen(view, acts)
            else when (view.phase) {
                Phase.OPENING -> Unit
                Phase.BROKEN -> Broken(view, acts)
                Phase.SETUP -> SetupScreen(view, acts)
                Phase.ON, Phase.OFF -> {
                    val page = view.inside || way.way == Way.LEAVING
                    if (page) Frame(view, acts) { Box(Modifier.fillMaxSize().then(if (view.page == Page.HOME) Modifier else Modifier.part(Part.PAGE))) { when (view.page) {
                        Page.HOME -> HomePage(view, acts); Page.FILES -> FilesPage(view, acts); Page.ACTIVITY -> ActivityPage(view, acts)
                        Page.SHARING -> SharingPage(view, acts); Page.MORE -> MorePage(view, acts); Page.BIN -> BinPage(view, acts)
                    } } }
                    if (!view.inside && view.restSettings) RestSettings(view, acts)
                    else if (!view.inside || way.way == Way.ARRIVING && way.ms < Journey.FLIES_MS) StartScreen(view, acts)
                }
            }
            // Below what is said, so that a problem while opening can be reported.
            BootScreenV2(visible = view.phase == Phase.OPENING || !view.welcomed, onDone = { view.welcomed = true })
            if (view.ask == null) Said(view, acts, Modifier.align(Alignment.BottomCenter))
        }
        Asked(view, acts)
        // Above an open question too: what went wrong must be possible to report there. A new question comes on top, so this one does again.
        if (view.ask != null && view.toast != null) key(view.ask) { Popup(Alignment.BottomCenter) { EnablitDesktopTheme(view.look) { Said(view, acts) } } }
    }
}

@Composable
private fun Said(view: View, acts: Acts, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val toast = view.toast ?: return
    LaunchedEffect(toast) { delay(when { toast.problem != null -> 15_000L; toast.act != null -> 6_000L; else -> 2_400L }); if (view.toast === toast) view.toast = null }
    Row(modifier.padding(24.dp, 22.dp).rises(toast, 14f, 260).clip(RoundedCornerShape(6.dp)).background(c.text).padding(20.dp, 11.dp).semantics { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Say(toast.text, 16f, Modifier.widthIn(max = 560.dp), c.bg, FontWeight.Medium)
        toast.act?.let { (what, go) -> Say(what, 15.5f, Modifier.clickable(role = Role.Button) { view.toast = null; go() }, c.bg, FontWeight.Medium, underline = true) }
        toast.problem?.let { problem ->
            Say("Report this problem", 15.5f, Modifier.clickable(role = Role.Button) { view.toast = null; acts.problem(problem) }, c.bg, FontWeight.Medium, underline = true)
            androidx.compose.material3.Icon(Lucide.X, "Close", Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { view.toast = null; acts.dismissed(problem) }, c.bg)
        }
    }
}

/** This version may not be used any more. The cloud stays as it is meanwhile, so what is on can still be turned off, and the drive taken out. */
@Composable
private fun UpdateNeeded(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    val on = view.phase == Phase.ON
    Column(Modifier.fillMaxSize().background(c.tintMustard).padding(40.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Weather(WeatherState.Starting, 200.dp)
        Head("Time for a new Enablit", 38f, weight = FontWeight.Bold, line = 1.12f, align = TextAlign.Center)
        Say("This version can’t be used any more. Get the new one to go on. " + if (on) "Your cloud stays on until then, and your files are fine." else "Your files are fine.", 18f, Modifier.widthIn(max = 560.dp), align = TextAlign.Center)
        Btn("Get the new version", acts::getUpdate, Modifier.padding(top = 10.dp), BtnKind.PRIMARY, Lucide.Download, big = true)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (on) Btn("Turn off", { acts.turnOff() })
            if (view.phase != Phase.SETUP && view.drive.canRemove && view.driveHere) Btn(if (view.ejecting) "Just a moment…" else "Safely remove", acts::removeDrive, enabled = !view.ejecting)
            Btn("Quit", { acts.quit() }); ReportLink(acts, AppProblem("Enablit asks for an update", "UPDATE_NEEDED", screen = "update"))
        }
    }
}

/** Enablit's own data can't be used, so there is no app to show yet. */
@Composable
private fun Broken(view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    Column(Modifier.fillMaxSize().background(c.tintRed).padding(40.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Weather(WeatherState.Needs, 200.dp)
        Head(view.brokenText.first, 38f, weight = FontWeight.Bold, line = 1.12f, align = TextAlign.Center); Say(view.brokenText.second, 18f, Modifier.widthIn(max = 560.dp), align = TextAlign.Center)
        Row(Modifier.padding(top = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Btn("Try again", acts::retryOpening, kind = BtnKind.PRIMARY, big = true); Btn("Quit", { acts.quit(true) }); view.broken?.let { ReportLink(acts, it) }
        }
    }
}
