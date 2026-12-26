package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ui_v2.icons.Lucide

/*
 * The app while the cloud is off and the person went past the start screen. The files of other devices, people and
 * settings work as always. What needs this computer's own cloud says so, with the way on.
 */

/** What is wrong or going on, and what there is to do about it. The same as on the start screen. [drive]: also another drive. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WhileOff(view: View, acts: Acts, drive: Boolean, centered: Boolean, modifier: Modifier = Modifier) {
    val what: @Composable () -> Unit = {
        val stage = view.stage
        when (stage) {
            Stage.Ready, Stage.Resting -> Btn("Turn on my cloud", acts::turnOn, kind = BtnKind.PRIMARY, icon = Lucide.Power)
            Stage.NotAllowed -> Btn("Open settings", acts::allowInSystem, kind = BtnKind.PRIMARY)
            Stage.NoInternet -> Btn("Stop waiting", { acts.turnOff() })
            is Stage.NeedsKey -> if (stage.gone) Btn("Get a new link", { acts.ask(Ask.NewLink) }, kind = BtnKind.PRIMARY) else Btn("Try again", acts::turnOn, kind = BtnKind.PRIMARY)
            Stage.DidNotWork -> Btn("Try again", acts::turnOn, kind = BtnKind.PRIMARY)
            is Stage.Waking -> Btn("Stop", { acts.turnOff() })
            Stage.DriveAway, Stage.DriveRemoved, Stage.FolderGone -> if (drive) Btn("Use another drive", { acts.ask(Ask.AnotherDrive) })
            Stage.AlmostRemoved, Stage.Awake -> Unit
        }
        if (centered && view.driveHere) ShowDrive(view, acts)
        stage.problem?.let { ReportLink(acts, it) }
    }
    // In Home's card one below the other: the card grows with a column, not with lines that wrap.
    if (centered) FlowRow(modifier, Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { what() } else Column(modifier) { what() }
}

/** The drive is in this computer, so its files are never out of reach. */
@Composable
internal fun ShowDrive(view: View, acts: Acts) = Btn(if (view.mac) "Show in Finder" else "Show in File Explorer", acts::showDrive, icon = Lucide.FolderOpen)

/** The corner under the places, while the cloud is off. */
internal fun cornerOf(stage: Stage): Pair<String, Int> = when (stage) {
    is Stage.Waking, Stage.Awake -> "Waking up…" to 1
    Stage.NoInternet -> "No internet" to 2
    Stage.NotAllowed, is Stage.NeedsKey, Stage.DidNotWork -> "Needs help" to 2
    else -> "Cloud is off" to 1
}

/** What the drive's card says about it. */
internal fun driveSays(stage: Stage, folder: Boolean): String = when (stage) {
    Stage.DriveRemoved -> "Safely removed"; Stage.AlmostRemoved -> "Everything is saved"; Stage.DriveAway -> "Not plugged in"; Stage.FolderGone -> "Not found"
    Stage.NotAllowed -> "Not allowed yet"
    else -> if (folder) "On this computer" else "Plugged in"
}
