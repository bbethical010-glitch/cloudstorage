package com.pratham.cloudstorage.ui_v2.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.AutoLaunchGuidance
import com.pratham.cloudstorage.BackgroundUse
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GPageTitle
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/** The memory modes the app stores ("Low", "Balanced", "Performance") with friendlier names. */
internal val memoryModeOptions = listOf("Low" to "Save memory", "Balanced" to "Balanced", "Performance" to "Fastest")

/** A page behind More, or behind whatever asked for it: back returns there. */
@Composable
internal fun Page(page: MorePage, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onBack)
    Column(
        Modifier.fillMaxSize().background(GraphiteTheme.colors.bg).statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GPageTitle(page.label, "Back", onBack)
        content()
    }
}

@Composable
internal fun Words(text: String) = Text(text, style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)

/** Green once it is set, yellow while it is still to do. The words beside it say the same. */
@Composable
private fun SetTile(icon: ImageVector, set: Boolean) = GIconTile(icon, GraphiteTheme.colors.run { if (set) tintGreen else tintMustard })

@Composable
fun KeepRunningPage(memoryMode: String, onSetMemoryMode: (String) -> Unit, onOpenBatterySettings: () -> Unit, onOpenNotificationSettings: () -> Unit, onBack: () -> Unit, onBackgroundUse: () -> Unit = {}) = Page(MorePage.KeepRunning, onBack) {
    val context = LocalContext.current
    val mayBePaused = rememberMayBePaused()
    val family = remember { AutoLaunchGuidance.currentFamily() }
    var allowed by remember { mutableStateOf(!autoLaunchToDo(context)) }
    Words("So your files stay within reach when the screen is off.")
    if (mayBePaused) BackgroundAccessCardV2()
    if (family != null && !allowed) AutoLaunchCardV2(family, { AutoLaunchGuidance.acknowledge(context); allowed = true })
    GListCard {
        if (BackgroundUse.onThisPhone()) {
            val toDo = BackgroundUse.toDo(context)
            GListRow("Background use", if (toDo) "Not set. Your phone may turn your cloud off." else "You said it's set", leading = { SetTile(Lucide.Moon, !toDo) }, lineMax = 4, onClick = onBackgroundUse.takeIf { !toDo },
                trailing = if (toDo) ({ GButton("Set", onBackgroundUse, Modifier.padding(end = 12.dp).semantics { contentDescription = "Set background use" }, size = GButtonSize.Small) }) else null)
            GDivider()
        }
        if (!mayBePaused) { GListRow("Battery", "Set. Your phone won't pause Enablit.", leading = { SetTile(Lucide.BatteryCharging, true) }, onClick = onOpenBatterySettings); GDivider() }
        if (family != null && allowed) { GListRow("Allow auto launch", "You said it's on", leading = { SetTile(Lucide.Power, true) }, onClick = { AutoLaunchGuidance.openSettings(context) }); GDivider() }
        val notifications = rememberNotificationsOn()
        GListRow("Notifications", if (notifications) "On" else "Off. You won't see when your cloud is on.", leading = { SetTile(Lucide.Bell, notifications) }, onClick = onOpenNotificationSettings)
    }
    GSectionHeader("Speed")
    GSegmented(memoryModeOptions, memoryModeOptions.firstOrNull { it.first.equals(memoryMode, ignoreCase = true) }?.first ?: "Balanced", onSetMemoryMode)
    Words("How much memory Enablit may use while moving files. Balanced suits most phones.")
}

@Composable
private fun rememberNotificationsOn(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var on by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) on = NotificationManagerCompat.from(context).areNotificationsEnabled() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return on
}

@Composable
fun PasswordPage(owner: String?, onResetPassword: () -> Unit, onBack: () -> Unit) = Page(MorePage.Password, onBack) {
    if (owner != null) GListCard { GListRow(owner, "You. This name and your password open your files.", icon = Lucide.User) }
    Words("Forgot your password, or think someone else knows it? Resetting signs everyone out and asks you for a new name and password on this phone.")
    GButton("Reset your password", onResetPassword, style = GButtonStyle.QuietDestructive, icon = Lucide.RotateCcwKey)
}

