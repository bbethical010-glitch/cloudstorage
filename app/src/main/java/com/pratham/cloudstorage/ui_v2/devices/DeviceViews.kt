package com.pratham.cloudstorage.ui_v2.devices

import androidx.compose.ui.platform.LocalConfiguration
import com.pratham.cloudstorage.ui_v2.screens.PasswordField
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.CanonicalStoragePath
import com.pratham.cloudstorage.DeviceRow
import com.pratham.cloudstorage.DeviceSignIn
import com.pratham.cloudstorage.Invitation
import com.pratham.cloudstorage.DeviceName
import com.pratham.cloudstorage.JoinLinkContract
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.OtherDevice
import com.pratham.cloudstorage.OtherDevicesActions
import com.pratham.cloudstorage.OtherDevicesState
import com.pratham.cloudstorage.nodeIdFromUserInput
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.QrCodeModalV2
import com.pratham.cloudstorage.ui_v2.components.graphite.GBottomSheet
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoice
import com.pratham.cloudstorage.ui_v2.components.graphite.GChoices
import com.pratham.cloudstorage.ui_v2.components.graphite.GListCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GListRow
import com.pratham.cloudstorage.ui_v2.components.graphite.GPageTitle
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GDivider
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GLift
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenu
import com.pratham.cloudstorage.ui_v2.components.graphite.GMenuItem
import com.pratham.cloudstorage.ui_v2.components.graphite.GSectionHeader
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextLink
import com.pratham.cloudstorage.ui_v2.components.graphite.hardShadow
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme

/** This phone, as it stands in the list of devices. */
data class ThisPhone(val storage: String, val on: Boolean, /** What its owner calls it. */ val name: String? = null)

internal val OtherDevice.Kind.icon: ImageVector get() = if (this == OtherDevice.Kind.PHONE) Lucide.Smartphone else Lucide.Laptop
private fun DeviceRow.line() = when { near -> listOfNotNull(storage, "On this Wi-Fi").joinToString(" · "); online == false -> "Not online"; online == true -> listOfNotNull(storage, "On").joinToString(" · "); unsure -> "Couldn't check"; else -> storage ?: "Checking…" }
/** For the dot: whoever is on this Wi-Fi is on. */
private val DeviceRow.on: Boolean? get() = if (near) true else online
private fun ThisPhone.line() = "${if (name != null) "This phone · " else ""}$storage · ${if (on) "On" else "Off"}"

/** Two lines: what it is, and how it is doing with a dot that says the same in colour. */
@Composable
private fun TwoLines(title: String, line: String, on: Boolean?, modifier: Modifier = Modifier, soft: Color = GraphiteTheme.colors.text2) {
    val c = GraphiteTheme.colors
    Column(modifier) {
        Text(title, style = EnablitTypographyV2.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (on != null) Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) c.success else c.text3))
            Text(line, style = EnablitTypographyV2.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Over another device's files: whose they are. Blue stands out, so nobody deletes on the wrong one. */
@Composable
fun DeviceBar(current: DeviceRow, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    Row(
        modifier.fillMaxWidth().clip(shape).background(c.tintBlue).border(GraphiteStroke.Emphasis, c.outline, shape)
            .clickable(role = Role.Button, onClickLabel = "Choose another device", onClick = onClick)
            .semantics(mergeDescendants = true) {}.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(current.kind.icon, contentDescription = null, tint = c.text, modifier = Modifier.size(24.dp))
        TwoLines(current.name, current.line(), current.on, Modifier.weight(1f), c.text)
        Icon(Lucide.ChevronDown, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp))
    }
}

