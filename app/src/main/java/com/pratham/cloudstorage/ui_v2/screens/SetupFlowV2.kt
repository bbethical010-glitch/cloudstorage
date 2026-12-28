package com.pratham.cloudstorage.ui_v2.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import com.pratham.cloudstorage.AuditAction
import com.pratham.cloudstorage.AuditEvent
import com.pratham.cloudstorage.AutoLaunchGuidance
import com.pratham.cloudstorage.BackgroundAccess
import com.pratham.cloudstorage.BackgroundUse
import com.pratham.cloudstorage.HostReachability
import com.pratham.cloudstorage.NodeSecurity
import com.pratham.cloudstorage.nodeAuthStore
import com.pratham.cloudstorage.storageFolderLabel
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonSize
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconTile
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherElement
import com.pratham.cloudstorage.ui_v2.components.weather.WeatherState
import com.pratham.cloudstorage.ui_v2.components.weather.rememberDeviceOnline
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteRadius
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.GraphiteType

/** The setup steps from the approved flow (docs/design/redesign/v2/flow.html). */
enum class SetupStep { Welcome, HowItWorks, Age, Parent, Folder, Account, Awake, TurnOn, Laptop }

/** Same rules as the old sheet: a name of 1–64 characters with no control characters. */
internal fun setupNameError(name: String): String? {
    val trimmed = name.trim()
    return when {
        trimmed.length > 64 -> "Keep it to 64 characters or fewer."
        trimmed.any { it.isISOControl() } -> "Use letters, numbers and normal symbols."
        else -> null
    }
}

internal fun setupNameValid(name: String) = name.trim().length in 1..64 && setupNameError(name) == null
internal const val SETUP_MIN_PASSWORD = 8

/**
 * Setup (G3d). Replaces the "complete setup" dialog with the approved steps: welcome → who it is for (and, for someone
 * under 18, their parent or guardian) → folder → name and password → keep it awake → turn it on → open it on your laptop. Same rules and the same callbacks as before
 * (onSelectFolder, onSetPassword(username, password), onComplete); it also turns the cloud on and watches for the
 * first browser sign-in, using what the app already has.
 *
 * [basicsOnly]: the folder or account went missing after setup; ask only for what is missing, then finish.
 */
@Composable
fun SetupFlowV2(
    folderUri: Uri?,
    hasPasswordSet: Boolean,
    onSelectFolder: () -> Unit,
    onSetPassword: (username: String, pass: String) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    basicsOnly: Boolean = false,
    isNodeRunning: Boolean = false,
    isNodeStarting: Boolean = false,
    reachability: HostReachability = HostReachability.OFFLINE,
    consoleUrl: String? = null,
    recentEvents: List<AuditEvent> = emptyList(),
    onToggleNode: () -> Unit = {},
    onCopyLink: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    /** Who the cloud is for. While that is open, nothing after it can be reached. */
    age: AgeAnswers = AgeAnswers.ANSWERED,
    /** Review shots and tests only: open at a given step. */
    initialStep: SetupStep? = null,
) {
    val c = GraphiteTheme.colors
    var step by rememberSaveable {
        mutableStateOf(
            initialStep ?: when {
                !basicsOnly -> SetupStep.Welcome
                folderUri == null -> SetupStep.Folder
                else -> SetupStep.Account
            }
        )
    }
    var typedName by rememberSaveable { mutableStateOf("") }
    var accountSubmitted by rememberSaveable { mutableStateOf(false) }
    var showBackgroundUse by rememberSaveable { mutableStateOf(false) }

    // The account step moves on only once the account really exists (a failure shows the error card instead).
    LaunchedEffect(hasPasswordSet, accountSubmitted) {
        if (step == SetupStep.Account && accountSubmitted && hasPasswordSet) {
            accountSubmitted = false
            if (basicsOnly) onComplete() else step = SetupStep.Awake
        }
    }

    BackHandler(enabled = step.previous(basicsOnly, folderUri) != null) {
        step.previous(basicsOnly, folderUri)?.let { step = it }
    }

    val begin = { step = if (age.open) SetupStep.Age else SetupStep.Folder }

    if (showBackgroundUse) {
        val close = { showBackgroundUse = false }
        Box(modifier.fillMaxSize().background(c.bg).navigationBarsPadding()) { BackgroundUsePage(onDone = close, onBack = close) }
        return
    }

    Column(
        modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StepDots(step)
        when (step) {
            SetupStep.Welcome -> Welcome(onStart = begin, onHow = { step = SetupStep.HowItWorks })
            SetupStep.HowItWorks -> HowItWorks(onNext = begin)
            SetupStep.Age -> AgeStep(age, onAdult = { step = SetupStep.Folder }, onUnder18 = { step = SetupStep.Parent })
            SetupStep.Parent -> ParentStep(age, onBack = { step = SetupStep.Age }, onNext = { step = SetupStep.Folder })
            SetupStep.Folder -> FolderStep(
                folderUri = folderUri,
                onSelectFolder = onSelectFolder,
                onNext = { step = SetupStep.Account }
            )
            SetupStep.Account -> AccountStep(
                hasPasswordSet = hasPasswordSet,
                onSubmit = { name, password ->
                    typedName = name.trim()
                    accountSubmitted = true
                    onSetPassword(name.trim(), password)
                },
                onNext = { if (basicsOnly) onComplete() else step = SetupStep.Awake }
            )
            SetupStep.Awake -> AwakeStep(onOpenNotificationSettings = onOpenNotificationSettings, onBackgroundUse = { showBackgroundUse = true }, onNext = { step = SetupStep.TurnOn })
            SetupStep.TurnOn -> TurnOnStep(
                isNodeRunning = isNodeRunning,
                isNodeStarting = isNodeStarting,
                reachability = reachability,
                onToggleNode = onToggleNode,
                onNext = { step = SetupStep.Laptop }
            )
            SetupStep.Laptop -> LaptopStep(
                consoleUrl = consoleUrl,
                username = typedName.ifBlank { null },
                recentEvents = recentEvents,
                onCopyLink = onCopyLink,
                onDone = onComplete
            )
        }
    }
}

