package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.ui_v2.screens.UpdateAvailableCardV2
import com.pratham.cloudstorage.ui_v2.screens.UpdateGateV2
import com.pratham.cloudstorage.ui_v2.screens.UpdateOfferV2
import com.pratham.cloudstorage.ui_v2.screens.UpdateRequiredScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The update screen and card (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h900dp-xxhdpi")
class UpdateScreenShots {
    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val rule = createComposeRule()

    private fun shot(name: String, scale: Float = 1f, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) captureRoboImage("build/outputs/roborazzi/update/${name}_${mode.name.lowercase()}.png") {
            EnablitThemeV2(themeMode = mode) {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale)) { content() }
            }
        }
    }

    @Test fun pictures() {
        shot("required") { UpdateRequiredScreenV2("1.18", opening = false, failed = false, filesMoving = 0, onUpdate = {}, onOpenStore = {}) }
        shot("required_busy_failed") { UpdateRequiredScreenV2("1.18", opening = false, failed = true, filesMoving = 3, onUpdate = {}, onOpenStore = {}) }
        shot("required_large_text", 2f) { UpdateRequiredScreenV2("1.18", opening = false, failed = true, filesMoving = 3, onUpdate = {}, onOpenStore = {}) }
        shot("available") {
            Column(Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg).padding(16.dp)) { UpdateAvailableCardV2(UpdateOfferV2(false, false, {}, {})) }
        }
    }

    @Test fun theAppIsGoneWhileAnUpdateIsRequiredAndComesBack() {
        var required by mutableStateOf(false)
        var updates = 0
        rule.setContent {
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
                UpdateGateV2(required, { UpdateRequiredScreenV2("1.18", false, false, 0, { updates++ }, {}) }) { Text("The app") }
            }
        }
        rule.onNodeWithText("The app").assertIsDisplayed()
        required = true
        rule.waitForIdle()
        rule.onNodeWithText("The app").assertDoesNotExist()
        rule.onNodeWithText("Later").assertDoesNotExist()
        rule.onNodeWithText("Update Enablit").performScrollTo().assertHasClickAction().performClick()
        assertEquals(1, updates)
        required = false
        rule.waitForIdle()
        rule.onNodeWithText("The app").assertIsDisplayed()
    }

    @Test fun theCardUpdatesOrWaits() {
        var updates = 0; var later = 0
        rule.setContent { EnablitThemeV2(themeMode = ThemeMode.LIGHT) { UpdateAvailableCardV2(UpdateOfferV2(false, false, { updates++ }, { later++ })) } }
        rule.onNodeWithText("Update Enablit").performClick()
        rule.onNodeWithText("Later").performClick()
        assertEquals(1 to 1, updates to later)
    }
}