@Composable
fun AppearancePage(themeMode: ThemeMode, onSetThemeMode: (ThemeMode) -> Unit, onBack: () -> Unit) = Page(MorePage.Appearance, onBack) {
    Words("Use the phone's setting, or always light or dark.")
    GSegmented(listOf(ThemeMode.SYSTEM to "Phone setting", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), themeMode, onSetThemeMode)
}

@Composable
fun PrivacyPage(onBack: () -> Unit, age: AgeAnswers = AgeAnswers.ANSWERED) = Page(MorePage.Privacy, onBack) {
    val pages = rememberWebPages()
    GCard { ControlPrivacyCardV2(age) }
    GListCard {
        // Google Play asks for the policy inside the app as well as in the store.
        GListRow("Privacy policy", "Opens in your browser", icon = Lucide.ShieldCheck, onClick = { pages.open("privacy") })
        GDivider()
        GListRow("Terms of use", "Opens in your browser", icon = Lucide.FileText, onClick = { pages.open("terms") })
    }
    pages.missing?.let { NoBrowser(it) }
}

@Composable
fun HelpPage(onReplayTutorial: () -> Unit, onBack: () -> Unit) = Page(MorePage.Help, onBack) {
    val pages = rememberWebPages()
    GListCard {
        GListRow("Questions and answers", "Opens in your browser", icon = Lucide.CircleHelp, onClick = { pages.open("support") })
        GDivider()
        GListRow("Show me around", "Play the getting-started tour again", icon = Lucide.Sparkles, onClick = onReplayTutorial)
    }
    pages.missing?.let { NoBrowser(it) }
}

/** What almost nobody needs: another online address, and how hard the phone is working. */
@Composable
fun AdvancedPage(relayBaseUrl: String, onUpdateRelayBaseUrl: (String) -> Unit, cpu: String, memory: String, speed: String, connection: String, onBack: () -> Unit) = Page(MorePage.Advanced, onBack) {
    val c = GraphiteTheme.colors
    var addressInput by remember(relayBaseUrl) { mutableStateOf(relayBaseUrl) }
    GSectionHeader("Online address")
    Words("Where browsers reach your phone. Change it only if you run your own Enablit online.")
    GTextField(value = addressInput, onValueChange = { addressInput = it }, label = "Online address", showLabel = false, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
    GButton("Save address", { onUpdateRelayBaseUrl(addressInput.trim()) }, size = GButtonSize.Small, enabled = addressInput.isNotBlank() && addressInput != relayBaseUrl)
    GSectionHeader("Phone details")
    GCard {
        listOf("Processor" to cpu, "Memory" to memory, "Speed" to speed, "Connection" to connection).forEach { (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(label, style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.weight(1f))
                Text(value, style = GraphiteType.technical, color = c.text)
            }
        }
    }
}

/** Opens a page of the website; [missing] is the one that couldn't be opened, on a phone without a browser. */
internal class WebPages(private val start: (Intent) -> Unit) {
    var missing by mutableStateOf<String?>(null)
        private set
    fun open(page: String) {
        missing = null
        try { start(Intent(Intent.ACTION_VIEW, Uri.parse("https://enablit.pages.dev/$page/"))) } catch (_: ActivityNotFoundException) { missing = page }
    }
}

@Composable
internal fun rememberWebPages(): WebPages {
    val context = LocalContext.current
    return remember { WebPages(context::startActivity) }
}

@Composable
internal fun NoBrowser(page: String) =
    ProblemText("No browser found on this phone. The page is enablit.pages.dev/$page", AppProblem("No browser found", "NO_BROWSER"), Modifier.padding(vertical = 8.dp))