private fun SetupStep.previous(basicsOnly: Boolean, folderUri: Uri?): SetupStep? = when (this) {
    SetupStep.Welcome -> null
    SetupStep.HowItWorks -> SetupStep.Welcome
    SetupStep.Age -> SetupStep.Welcome
    SetupStep.Parent -> SetupStep.Age
    SetupStep.Folder -> if (basicsOnly) null else SetupStep.Welcome
    SetupStep.Account -> if (basicsOnly && folderUri != null) null else SetupStep.Folder
    // The account exists once past this point; going back to it would ask again for nothing.
    SetupStep.Awake -> null
    SetupStep.TurnOn -> SetupStep.Awake
    SetupStep.Laptop -> null
}

/** "Step 2 of 7": the real steps; "how it works" is not counted, and the parent's part belongs to the question before it. */
@Composable
private fun StepDots(step: SetupStep) {
    val c = GraphiteTheme.colors
    val counted = listOf(SetupStep.Age, SetupStep.Folder, SetupStep.Account, SetupStep.Awake, SetupStep.TurnOn, SetupStep.Laptop)
    val index = counted.indexOf(if (step == SetupStep.Parent) SetupStep.Age else step)
    if (index < 0) { Spacer(Modifier.height(8.dp)); return }
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = "Step ${index + 2} of 7" },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        repeat(7) { i ->
            val done = i <= index + 1
            Box(Modifier.size(width = if (i == index + 1) 20.dp else 8.dp, height = 8.dp).clip(CircleShape).background(if (done) c.primary else c.borderStrong))
        }
    }
}

@Composable
private fun ColumnScope.Heading(title: String, line: String) {
    val c = GraphiteTheme.colors
    Text(title, style = EnablitTypographyV2.headlineMedium, color = c.text, modifier = Modifier.semantics { heading() })
    Text(line, style = EnablitTypographyV2.bodyLarge, color = c.text2)
}

