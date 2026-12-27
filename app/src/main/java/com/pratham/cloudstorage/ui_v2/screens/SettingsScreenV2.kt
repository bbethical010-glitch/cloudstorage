package com.pratham.cloudstorage.ui_v2.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.pratham.cloudstorage.ui_v2.devices.NameThisPhone
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.BuildConfig
import com.pratham.cloudstorage.DeviceRow
import com.pratham.cloudstorage.ui_v2.theme.ThemeMode
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.BackgroundUse
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** The pages behind More. [label] names them in problem reports too. */
enum class MorePage(val label: String) {
    People("People"), KeepRunning("Keep it running"), Password("You and your password"), Appearance("Appearance"),
    Privacy("Privacy"), Help("Get help"), Report("Report a problem"), Advanced("Advanced"),
    /** Not in the list of More: opened from Home and from [KeepRunning]. */
    BackgroundUse("Keep your cloud on")
}

/** More: everything that is set once, one row each. What a row is about opens on its own page. */
@Composable
fun SettingsScreenV2(
    onOpen: (MorePage) -> Unit,
    onOpenDevices: () -> Unit,
    modifier: Modifier = Modifier,
    devices: List<DeviceRow> = emptyList(),
    owner: String? = null,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** What this phone is called for the people who may open it. */
    phoneName: String? = null,
    onNamePhone: (String) -> Unit = {},
) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    var naming by rememberSaveable { mutableStateOf(false) }
    if (naming) NameThisPhone(phoneName, onNamePhone) { naming = false }
    val toFix = rememberMayBePaused() || autoLaunchToDo(context) || BackgroundUse.toDo(context)
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("More", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.semantics { heading() })

        GListCard {
            val on = devices.filter { it.online == true }
            GListRow("Your other devices", when {
                devices.isEmpty() -> "Open the files on your laptop or another phone"
                on.size == 1 -> "${on.single().name} is on"
                on.isNotEmpty() -> "${on.size} are on"
                else -> devices.joinToString { it.name }
            }, icon = Lucide.Laptop, lineMax = 1, onClick = onOpenDevices)
            GDivider()
            GListRow("This phone's name", phoneName ?: "Give it one, so people know whose it is", icon = Lucide.Smartphone, lineMax = 1, onClick = { naming = true }, onClickLabel = "Name this phone")
        }

        GSectionHeader("Settings")
        Rows(onOpen, listOf(
            Entry(Lucide.BatteryCharging, MorePage.KeepRunning, if (toFix) "One setting to fix" else "Battery, notifications, speed"),
            Entry(Lucide.User, MorePage.Password, owner?.let { "Signed in as $it" } ?: "Forgot it, or want a new one"),
            Entry(Lucide.Sun, MorePage.Appearance, when (themeMode) { ThemeMode.SYSTEM -> "Same as the phone"; ThemeMode.LIGHT -> "Always light"; ThemeMode.DARK -> "Always dark" }),
            Entry(Lucide.ShieldCheck, MorePage.Privacy, "What Enablit shares, policy, terms"),
        ))

        GSectionHeader("Help")
        Rows(onOpen, listOf(
            Entry(Lucide.CircleHelp, MorePage.Help, "Questions, and the tour again"),
            Entry(Lucide.Bug, MorePage.Report, "Tell us what went wrong"),
            Entry(Lucide.Settings, MorePage.Advanced, "Online address and phone details"),
        ))

        val version = "Enablit ${BuildConfig.VERSION_NAME}"
        Text(version, style = EnablitTypographyV2.labelMedium, color = c.text2, modifier = Modifier.padding(bottom = 8.dp))
    }
}

private class Entry(val icon: ImageVector, val page: MorePage, val line: String)

@Composable
private fun Rows(onOpen: (MorePage) -> Unit, rows: List<Entry>) = GListCard {
    rows.forEachIndexed { index, row ->
        if (index > 0) GDivider()
        GListRow(row.page.label, row.line, icon = row.icon, onClick = { onOpen(row.page) })
    }
}