/** The title of Files while it shows this phone's own drive. */
@Composable
fun PlaceTitle(drive: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    Column(modifier.clickable(role = Role.Button, onClickLabel = "Choose another device", onClick = onClick).semantics(mergeDescendants = true) { heading() }.heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("This phone", style = if (LocalConfiguration.current.screenWidthDp < 400) EnablitTypographyV2.headlineMedium else EnablitTypographyV2.headlineLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Lucide.ChevronDown, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp))
        }
        if (drive != null) Text(drive, style = EnablitTypographyV2.bodySmall, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** This phone and every other device, in one framed list. */
@Composable
private fun DeviceList(phone: ThisPhone, state: OtherDevicesState, actions: OtherDevicesActions, withPhone: Boolean, onChoose: (String?) -> Unit) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    var menuFor by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<DeviceRow?>(null) }
    var naming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<DeviceRow?>(null) }

    @Composable
    fun row(icon: ImageVector, tint: Color, name: String, line: String, on: Boolean?, open: Boolean, onClick: () -> Unit, more: (@Composable () -> Unit)?) =
        Row(Modifier.fillMaxWidth().background(c.surface), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Open its files", onClick = onClick)
                    .semantics(mergeDescendants = true) { if (open) stateDescription = "Open now" }
                    .heightIn(min = 68.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GIconTile(icon, tint, size = 44.dp)
                TwoLines(name, line, on, Modifier.weight(1f))
                if (open) Icon(Lucide.Check, contentDescription = null, tint = c.text, modifier = Modifier.size(20.dp))
            }
            more?.invoke()
        }

    Column(Modifier.fillMaxWidth().clip(shape).border(GraphiteStroke.Emphasis, c.outline, shape)) {
        if (withPhone) row(Lucide.Smartphone, c.tintMustard, phone.name ?: "This phone", phone.line(), phone.on, state.current == null, { onChoose(null) }) {
            GIconButton(Lucide.Pencil, "Name this phone", { naming = true })
        }
        state.devices.forEachIndexed { index, device ->
            if (index > 0 || withPhone) GDivider()
            row(device.kind.icon, c.tintBlue, device.name, device.line(), device.on, withPhone && state.current?.nodeId == device.nodeId, { onChoose(device.nodeId) }) {
                Box {
                    GIconButton(Lucide.EllipsisVertical, "Rename or remove ${device.name}", { menuFor = device.nodeId })
                    GMenu(menuFor == device.nodeId, { menuFor = null }, listOf(
                        GMenuItem("Rename", Lucide.Pencil, onClick = { renaming = device }),
                        GMenuItem("Remove from this phone", Lucide.Unplug, destructive = true, onClick = { removing = device })))
                }
            }
        }
    }

    if (naming) NameThisPhone(phone.name, actions::nameThis) { naming = false }
    renaming?.let { device ->
        var name by remember(device.nodeId) { mutableStateOf(device.name) }
        GDialog("Rename", "Only this phone calls it that. On ${device.name} itself, nothing changes.", "Rename", { actions.rename(device.nodeId, name); renaming = null }, { renaming = null }, icon = Lucide.Pencil, confirmEnabled = name.isNotBlank()) {
            GTextField(name, { name = it.take(40) }, "Name")
        }
    }
    removing?.let { device ->
        GDialog("Remove ${device.name}?", "This phone forgets it and signs out. Nothing is deleted on ${device.name}. You can add it again any time.",
            "Remove", { actions.remove(device.nodeId); removing = null }, { removing = null }, destructive = true, icon = Lucide.Unplug)
    }
}

/** What the people see who may open this phone's files. */
@Composable
internal fun NameThisPhone(now: String?, onName: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(now.orEmpty()) }
    GDialog("Name this phone", "People who open your files see this name.", "Save", { onName(name); onDismiss() }, onDismiss, icon = Lucide.Smartphone, confirmEnabled = DeviceName.clean(name) != null) {
        GTextField(name, { name = it.take(DeviceName.LIMIT) }, "Name, like “Maya's phone”")
    }
}

/** The devices as plain rows, for a place where they are only opened. */
@Composable
internal fun DeviceLines(devices: List<DeviceRow>, onOpen: (String) -> Unit) {
    val c = GraphiteTheme.colors
    devices.forEachIndexed { index, device ->
        if (index > 0) GDivider()
        GListRow(device.name, device.line(), leading = { GIconTile(device.kind.icon, c.tintBlue) }, dot = device.on?.let { if (it) c.success else c.text3 }, onClick = { onOpen(device.nodeId) }, onClickLabel = "Open its files")
    }
}

/** From the bar over the files: which device's files to see. */
@Composable
fun ChooseDeviceSheet(phone: ThisPhone, state: OtherDevicesState, actions: OtherDevicesActions, onAdd: () -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { actions.look() }
    GBottomSheet(onDismiss, "Choose a device") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DeviceList(phone, state, actions, withPhone = true) { actions.choose(it); onDismiss() }
            GButton("Connect to a device", { onDismiss(); onAdd() }, icon = Lucide.ScanQrCode, fullWidth = true)
            Text("Any phone or computer that has Enablit. Scan the code it shows, or paste an invitation or link.", style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
        }
    }
}

