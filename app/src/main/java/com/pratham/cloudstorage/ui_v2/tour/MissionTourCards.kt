package com.pratham.cloudstorage.ui_v2.tour

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GCheckSquare
import com.pratham.cloudstorage.ui_v2.components.graphite.GCoachMark
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenu
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenuItem
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** Live tour state for the app frame: persisted, ticked by real events, and the "laptop is in" moment. */
class MissionTourController internal constructor(
    private val store: MissionTourStore?,
    initial: TourState,
) {
    var state by mutableStateOf(initial)
        private set
    /** The name a browser just signed in with (mission 2), shown until dismissed. */
    var celebratingActor by mutableStateOf<String?>(null)
        private set

    private fun set(next: TourState) {
        if (next != state) { state = next; store?.write(next) }
    }

    fun observe(cloudRunning: Boolean, events: List<AuditEvent>) {
        val before = state
        val after = MissionTour.observe(before, cloudRunning, events)
        if (Mission.OpenOnLaptop in MissionTour.newlyDone(before, after) && after.status != TourStatus.Hidden) {
            celebratingActor = events.lastOrNull { it.action == AuditAction.LOGIN_SUCCESS }?.actor ?: ""
        }
        set(after)
    }

    fun start() = set(MissionTour.start(System.currentTimeMillis()))
    fun decline() = set(MissionTour.close(state))
    fun hide() { celebratingActor = null; set(MissionTour.hide(state)) }
    fun resume() = set(MissionTour.resume(state))
    fun close() { celebratingActor = null; set(MissionTour.close(state)) }
    fun dismissCelebration() { celebratingActor = null }
}

@Composable
fun rememberMissionTour(finishedOldTour: Boolean, cloudRunning: Boolean, events: List<AuditEvent>): MissionTourController {
    val context = LocalContext.current
    val inspection = LocalInspectionMode.current
    val controller = remember {
        val store = if (inspection) null else MissionTourStore(context.applicationContext)
        MissionTourController(store, store?.read(finishedOldTour) ?: MissionTour.initial(null, emptySet(), 0L, finishedOldTour))
    }
    LaunchedEffect(cloudRunning, events) { controller.observe(cloudRunning, events) }
    return controller
}

/** What Home can do for each mission, using its existing callbacks. */
class TourHomeActions(
    val onTurnOn: () -> Unit,
    val onCopyLink: () -> Unit,
    val onInvite: () -> Unit,
    val onConnectPhone: (() -> Unit)?,
    val onResetPassword: (() -> Unit)?,
)

/** The tour's place on Home (T1, T2, T3, T6). Renders nothing while hidden or closed. */
@Composable
fun MissionTourSection(tour: MissionTourController, actions: TourHomeActions) {
    val state = tour.state
    when (state.status) {
        TourStatus.Offer -> OfferCard(onStart = tour::start, onDecline = tour::decline)
        TourStatus.Active -> {
            tour.celebratingActor?.let { actor ->
                LaptopInCard(actor, nextUp = state.next, onDismiss = tour::dismissCelebration, onResetPassword = actions.onResetPassword)
            }
            Checklist(state, actions, onHide = tour::hide)
        }
        TourStatus.Finished -> AllDoneCard(actions, onClose = tour::close)
        TourStatus.Hidden, TourStatus.Closed -> Unit
    }
}

@Composable
private fun OfferCard(onStart: () -> Unit, onDecline: () -> Unit) {
    val c = GraphiteTheme.colors
    GCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Lucide.Sparkles, contentDescription = null, tint = c.primaryText)
            Column(Modifier.weight(1f)) {
                Text("New: learn by doing", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
                Text(
                    "Four quick things to try with your own cloud. Each one ticks itself off when it really happens.",
                    style = EnablitTypographyV2.bodySmall,
                    color = c.text2
                )
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton("Start", onStart, style = GButtonStyle.Primary, size = GButtonSize.Small)
            GButton("Not now", onDecline, style = GButtonStyle.Tertiary, size = GButtonSize.Small)
        }
    }
}

private data class Coach(val title: String, val message: String, val actionLabel: String)

private fun Mission.coach(): Coach? = when (this) {
    Mission.TurnOn -> null
    Mission.OpenOnLaptop -> Coach("This is your link", "Open it in a browser on your laptop. We'll wait right here and cheer when you're in.", "Copy link")
    Mission.SendFile -> Coach("Send yourself a file", "On your laptop, drag any file into the Enablit tab. It lands here, in your folder.", "Got it")
    Mission.ShareSomething -> Coach(
        "Links switch themselves off",
        "On your laptop, open a file's menu and choose Share. Pick how long the link works. After that, nobody can open it, even if they still have it.",
        "Got it"
    )
}

