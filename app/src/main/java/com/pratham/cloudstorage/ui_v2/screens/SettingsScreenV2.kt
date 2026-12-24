package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GSwitchRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode

/** The memory modes the app stores ("Low", "Balanced", "Performance") with friendlier names. */
internal val memoryModeOptions = listOf("Low" to "Save memory", "Balanced" to "Balanced", "Performance" to "Fastest")

/**
 * More (G3g): everything that isn't Home, Files, Activity or Sharing, in plain words. Same parameters and
 * callbacks as before; nothing was removed. The online address sits under "Advanced" because almost nobody
 * needs it.
 */
@Composable
fun SettingsScreenV2(
    guestAccessEnabled: Boolean,
    memoryMode: String,
    relayBaseUrl: String,
    onToggleGuestAccess: (Boolean) -> Unit,
    onSetMemoryMode: (String) -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onSetThemeMode: (ThemeMode) -> Unit = {},
    onUpdateRelayBaseUrl: (String) -> Unit,
    onResetPassword: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onManageUsers: () -> Unit,
    onReplayTutorial: () -> Unit = {},
    onViewLogs: () -> Unit = {},
    /** G3c: "Your other devices" lives under More now that it has no tab of its own. */
    onOpenRemote: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = GraphiteTheme.colors
    var addressInput by remember(relayBaseUrl) { mutableStateOf(relayBaseUrl) }
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    var noBrowserFor by remember { mutableStateOf<String?>(null) }
    fun openPage(page: String) {
        noBrowserFor = null
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://enablit.pages.dev/$page/")))
        } catch (_: ActivityNotFoundException) {
            noBrowserFor = page
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("More", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })

        Section("People and phones") {
            NavRow(Lucide.Users, "People", "Who can sign in, and what they can do", onManageUsers)
            if (onOpenRemote != null) {
                GDivider()
                NavRow(Lucide.Laptop, "Your other devices", "Open the files on your laptop or another phone", onOpenRemote)
            }
        }

        Section("Keep it running") {
            NavRow(Lucide.BatteryCharging, "Battery", "Set Enablit to “Unrestricted” so the phone doesn't pause it", onOpenBatterySettings)
            GDivider()
            NavRow(Lucide.Bell, "Notifications", "See when your cloud is on, and when files arrive", onOpenNotificationSettings)
            GDivider()
            Text("Phone performance", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.padding(top = 12.dp))
            Text("How much memory Enablit may use while moving files.", style = EnablitTypographyV2.bodySmall, color = c.text2)
            GSegmented(
                memoryModeOptions,
                memoryModeOptions.firstOrNull { it.first.equals(memoryMode, ignoreCase = true) }?.first ?: "Balanced",
                onSetMemoryMode,
                Modifier.padding(top = 8.dp, bottom = 4.dp)
            )
        }

        Section("Sharing") {
            GSwitchRow(
                label = "Let guests see your Public folder",
                checked = guestAccessEnabled,
                onCheckedChange = onToggleGuestAccess,
                description = if (guestAccessEnabled)
                    "On. Without signing in, people can look at (not change) files in a folder named “Public”. Everything else still needs a sign-in."
                else "Off. Everyone has to sign in."
            )
        }

        Section("Look and feel") {
            Text("Appearance", style = EnablitTypographyV2.titleSmall, color = c.text)
            Text("Use the phone's setting, or always light or dark.", style = EnablitTypographyV2.bodySmall, color = c.text2)
            GSegmented(
                listOf(ThemeMode.SYSTEM to "Phone setting", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"),
                themeMode,
                onSetThemeMode,
                Modifier.padding(top = 8.dp, bottom = 4.dp)
            )
            GDivider()
            NavRow(Lucide.Sparkles, "Show me around", "Play the getting-started tour again", onReplayTutorial)
        }

        Section("Your password") {
            Text(
                "Forgot it, or think someone else knows it? Resetting signs everyone out and asks you for a new name and password on this phone.",
                style = EnablitTypographyV2.bodySmall,
                color = c.text2
            )
            GButton("Reset your password", onResetPassword, style = GButtonStyle.QuietDestructive, icon = Lucide.RotateCcwKey,
                modifier = Modifier.padding(top = 8.dp))
        }

        Section("Privacy") {
            ControlPrivacyCardV2()
            GDivider(Modifier.padding(top = 8.dp))
            // Google Play asks for the policy inside the app as well as in the store.
            NavRow(Lucide.ShieldCheck, "Privacy policy", "Opens in your browser") { openPage("privacy") }
            GDivider()
            NavRow(Lucide.FileText, "Terms of use", "Opens in your browser") { openPage("terms") }
            noBrowserFor?.takeIf { it != "support" }?.let { NoBrowser(it) }
        }

        Section("Help") {
            NavRow(Lucide.CircleHelp, "Get help", "Questions and answers, in your browser") { openPage("support") }
            noBrowserFor?.takeIf { it == "support" }?.let { NoBrowser(it) }
            GDivider()
            NavRow(Lucide.Bug, "Report a problem", "Tell us what went wrong. Passwords and file names are never included.", onViewLogs)
            GDivider()
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = if (advancedOpen) "hide advanced" else "show advanced") { advancedOpen = !advancedOpen },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Advanced", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.weight(1f))
                Icon(if (advancedOpen) Lucide.ChevronUp else Lucide.ChevronDown, contentDescription = null, tint = c.text2)
            }
            if (advancedOpen) {
                Text(
                    "Online address: where browsers reach your phone. Change it only if you run your own Enablit online.",
                    style = EnablitTypographyV2.bodySmall,
                    color = c.text2
                )
                GTextField(
                    value = addressInput,
                    onValueChange = { addressInput = it },
                    label = "Online address",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.padding(top = 8.dp)
                )
                GButton(
                    "Save address",
                    { onUpdateRelayBaseUrl(addressInput.trim()) },
                    size = GButtonSize.Small,
                    enabled = addressInput.isNotBlank() && addressInput != relayBaseUrl,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        val version = BuildConfig.VERSION_NAME
        Text(
            "Enablit $version",
            style = EnablitTypographyV2.labelMedium,
            color = c.text2,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = EnablitTypographyV2.labelLarge, color = GraphiteTheme.colors.text2, modifier = Modifier.semantics { heading() })
        GCard { content() }
    }
}

@Composable
private fun NavRow(icon: ImageVector, title: String, line: String, onClick: () -> Unit) {
    val c = GraphiteTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = title.lowercase(), onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = c.text2)
        Column(Modifier.weight(1f)) {
            Text(title, style = EnablitTypographyV2.titleSmall, color = c.text)
            Text(line, style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
        Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text2)
    }
}

@Composable
private fun NoBrowser(page: String) =
    ProblemText("No browser found on this phone. The page is enablit.pages.dev/$page", AppProblem("No browser found", "NO_BROWSER"), Modifier.padding(vertical = 8.dp))
