package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AuditStatus
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import com.pratham.cloudstorage.ui_v2.tour.MissionTour
import com.pratham.cloudstorage.ui_v2.tour.MissionTourController
import com.pratham.cloudstorage.ui_v2.tour.MissionTourSection
import com.pratham.cloudstorage.ui_v2.tour.TourHomeActions
import com.pratham.cloudstorage.ui_v2.tour.TourState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G3e tour review shots: offer, checklist, "laptop is in", all done (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h640dp-xxhdpi")
class GraphiteG3TourShots {
    @get:org.junit.Rule val still = StillAnimations()

    private val actions = TourHomeActions(onTurnOn = {}, onCopyLink = {}, onInvite = {}, onConnectPhone = {}, onResetPassword = {})
    private fun login() = AuditEvent(actor = "alice", action = AuditAction.LOGIN_SUCCESS, path = "", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS)

    private fun shot(name: String, controller: () -> MissionTourController) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val tour = controller()
            captureRoboImage("build/outputs/roborazzi/g3/tour_${name}_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) { Frame { MissionTourSection(tour, actions) } }
            }
        }
    }

    @Composable private fun Frame(content: @Composable () -> Unit) {
        Column(Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }

    private fun controllerFor(state: TourState) = MissionTourController(null, state)

    @Test fun offer() = shot("offer") { controllerFor(MissionTour.initial(null, emptySet(), 0, finishedOldTour = true)) }
    @Test fun checklist() = shot("checklist") { controllerFor(MissionTour.initial(null, emptySet(), 0, false)).also { it.observe(true, emptyList()) } }
    @Test fun laptopIn() = shot("laptop_in") {
        controllerFor(MissionTour.initial(null, emptySet(), 0, false)).also { it.observe(true, emptyList()); it.observe(true, listOf(login())) }
    }
    @Test fun allDone() = shot("all_done") {
        controllerFor(MissionTour.initial(null, emptySet(), 0, false)).also {
            it.observe(true, listOf(login(),
                AuditEvent(actor = "alice", action = AuditAction.FILE_UPLOAD, path = "a.txt", sizeBytes = 1, durationMs = 1, status = AuditStatus.SUCCESS),
                AuditEvent(actor = "alice", action = AuditAction.SHARE_CREATED, path = "a.txt", sizeBytes = null, durationMs = null, status = AuditStatus.SUCCESS)))
        }
    }
}