@Composable
private fun Checklist(state: TourState, actions: TourHomeActions, onHide: () -> Unit) {
    val c = GraphiteTheme.colors
    var menu by remember { mutableStateOf(false) }
    var coachFor by rememberSaveable { mutableStateOf<Mission?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Get started", style = EnablitTypographyV2.headlineSmall, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
            Text("${state.doneCount} of ${MissionTour.total}", style = EnablitTypographyV2.labelLarge, color = c.text)
            Box {
                GIconButton(Lucide.EllipsisVertical, "Tour options", { menu = true })
                GMenu(menu, { menu = false }, listOf(GMenuItem("Hide for now", Lucide.EyeOff, onClick = onHide)))
            }
        }
        GListCard {
            Mission.entries.forEachIndexed { index, mission ->
                val done = mission in state.done
                val isNext = mission == state.next
                if (index > 0) GDivider()
                GListRow(
                    mission.title, mission.line.takeIf { !done },
                    Modifier.semantics { stateDescription = if (done) "Done" else if (isNext) "Next" else "Not yet" },
                    leading = {
                        if (done) GCheckSquare(true, fill = c.success, mark = c.surface)
                        else Box(Modifier.size(24.dp * LocalDensity.current.fontScale).border(GraphiteStroke.Emphasis, c.outline, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                            Text("${index + 1}", style = EnablitTypographyV2.labelMedium, color = c.text)
                        }
                    },
                    onClick = if (!isNext) null else if (mission == Mission.TurnOn) actions.onTurnOn else ({ coachFor = mission }),
                    onClickLabel = if (mission == Mission.TurnOn) "turn it on" else "show me"
                )
            }
        }
    }
    // A coach mark only ever explains the mission that is next; once it ticks, the coach goes away.
    val coachMission = coachFor?.takeIf { it == state.next }
    val coach = coachMission?.coach()
    if (coachMission != null && coach != null) {
        GCoachMark(
            title = coach.title,
            message = coach.message,
            step = coachMission.ordinal + 1,
            total = MissionTour.total,
            stepLabel = "Mission ${coachMission.ordinal + 1} of ${MissionTour.total}",
            nextLabel = coach.actionLabel,
            skipLabel = "Not now",
            onNext = {
                if (coachMission == Mission.OpenOnLaptop) actions.onCopyLink()
                coachFor = null
            },
            onSkip = { coachFor = null },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LaptopInCard(actor: String, nextUp: Mission?, onDismiss: () -> Unit, onResetPassword: (() -> Unit)?) {
    val c = GraphiteTheme.colors
    GCard(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WeatherElement(WeatherState.On, size = 56.dp, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text("Your laptop is in!", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
                Text(
                    if (actor.isNotBlank()) "Someone just signed in as $actor from a browser." else "Someone just signed in from a browser.",
                    style = EnablitTypographyV2.bodySmall,
                    color = c.text2
                )
            }
        }
        nextUp?.let { Text("Next: ${it.title.replaceFirstChar(Char::lowercase)}", style = EnablitTypographyV2.labelMedium, color = c.text2, modifier = Modifier.padding(top = 8.dp)) }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GButton("Nice", onDismiss, size = GButtonSize.Small)
            if (onResetPassword != null) GButton("Wasn't you? Change your password", onResetPassword, style = GButtonStyle.QuietDestructive, size = GButtonSize.Small)
        }
    }
}

@Composable
private fun AllDoneCard(actions: TourHomeActions, onClose: () -> Unit) {
    val c = GraphiteTheme.colors
    GCard {
        Text("You know the basics!", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
        Text("That's everything you need day to day.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        Text("When you're ready, try these", style = EnablitTypographyV2.labelMedium, color = c.text2, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        TryRow(Lucide.Users, "Invite someone", "Let family look at or add files", actions.onInvite)
        TryRow(Lucide.Laptop, "Add another device", "Open the files on your laptop or another phone", actions.onConnectPhone)
        TryRow(Lucide.Moon, "Keep it on overnight", "Plug in and leave it running", null)
        Text("Replay the tour any time: More, then Get help.", style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.padding(top = 8.dp))
        GButton("Done", onClose, style = GButtonStyle.Secondary, fullWidth = true, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TryRow(icon: ImageVector, title: String, line: String, onClick: (() -> Unit)?) {
    val c = GraphiteTheme.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = c.text2)
        Column(Modifier.weight(1f)) {
            Text(title, style = EnablitTypographyV2.bodyMedium, color = c.text)
            Text(line, style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
        if (onClick != null) GButton("Open", onClick, style = GButtonStyle.Tertiary, size = GButtonSize.Small)
    }
}