@Composable
private fun ColumnScope.Welcome(onStart: () -> Unit, onHow: () -> Unit) {
    val c = GraphiteTheme.colors
    Spacer(Modifier.height(24.dp))
    WeatherElement(WeatherState.Starting, size = 184.dp, modifier = Modifier.align(Alignment.CenterHorizontally), contentDescription = null)
    Text("Hi! Let's put your drive online.", style = EnablitTypographyV2.headlineLarge, color = c.text, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { heading() })
    Text("Plug an SSD, hard drive, pen drive or SD card into this phone, wherever you are. While Enablit is on, you and the people you invite can open it from anywhere.", style = EnablitTypographyV2.bodyLarge,
        color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    GButton("Let's go", onStart, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, fullWidth = true)
    GButton("How does it work?", onHow, style = GButtonStyle.Tertiary, fullWidth = true)
    Text("Takes about 2 minutes", style = EnablitTypographyV2.labelMedium, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ColumnScope.HowItWorks(onNext: () -> Unit) {
    Heading("How Enablit works", "Three things, and that's really all.")
    ExplainRow(Lucide.HardDrive, "Your files stay on your drive", "The drive plugged into this phone, or its own storage. Enablit doesn't keep a copy anywhere else.")
    ExplainRow(Lucide.Link, "You get a private link", "Only someone with your password can open it.")
    ExplainRow(Lucide.Monitor, "Open it anywhere", "Take the phone and the drive with you. Your link works while the drive is plugged in, Enablit is on and there is internet.")
    Spacer(Modifier.height(8.dp))
    GButton("Got it, let's set up", onNext, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, fullWidth = true)
}

@Composable
private fun ExplainRow(icon: ImageVector, title: String, line: String) {
    val c = GraphiteTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GIconTile(icon, c.tintMustard)
        Column(Modifier.weight(1f)) {
            Text(title, style = EnablitTypographyV2.titleSmall, color = c.text)
            Text(line, style = EnablitTypographyV2.bodyMedium, color = c.text2)
        }
    }
}

@Composable
private fun ColumnScope.FolderStep(folderUri: Uri?, onSelectFolder: () -> Unit, onNext: () -> Unit) {
    val c = GraphiteTheme.colors
    if (folderUri == null) {
        Heading("Where should your files live?", "Pick your drive, or a folder on it. Plug it in first; you can also use this phone's own storage. This is what you'll see from your laptop.")
        GCard(onClick = onSelectFolder, onClickLabel = "choose a folder") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Lucide.FolderOpen, contentDescription = null, tint = c.text2)
                Column(Modifier.weight(1f)) {
                    Text("Choose a folder", style = EnablitTypographyV2.titleSmall, color = c.text)
                    Text("Tip: make a new one called “Enablit”", style = EnablitTypographyV2.bodySmall, color = c.text2)
                }
                Icon(Lucide.ChevronRight, contentDescription = null, tint = c.text2)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Lucide.ShieldCheck, contentDescription = null, tint = c.text2, modifier = Modifier.size(18.dp))
            Text("Enablit can only see the folder you pick. Nothing else on your phone.", style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
        Spacer(Modifier.height(8.dp))
        GButton("Choose a folder", onSelectFolder, style = GButtonStyle.Primary, icon = Lucide.FolderOpen, fullWidth = true)
    } else {
        Heading("Nice. That's your folder.", "You can change it later from Home.")
        GCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Lucide.Folder, contentDescription = null, tint = c.text2)
                Column(Modifier.weight(1f)) {
                    Text(storageFolderLabel(folderUri.lastPathSegment), style = EnablitTypographyV2.titleSmall, color = c.text)
                    Text("Ready", style = EnablitTypographyV2.bodySmall, color = c.text2)
                }
                Icon(Lucide.CircleCheck, contentDescription = "Folder ready", tint = c.success)
            }
        }
        Spacer(Modifier.height(8.dp))
        GButton("Next", onNext, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, fullWidth = true)
        GButton("Pick a different folder", onSelectFolder, style = GButtonStyle.Tertiary, fullWidth = true)
    }
}

@Composable
private fun ColumnScope.AccountStep(hasPasswordSet: Boolean, onSubmit: (String, String) -> Unit, onNext: () -> Unit) {
    val c = GraphiteTheme.colors
    if (hasPasswordSet) {
        Heading("Your name and password are set", "Use them to open your files on your laptop.")
        Spacer(Modifier.height(8.dp))
        GButton("Next", onNext, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, fullWidth = true)
        return
    }
    var name by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val nameError = setupNameError(name)
    val passwordOk = password.length >= SETUP_MIN_PASSWORD
    val match = again.isNotEmpty() && again == password
    val canSubmit = setupNameValid(name) && passwordOk && match
    Heading("Choose a name and password", "You'll type these on your laptop to open your files.")
    GTextField(
        value = name,
        onValueChange = { name = it },
        label = "Your name",
        error = nameError,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
    )
    val toggle: @Composable () -> Unit = {
        GIconButton(if (visible) Lucide.EyeOff else Lucide.Eye, if (visible) "Hide password" else "Show password", { visible = !visible })
    }
    GTextField(
        value = password,
        onValueChange = { password = it },
        label = "Password",
        helper = if (passwordOk) "Good. At least 8 characters." else "At least 8 characters.",
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        trailing = toggle
    )
    GTextField(
        value = again,
        onValueChange = { again = it },
        label = "Type it again",
        helper = if (match) "They match." else null,
        error = if (again.isNotEmpty() && again.length >= password.length && again != password) "These don't match yet." else null,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    )
    Text("Forget it later? You can set a new one on this phone.", style = EnablitTypographyV2.bodySmall, color = c.text2)
    Spacer(Modifier.height(8.dp))
    GButton("Next", { onSubmit(name, password) }, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, enabled = canSubmit, fullWidth = true)
}