/** The ways to another device, one's own or someone else's: its code, or the invitation or link that was sent. */
@Composable
private fun ConnectWays(parse: (String) -> JoinLinkContract.Target?, onFound: (JoinLinkContract.Target, Invitation.Read?) -> Unit, onScan: () -> Unit) {
    val c = GraphiteTheme.colors
    var pasted by rememberSaveable { mutableStateOf("") }
    val invited = remember(pasted) { Invitation.read(pasted) }
    val target = parse(invited?.link ?: pasted)
    fun go(to: JoinLinkContract.Target, with: Invitation.Read?) { pasted = ""; onFound(to, with) }
    Text("If someone sent you an invitation, paste the whole message.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
    GTextField(pasted, { now ->
        // What is pasted in one go needs no further tap.
        val whole = now.length > pasted.length + 20; pasted = now.take(Invitation.MOST)
        if (whole) Invitation.read(now)?.let { read -> parse(read.link)?.let { go(it, read) } }
    }, "Invitation or link", leadingIcon = Lucide.Link,
        error = if (pasted.isNotBlank() && target == null) (if (nodeIdFromUserInput(invited?.link ?: pasted) != null) "That device uses a different online address than this phone." else "That doesn't look like an Enablit link yet.") else null,
        trailing = if (pasted.isNotEmpty()) ({ GIconButton(Lucide.X, "Clear", { pasted = "" }) }) else null)
    if (pasted.isNotBlank()) GButton("Continue", { target?.let { go(it, invited) } }, icon = Lucide.ArrowRight, enabled = target != null, fullWidth = true)
    Text("Is the other device next to you? Open Enablit on it, turn its cloud on and scan the code it shows.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
    GButton("Scan its code", onScan, style = GButtonStyle.Primary, icon = Lucide.ScanQrCode, fullWidth = true)
}

/** The same from Home. */
@Composable
fun ConnectSheet(parse: (String) -> JoinLinkContract.Target?, onFound: (JoinLinkContract.Target, Invitation.Read?) -> Unit, onScan: () -> Unit, onDismiss: () -> Unit) {
    GBottomSheet(onDismiss, "Connect to a device") {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Open the files of another phone or computer that has Enablit, yours or someone else's.", style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
            ConnectWays(parse, { to, with -> onDismiss(); onFound(to, with) }, { onDismiss(); onScan() })
        }
    }
}

/** On Home: the other devices, one tap from their files, and the way to one more. */
@Composable
internal fun DevicesOnHome(devices: List<DeviceRow>, onOpen: (String) -> Unit, onConnect: () -> Unit, onAll: () -> Unit, sameWifi: (@Composable () -> Unit)? = null) {
    val c = GraphiteTheme.colors
    GSectionHeader("Other devices", trailing = if (devices.size > ON_HOME) ({ GTextLink("See all", onAll) }) else null)
    GListCard {
        DeviceLines(devices.take(ON_HOME), onOpen)
        if (devices.isNotEmpty()) GDivider()
        GListRow("Connect to a device", if (devices.isEmpty()) "Open the files of another phone or computer" else "Yours, or someone else's", leading = { GIconTile(Lucide.Plus, c.tintBlue) }, onClick = onConnect)
        if (sameWifi != null) { GDivider(); sameWifi() }
    }
}
private const val ON_HOME = 3

/** More, then Your other devices: the devices this phone knows, adding one, and this phone's own code. */
@Composable
fun OtherDevicesScreen(
    phone: ThisPhone, state: OtherDevicesState, actions: OtherDevicesActions, shareCode: String,
    /** The cloud a pasted link or code leads to, or null. */
    parse: (String) -> JoinLinkContract.Target?,
    onFound: (JoinLinkContract.Target, Invitation.Read?) -> Unit, onChoose: (String) -> Unit, onScan: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier,
    onSameWifi: () -> Unit = {}
) {
    val c = GraphiteTheme.colors
    var showMyCode by remember { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    LaunchedEffect(state.devices.size) { actions.look() }
    Column(modifier.fillMaxSize().background(c.bg).statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GPageTitle("Your other devices", "Back", onBack)
        Text("Open the files on your laptop or another phone, right here.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        if (state.devices.isNotEmpty()) DeviceList(phone, state, actions, withPhone = false) { it?.let(onChoose) }
        if (state.devices.any { it.unsure && !it.near }) GErrorCard(GErrorLevel.Nudge, "Couldn't check which are on", "Look at this phone's internet. Devices on the same Wi-Fi still open.",
            AppProblem("Couldn't check which devices are on", "OTHER_DEVICE_ONLINE"), fixLabel = "Check again", onFix = actions::look)
        GListCard { SameWifiRow(state, onSameWifi) }
        GCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Connect to a device", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
                ConnectWays(parse, onFound, onScan)
            }
        }
        GListCard { GListRow("This phone's name", phone.name ?: "Give it one, so people know whose it is", leading = { GIconTile(Lucide.Smartphone, c.tintMustard) }, lineMax = 1, onClick = { naming = true }, onClickLabel = "Name this phone") }
        GButton("Show this phone's code", { showMyCode = true }, style = GButtonStyle.Tertiary, icon = Lucide.QrCode, fullWidth = true)
    }
    if (naming) NameThisPhone(phone.name, actions::nameThis) { naming = false }
    if (showMyCode) QrCodeModalV2(
        title = "This phone's code", subtitle = "Scan it from Enablit on another phone (More, then Your other devices) or with its camera.",
        qrContent = JoinLinkContract.qrPayload(shareCode), codeDisplay = shareCode, onDismiss = { showMyCode = false }
    )
}

/** The device was found; its own username and password open it. The password is only kept while this page is open. */
@Composable
fun DeviceSignInScreen(page: DeviceSignIn, onSignIn: (username: String, password: String, name: String) -> Unit, onOpenInBrowser: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = GraphiteTheme.colors
    var username by rememberSaveable(page.nodeId) { mutableStateOf(page.username) }
    var password by remember(page.nodeId) { mutableStateOf("") }
    var name by rememberSaveable(page.nodeId) { mutableStateOf(page.name) }
    val what = when (page.kind) { OtherDevice.Kind.COMPUTER -> "computer"; OtherDevice.Kind.PHONE -> "phone"; OtherDevice.Kind.UNKNOWN -> "device" }
    val ready = username.isNotBlank() && password.isNotEmpty() && !page.working
    val go = { if (ready) onSignIn(username, password, name) }
    BackHandler(onBack = onBack)
    Column(
        // Takes every touch, so nothing behind it can be pressed.
        modifier.fillMaxSize().background(c.bg).pointerInput(Unit) {}
            .statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GPageTitle(if (page.code != null) "Connect to ${page.name}" else "Sign in", "Back", onBack)
        val shape = RoundedCornerShape(GraphiteRadius.Card)
        Row(Modifier.fillMaxWidth().hardShadow(c.hardShadow, GLift.Card, GraphiteRadius.Card).clip(shape).background(c.tintBlue).border(GraphiteStroke.Emphasis, c.outline, shape)
            .semantics(mergeDescendants = true) {}.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GIconTile(page.kind.icon, c.surface, size = 44.dp)
            TwoLines(if (page.known) page.name else if (page.code != null) "Found on this Wi-Fi" else "Found a $what", when (page.online) { true -> "Its cloud is on"; false -> "Its cloud is off"; null -> if (page.problem == null) "Looking for its cloud…" else "Couldn't ask it" }, page.online, Modifier.weight(1f), c.text)
        }
        if (page.code != null) GCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Is this the code on the other device?", style = EnablitTypographyV2.titleMedium, color = c.text, modifier = Modifier.semantics { heading() })
                CodeBox(page.code)
                Text("It's on its Same Wi-Fi page. If it's different, don't sign in.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
            }
        }
        Text(if (page.from != null && page.username.isNotEmpty()) "Type the password ${page.from} told you." else "Use the username and password for that $what, not the ones for this phone.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        page.problem?.let { GErrorCard(GErrorLevel.Nudge, it.title, it.why, AppProblem(it.title, it.code)) }
        if (page.problem == null && page.online == false) Text("Open Enablit on it and turn its cloud on, then sign in.", style = EnablitTypographyV2.bodyMedium, color = c.text)
        GTextField(username, { username = it.take(128) }, "Username", enabled = !page.working,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrect = false, imeAction = ImeAction.Next))
        PasswordField(password, { password = it }, "Password", !page.working)
        GTextField(name, { name = it.take(40) }, "What should this phone call it?", enabled = !page.working,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }))
        GButton(if (page.working) "Signing in…" else if (page.code != null) "Yes, sign in" else "Sign in", { go() }, style = GButtonStyle.Primary, enabled = ready, loading = page.working, fullWidth = true, modifier = Modifier.padding(top = 6.dp))
        // A browser would go the way over the internet.
        if (page.code != null) Text("No sign-in there yet? Its owner taps Invite someone.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        else GButton("Open it in the browser instead", onOpenInBrowser, style = GButtonStyle.Tertiary, icon = Lucide.ExternalLink, fullWidth = true)
    }
}

