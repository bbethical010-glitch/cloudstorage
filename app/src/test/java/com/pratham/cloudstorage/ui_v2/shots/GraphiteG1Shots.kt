package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.pratham.cloudstorage.ui_v2.components.graphite.*
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** G1 component gallery in both themes for owner review. Opt-in: ./gradlew :app:testDebugUnitTest -PgraphiteShots */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h2200dp-xxhdpi")
class GraphiteG1Shots {
    @get:org.junit.Rule val still = StillAnimations()


    private fun shot(name: String, content: @Composable () -> Unit) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            captureRoboImage("build/outputs/roborazzi/g1/${name}_${mode.name.lowercase()}.png") {
                EnablitThemeV2(themeMode = mode) {
                    Column(
                        Modifier.fillMaxWidth().background(GraphiteTheme.colors.bg).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) { content() }
                }
            }
        }
    }

    @Composable private fun Label(text: String) =
        Text(text, style = EnablitTypographyV2.labelMedium, color = GraphiteTheme.colors.text2)

    @OptIn(ExperimentalLayoutApi::class)
    @Test fun buttonsAndInputs() = shot("buttons_inputs") {
        Label("Buttons")
        GButton("Upload", {}, style = GButtonStyle.Primary, icon = Lucide.Upload, fullWidth = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton("New folder", {}, icon = Lucide.FolderPlus)
            GButton("Cancel", {}, style = GButtonStyle.Tertiary)
            GButton("Pin", {}, style = GButtonStyle.Signal, icon = Lucide.Pin)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton("Delete", {}, style = GButtonStyle.Destructive, icon = Lucide.Trash2)
            GButton("Revoke link", {}, style = GButtonStyle.QuietDestructive, icon = Lucide.Link2Off)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton("Uploading", {}, style = GButtonStyle.Primary, loading = true)
            GButton("Disabled", {}, style = GButtonStyle.Primary, enabled = false)
            GIconButton(Lucide.EllipsisVertical, "More", {})
        }
        Label("Inputs")
        GTextField("", {}, label = "Folder name", placeholder = "For example, Invoices 2026", helper = "Letters, numbers and spaces")
        GTextField("short", {}, label = "Password", error = "Use at least 8 characters", leadingIcon = Lucide.Lock)
        GTextField("node-7f3a", {}, label = "Phone ID", enabled = false)
        GSwitchRow("Share phone model", checked = true, onCheckedChange = {}, description = "Helps fix device-specific problems")
        GCheckboxRow("Keep a copy on this computer", checked = false, onCheckedChange = {})
        GSegmented(listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), ThemeMode.LIGHT, {})
        Label("Status")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            GStatus.entries.forEach { GStatusBadge(it) }
        }
        GProgressBar(0.42f, GProgressTone.Upload)
        GProgressBar(0.71f, GProgressTone.Download)
        GProgressBar(1f, GProgressTone.Success)
        GProgressBar(0.63f, GProgressTone.Error)
        GProgressBar(null, GProgressTone.Download, reduceMotion = true)
    }

    @Test fun filesAndCards() = shot("files_cards") {
        GSectionHeader("Projects", trailing = { GIconButton(Lucide.ListFilter, "Sort", {}) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GFolderCard("Projects", "48 items · 2.1 GB", Modifier.weight(1f), tint = GraphiteTheme.colors.tintBlue) {}
            GFolderCard("Camera", "1,204 items", Modifier.weight(1f)) {}
        }
        GCard(contentPadding = 0.dp) {
            GFileRow("Q4-report.pdf", FileTypeClass.PDF, "2.4 MB", "Dec 13", shared = true, onMore = {}, onClick = {})
            GDivider()
            GFileRow("IMG_2048.jpg", FileTypeClass.IMAGE, "5.1 MB", "Dec 13", selected = true, onToggleSelected = {}, onMore = {})
            GDivider()
            GFileRow("site-walkthrough-final-cut-v3-really-final.mp4", FileTypeClass.VIDEO, "412 MB", "Dec 12", onMore = {}, onClick = {})
            GDivider()
            GFileRow("backup-2026-12.zip", FileTypeClass.ARCHIVE, "1.2 GB", "Dec 10", onMore = {}, onClick = {})
            GDivider()
            GFileRow("RelayServer.kt", FileTypeClass.CODE, "18 KB", "Dec 6", onMore = {}, onClick = {})
        }
        GEmptyState(Lucide.FolderOpen, "This folder is empty", "Upload from this phone or from a browser.", actionLabel = "Upload files", onAction = {}, secondaryLabel = "New folder", onSecondary = {})
    }

    @Test fun feedback() = shot("feedback") {
        GErrorCard(GErrorLevel.Quiet, "Reconnecting", "The connection dropped. Enablit is trying again.", null, selfFixing = true)
        GErrorCard(GErrorLevel.Nudge, "Allow background activity", "Your phone may pause Enablit when the screen is off.", null, fixLabel = "Open battery settings", onFix = {})
        GErrorCard(GErrorLevel.Stop, "Can't find your folder", "The folder was moved or the drive was unplugged.", com.pratham.cloudstorage.AppProblem("Can't find your folder", "TEST"), fixLabel = "Choose folder", onFix = {}, supportDetails = "SAF_GRANT_REVOKED uri=content://…")
        GToast(GToastKind.Success, "Upload complete", null, message = "trip-photos.zip is on your phone.")
        GToast(GToastKind.Error, "Upload failed", com.pratham.cloudstorage.AppProblem("Upload failed", "TEST"), message = "Your phone went offline.", actionLabel = "Retry", onAction = {})
        GCoachMark("Turn it on", "Tap the weather to start your cloud.", step = 1, total = 4, onNext = {}, onSkip = {})
        GNavBar(
            listOf(
                GNavItem("home", "Home", Lucide.House),
                GNavItem("files", "Files", Lucide.Folder),
                GNavItem("transfers", "Transfers", Lucide.ArrowUpDown, badgeCount = 2),
                GNavItem("more", "More", Lucide.Settings),
            ),
            selected = "home", onSelect = {}
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Lucide.Cloud, Lucide.Smartphone, Lucide.Share2, Lucide.Shield, Lucide.HardDrive, Lucide.Bell, Lucide.Search, Lucide.QrCode).forEach {
                Icon(it, contentDescription = null, tint = GraphiteTheme.colors.text)
            }
        }
    }
}
