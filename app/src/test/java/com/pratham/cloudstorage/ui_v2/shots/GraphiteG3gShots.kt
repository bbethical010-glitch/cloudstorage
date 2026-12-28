package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.ui_v2.screens.DashboardSkeletonV2
import com.pratham.cloudstorage.ui_v2.screens.SettingsScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G3g review shots, both themes (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h1700dp-xxhdpi")
class GraphiteG3gShots {
    @get:org.junit.Rule val still = StillAnimations()

    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g3/g_${name}_${mode.name.lowercase()}.png") { EnablitThemeV2(themeMode = mode) { content() } }
        }
    }

    @Test fun screens() {
        shot("more") {
            SettingsScreenV2(onOpen = {}, onOpenDevices = {})
        }
        shot("report") {
            com.pratham.cloudstorage.ui_v2.screens.ReportPage({}, {}, ReportSamples.all)
        }
        shot("skeleton") { DashboardSkeletonV2() }
    }
}