/** Re-reads a setting each time the person comes back from Android's settings. */
@Composable
private fun rememberOnResume(read: (Context) -> Boolean): Boolean {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val value = remember { mutableStateOf(read(context)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) value.value = read(context) }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return value.value
}

@Composable
private fun ColumnScope.AwakeStep(onOpenNotificationSettings: () -> Unit, onBackgroundUse: () -> Unit, onNext: () -> Unit) {
    val context = LocalContext.current
    val notificationsOn = rememberOnResume { NotificationManagerCompat.from(it).areNotificationsEnabled() }
    val batteryOk = rememberOnResume { BackgroundAccess.isExempt(it) }
    val family = remember { AutoLaunchGuidance.currentFamily() }
    Heading("Help your phone keep Enablit awake", "Phones pause apps to save battery. These keep your cloud on when the screen is off.")
    AwakeRow(Lucide.Bell, "Show when it's on", if (notificationsOn) "Notifications · allowed" else "Notifications · off", notificationsOn, "Allow", onOpenNotificationSettings)
    AwakeRow(Lucide.BatteryCharging, "Don't pause Enablit", if (batteryOk) "Battery · unrestricted" else "Battery → set to “Unrestricted”", batteryOk, "Open") {
        BackgroundAccess.openSettings(context)
    }
    if (family != null) {
        AwakeRow(Lucide.RotateCcw, "Let it auto-launch", AutoLaunchGuidance.steps(family), false, "Show me") {
            AutoLaunchGuidance.openSettings(context)
        }
    }
    if (BackgroundUse.onThisPhone()) {
        val made = !BackgroundUse.toDo(context)
        AwakeRow(Lucide.Moon, "Don't turn it off", if (made) "Background use · you said it's set" else "Background use · not set yet", made, "Show me", onBackgroundUse)
    }
    Spacer(Modifier.height(8.dp))
    GButton("Next", onNext, style = GButtonStyle.Primary, icon = Lucide.ArrowRight, fullWidth = true)
    GButton("I'll do this later", onNext, style = GButtonStyle.Tertiary, fullWidth = true)
}

@Composable
private fun AwakeRow(icon: ImageVector, title: String, line: String, done: Boolean, action: String, onAction: () -> Unit) {
    val c = GraphiteTheme.colors
    GCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = c.text2)
            Column(Modifier.weight(1f)) {
                Text(title, style = EnablitTypographyV2.titleSmall, color = c.text)
                Text(line, style = EnablitTypographyV2.bodySmall, color = c.text2)
            }
            if (done) Icon(Lucide.CircleCheck, contentDescription = "Done", tint = c.success)
            else GButton(action, onAction, size = GButtonSize.Small)
        }
    }
}

@Composable
private fun ColumnScope.TurnOnStep(
    isNodeRunning: Boolean,
    isNodeStarting: Boolean,
    reachability: HostReachability,
    onToggleNode: () -> Unit,
    onNext: () -> Unit,
) {
    val c = GraphiteTheme.colors
    val reachable = reachability == HostReachability.REACHABLE
    LaunchedEffect(reachable, isNodeRunning) { if (reachable && isNodeRunning) onNext() }
    if (!isNodeRunning && !isNodeStarting) {
        Heading("All set. Ready when you are.", "Tap the weather to turn on your cloud.")
        Spacer(Modifier.height(8.dp))
        WeatherElement(
            WeatherState.Off,
            size = 200.dp,
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "turn your cloud on", onClick = onToggleNode)
        )
        Spacer(Modifier.height(8.dp))
        GButton("Turn on my cloud", onToggleNode, style = GButtonStyle.Primary, icon = Lucide.Power, fullWidth = true)
        return
    }
    // "Waking up…": three steps that match what really happens.
    // Three steps that each match a real signal: the cloud is running (folder opened), the phone has internet,
    // and Enablit online can reach it (your link works). "Reconnecting" is not counted as connected.
    val deviceOnline = rememberDeviceOnline()
    val opened = isNodeRunning
    val online = isNodeRunning && deviceOnline
    Text("Waking up…", style = EnablitTypographyV2.headlineMedium, color = c.text, modifier = Modifier.semantics { heading() })
    WeatherElement(WeatherState.Starting, size = 160.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ProgressRow("Opening your folder", done = opened, active = !opened)
        ProgressRow("Connecting to the internet", done = online, active = opened && !online)
        ProgressRow("Getting your link", done = reachable, active = online && !reachable)
    }
    Text("The first time can take up to a minute while Enablit online wakes up.", style = EnablitTypographyV2.bodySmall, color = c.text2)
    if (isNodeRunning && reachability != HostReachability.CONNECTING && !reachable) {
        rememberConnectionIssue(true)?.let { RelayIssueCardV2(it) }
    }
    if (isNodeRunning) GButton("Go on without waiting", onNext, style = GButtonStyle.Tertiary, fullWidth = true)
}

