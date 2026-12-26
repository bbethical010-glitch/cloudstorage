package com.pratham.cloudstorage.ui_v2.shots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenu
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenuItem
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GNavItem
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.devices.ConnectSheet
import com.pratham.cloudstorage.ui_v2.screens.InviteSheet
import com.pratham.cloudstorage.ui_v2.screens.Invited
import com.pratham.cloudstorage.ui_v2.theme.EnablitThemeV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import androidx.compose.runtime.remember
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.pratham.cloudstorage.Invitation
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.MemoryPreferences
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.ProfileManager
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.screens.UsersScreenV2
import org.junit.Assert.assertEquals
import org.robolectric.RobolectricTestRunner
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dialogs, menus, sheets and the nav bar on a narrow (360 dp) phone, both themes. Whole screen, since overlays live in their own windows. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi")
class GraphiteOverlayShots(private val mode: ThemeMode) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun modes() = listOf(arrayOf<Any>(ThemeMode.LIGHT), arrayOf<Any>(ThemeMode.DARK))
    }

    @get:Rule(order = 0) val still = StillAnimations()
    @get:Rule(order = 1) val compose = createComposeRule()

    private fun shot(name: String, act: () -> Unit = {}, content: @Composable () -> Unit) {
        compose.setContent {
            EnablitThemeV2(themeMode = mode) {
                Box(Modifier.fillMaxSize().background(GraphiteTheme.colors.bg)) { content() }
            }
        }
        act()
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/overlay/${name}_${mode.name.lowercase()}.png")
    }

    @Test fun deleteDialog() = shot("delete") {
        GDialog("Delete “holiday.mov”?", "It moves to the Bin for 30 days.", "Move to Bin", {}, {}, destructive = true, icon = Lucide.Trash2)
    }

    @Test fun newFolderDialog() = shot("new_folder") {
        GDialog("New folder", "Give it a short name you'll recognise.", "Create", {}, {}, icon = Lucide.FolderPlus) {
            GTextField("", {}, "Folder name", placeholder = "For example, Invoices")
        }
    }

    @Test fun sheet() = shot("invite_sheet") { InviteSheet({}) { _, _ -> error("nobody is invited here") } }

    @Test fun invited() = shot("invited_sheet", act = {
        compose.onNode(hasSetTextAction()).performTextInput("Sara"); compose.onNodeWithText("Next").performScrollTo().performClick()
        compose.waitUntil(20_000) { compose.onAllNodesWithText("calm-river-lamp-581").fetchSemanticsNodes().isNotEmpty() }
    }) { InviteSheet({}) { name, _ -> Invited.Yes(name, "calm-river-lamp-581", "the message") } }

    @Test fun connect() {
        val id = "AB".repeat(32); var found: Pair<JoinLinkContract.Target, Invitation.Read?>? = null
        shot("connect_sheet") { ConnectSheet({ JoinLinkContract.parseWebLink(it, "https://relay.example") }, { to, with -> found = to to with }, {}, {}) }
        // The whole message, pasted: no further tap.
        compose.onNode(hasSetTextAction()).performTextInput(Invitation.write("Maya", "https://relay.example/node/$id", "Sara"))
        compose.waitForIdle()
        org.junit.Assert.assertEquals(listOf(id, "Sara", "Maya"), found?.let { listOf(it.first.nodeId, it.second?.name, it.second?.from) })
    }

    @Test fun qrCode() = shot("qr_code") {
        QrCodeModalV2(qrContent = "enablit:7KQ29F4M", codeDisplay = "7KQ29F4M", onDismiss = {})
    }

    @Test fun people() = shot("people", act = {
        compose.waitUntil(20_000) { compose.onAllNodesWithText("alice", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }) {
        val manager = remember {
            val prefs = MemoryPreferences()
            NodeSecurity.establishLocalOwner(prefs, "owner", "synthetic owner password")
            NodeSecurity.createProfile(prefs, "alice", "VIEWER", "synthetic alice password")
            NodeSecurity.createProfile(prefs, "bob", "EDITOR", "synthetic bob password")
            ProfileManager(prefs)
        }
        UsersScreenV2(manager, "https://relay.example/#/c/7KQ29F4M", onBack = {})
    }

    @Test fun menu() = shot("menu") {
        Box(Modifier.padding(80.dp)) {
            GMenu(true, {}, listOf(GMenuItem("Rename", Lucide.Pencil) {}, GMenuItem("Delete", Lucide.Trash2, destructive = true) {}))
        }
    }

    @Test fun focusAndNav() = shot("focus_nav", act = { compose.onNodeWithContentDescription("Your name").performClick() }) {
        Column {
            GTextField("Asha", {}, "Your name", Modifier.padding(16.dp))
            GNavBar(
                listOf(
                    GNavItem(0, "Home", Lucide.House), GNavItem(1, "Files", Lucide.FolderOpen),
                    GNavItem(2, "Activity", Lucide.ArrowDownUp, badgeCount = 2), GNavItem(3, "Sharing", Lucide.Link), GNavItem(4, "More", Lucide.Ellipsis)
                ),
                2, {}
            )
        }
    }
}

/** A held-down button, with animations on: its face sinks into the shadow, and the shadow and the target stay put. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h200dp-xhdpi")
class GraphitePressShots {
    @get:Rule val compose = createComposeRule()

    @Test fun pressedButton() {
        var taps = 0
        compose.setContent {
            EnablitThemeV2(themeMode = ThemeMode.LIGHT) {
                Column(Modifier.fillMaxSize().background(GraphiteTheme.colors.bg).padding(24.dp)) {
                    GButton("Send link", { taps++ }, style = GButtonStyle.Primary, fullWidth = true)
                    GButton("Not pressed", {}, style = GButtonStyle.Primary, fullWidth = true)
                }
            }
        }
        val button = compose.onNodeWithText("Send link")
        val before = button.fetchSemanticsNode().boundsInRoot
        button.performTouchInput { down(center) }
        compose.waitForIdle()
        captureScreenRoboImage("build/outputs/roborazzi/overlay/pressed.png")
        assertEquals(before, button.fetchSemanticsNode().boundsInRoot)
        button.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(1, taps)
    }
}