/** What can be done with one item on another device. */
@Composable
fun DeviceItemSheet(document: NativeDocument, device: DeviceRow, onDismiss: () -> Unit, onOpen: () -> Unit, onSave: () -> Unit, onRename: () -> Unit, onMove: () -> Unit, onDelete: () -> Unit) {
    val choices = buildList {
        if (!document.directory && device.may("DOWNLOAD")) add(GChoice(Lucide.Download, "Save to this phone", act = onSave))
        add(GChoice(Lucide.Eye, "Open", act = onOpen))
        if (device.may("RENAME")) { add(GChoice(Lucide.Pencil, "Rename", act = onRename)); add(GChoice(Lucide.FolderInput, "Move to another folder", act = onMove)) }
        if (device.may("DELETE")) add(GChoice(Lucide.Trash2, "Move to the Bin", danger = true, act = onDelete))
    }
    GBottomSheet(onDismiss, document.name) {
        Text(if (document.directory) "Folder · On ${device.name}" else "${transferBytes(document.size ?: 0)} · On ${device.name}", style = EnablitTypographyV2.bodyMedium, color = GraphiteTheme.colors.text2)
        GChoices(choices, onDismiss, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
    }
}

/** Where to move [document], one folder at a time, starting in the folder it is in. [top] names the first folder. */
@Composable
fun MoveSheet(document: NativeDocument, from: CanonicalStoragePath, top: String, folders: suspend (CanonicalStoragePath) -> Result<List<NativeFileEntry>>, onMove: (CanonicalStoragePath) -> Unit, onDismiss: () -> Unit) {
    val c = GraphiteTheme.colors
    val shape = RoundedCornerShape(GraphiteRadius.Card)
    var path by remember { mutableStateOf(from) }
    var shown by remember { mutableStateOf<Result<List<NativeFileEntry>>?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(path, tries) { shown = null; shown = folders(path) }
    GBottomSheet(onDismiss, "Move “${document.name}”") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (path.segments.isNotEmpty()) GIconButton(Lucide.ArrowLeft, "Go up a folder", { path = CanonicalStoragePath.parse(path.segments.dropLast(1).joinToString("/")) })
            Text(path.segments.lastOrNull() ?: top, style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() })
        }
        Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 160.dp).clip(shape).background(c.surface).border(GraphiteStroke.Emphasis, c.outline, shape), contentAlignment = Alignment.Center) {
            val now = shown
            val inside = now?.getOrNull()?.filterNot { document.directory && it.document.id == document.id } // Not into itself.
            when {
                now == null -> CircularProgressIndicator(Modifier.padding(24.dp).size(28.dp).semantics { contentDescription = "Reading the folder" }, color = c.text)
                inside == null -> Column(Modifier.padding(12.dp)) {
                    GErrorCard(GErrorLevel.Nudge, "Can't show this folder", now.exceptionOrNull()?.message ?: "Try again.", AppProblem("Can't show this folder", "MOVE_FOLDERS"), fixLabel = "Try again", onFix = { tries++ })
                }
                inside.isEmpty() -> Text("No folders in here", style = EnablitTypographyV2.bodyMedium, color = c.text2, modifier = Modifier.padding(24.dp))
                else -> LazyColumn(Modifier.fillMaxWidth().align(Alignment.TopStart)) {
                    items(inside, key = { it.document.id }) { folder ->
                        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open folder") { path = folder.path }.heightIn(min = 52.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Lucide.Folder, contentDescription = null, tint = c.text, modifier = Modifier.size(22.dp))
                            Text(folder.document.name, style = EnablitTypographyV2.titleSmall, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text2, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
        GButton(if (path == from) "It's already here" else "Move here", { onDismiss(); onMove(path) }, style = GButtonStyle.Primary, enabled = path != from && shown?.isSuccess == true, fullWidth = true)
        Spacer(Modifier.size(0.dp))
    }
}