@Composable
private fun ProgressRow(label: String, done: Boolean, active: Boolean) {
    val c = GraphiteTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                done -> Icon(Lucide.CircleCheck, contentDescription = null, tint = c.success)
                active -> CircularProgressIndicator(Modifier.size(18.dp), color = c.primary, trackColor = c.surface2, strokeWidth = 2.dp)
                else -> Box(Modifier.size(10.dp).clip(CircleShape).background(c.borderStrong))
            }
        }
        Text(
            label + if (done) " · done" else "",
            style = EnablitTypographyV2.bodyMedium,
            color = if (done || active) c.text else c.text2
        )
    }
}

@Composable
private fun ColumnScope.LaptopStep(
    consoleUrl: String?,
    username: String?,
    recentEvents: List<AuditEvent>,
    onCopyLink: () -> Unit,
    onDone: () -> Unit,
) {
    val c = GraphiteTheme.colors
    val context = LocalContext.current
    // Only a sign-in after this screen appeared counts (tour mission 2 uses the same event).
    val shownAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val signedIn = recentEvents.any { it.action == AuditAction.LOGIN_SUCCESS && it.timestamp >= shownAt }
    val name = username ?: remember {
        NodeSecurity.getStoredUsername(context.nodeAuthStore())
    }
    WeatherElement(WeatherState.On, size = 140.dp, modifier = Modifier.align(Alignment.CenterHorizontally))
    if (signedIn) {
        Text("Your laptop is in!", style = EnablitTypographyV2.headlineMedium, color = c.text, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading(); liveRegion = LiveRegionMode.Polite })
        Text("Anything you add there goes straight to your drive.", style = EnablitTypographyV2.bodyLarge, color = c.text2,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        GButton("Done", onDone, style = GButtonStyle.Primary, icon = Lucide.Check, fullWidth = true)
        return
    }
    Text("Your cloud is on!", style = EnablitTypographyV2.headlineMedium, color = c.text, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { heading() })
    Text("Last step: open it on your laptop.", style = EnablitTypographyV2.bodyLarge, color = c.text2, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    GCard {
        Text("On your laptop, go to", style = EnablitTypographyV2.bodySmall, color = c.text2)
        Spacer(Modifier.height(6.dp))
        Text(
            consoleUrl ?: "Your link appears once your cloud is online.",
            style = if (consoleUrl != null) GraphiteType.technical else EnablitTypographyV2.bodyMedium,
            color = c.text,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(GraphiteRadius.Input)).background(c.surface2).padding(12.dp)
        )
        if (name != null) {
            Spacer(Modifier.height(6.dp))
            Text("and sign in as $name", style = EnablitTypographyV2.bodySmall, color = c.text2)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton("Copy link", onCopyLink, Modifier.weight(1f), size = GButtonSize.Small, icon = Lucide.Copy, enabled = consoleUrl != null)
            GButton(
                "Send to myself",
                {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, consoleUrl)
                    try { context.startActivity(Intent.createChooser(send, "Send your link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    catch (_: ActivityNotFoundException) { onCopyLink() }
                },
                Modifier.weight(1f),
                size = GButtonSize.Small,
                icon = Lucide.Share2,
                enabled = consoleUrl != null
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(16.dp), color = c.primary, trackColor = c.surface2, strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text("Waiting for your laptop…", style = EnablitTypographyV2.bodyMedium, color = c.text2)
    }
    GButton("I'll do it later", onDone, style = GButtonStyle.Tertiary, fullWidth = true)
}
