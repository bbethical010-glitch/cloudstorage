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
import com.pratham.cloudstorage.AndroidErrorKind
import com.pratham.cloudstorage.AndroidOperationErrorV2
import com.pratham.cloudstorage.AndroidOperationV2
import com.pratham.cloudstorage.ui_v2.components.ProblemCard
import com.pratham.cloudstorage.ui_v2.copy.NoticeKind
import com.pratham.cloudstorage.ui_v2.copy.problem
import com.pratham.cloudstorage.ui_v2.screens.OperationErrorCardV2
import com.pratham.cloudstorage.ui_v2.screens.StorageDisconnectedScreenV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G3 review shots (opt-in: -PgraphiteShots). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h1700dp-xxhdpi")
class GraphiteG3Shots {
    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g3/${name}_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) { content() }
            }
        }
    }

    @Test fun errorSurfaces() = shot("errors") {
        Column(Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OperationErrorCardV2(AndroidOperationErrorV2(AndroidOperationV2.UPLOAD, "java.io.IOException: EIO (synthetic)"), onRetry = {}, onDismiss = {})
            OperationErrorCardV2(AndroidOperationErrorV2(AndroidOperationV2.HOST_START, "no internet: network is unreachable"), onRetry = {}, onDismiss = {})
            ProblemCard(AndroidErrorKind.RELAY_UNREACHABLE.problem(), details = "Error · connection_failure")
            ProblemCard(NoticeKind.BATTERY.problem())
            ProblemCard(NoticeKind.UPDATE_REQUIRED.problem(), details = "Version 1.18 is older than the oldest supported version.")
        }
    }

    @Test fun folderMissing() = shot("folder_missing") { StorageDisconnectedScreenV2(onSelectFolder = {}, onRetry = {}, lastKnownLocation = "Docs/Share") }
}
