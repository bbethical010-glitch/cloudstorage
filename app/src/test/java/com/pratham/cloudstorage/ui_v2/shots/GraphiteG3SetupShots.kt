package com.pratham.cloudstorage.ui_v2.shots

import android.net.Uri
import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.SetupAgreement
import com.pratham.cloudstorage.ui_v2.screens.AgeAnswers
import com.pratham.cloudstorage.ui_v2.screens.SetupFlowV2
import com.pratham.cloudstorage.ui_v2.screens.SetupStep
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G3d setup review shots, every step in both themes (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class GraphiteG3SetupShots {
    @get:org.junit.Rule val still = StillAnimations()

    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g3/setup_${name}_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) { content() }
            }
        }
    }

    @Composable private fun flow(step: SetupStep, folder: Boolean = true, running: Boolean = false, reach: HostReachability = HostReachability.STARTING, age: AgeAnswers = AgeAnswers.ANSWERED) =
        SetupFlowV2(
            folderUri = if (folder) Uri.parse("content://x/tree/primary%3ADocs%2FEnablit") else null,
            hasPasswordSet = false, onSelectFolder = {}, onSetPassword = { _, _ -> }, onComplete = {},
            isNodeRunning = running, isNodeStarting = false, reachability = reach,
            consoleUrl = "https://enablit.onrender.com/#/c/7KQ29F4M", initialStep = step, age = age,
        )

    @Test fun setupSteps() {
        shot("1_welcome") { flow(SetupStep.Welcome) }
        shot("1b_how") { flow(SetupStep.HowItWorks) }
        shot("1c_age") { flow(SetupStep.Age, age = AgeAnswers(SetupAgreement.State.UNANSWERED)) }
        shot("1d_parent") { flow(SetupStep.Parent, age = AgeAnswers(SetupAgreement.State.NEEDS_PARENT)) }
        shot("2_folder") { flow(SetupStep.Folder, folder = false) }
        shot("2b_folder_chosen") { flow(SetupStep.Folder) }
        shot("3_account") { flow(SetupStep.Account) }
        shot("4_awake") { flow(SetupStep.Awake) }
        shot("5_turn_on") { flow(SetupStep.TurnOn) }
        shot("5b_starting") { flow(SetupStep.TurnOn, running = true, reach = HostReachability.CONNECTING) }
        shot("6_laptop") { flow(SetupStep.Laptop, running = true, reach = HostReachability.REACHABLE) }
    }
}
