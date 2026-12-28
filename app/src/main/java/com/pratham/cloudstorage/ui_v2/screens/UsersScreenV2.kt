package com.pratham.cloudstorage.ui_v2.screens

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ProfileManager
import com.pratham.cloudstorage.SecurityProfile
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GDialog
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorCard
import com.pratham.cloudstorage.ui_v2.components.graphite.GErrorLevel
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GProgressBar
import com.pratham.cloudstorage.ui_v2.components.graphite.GProgressTone
import com.pratham.cloudstorage.ui_v2.components.graphite.GSegmented
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatus
import com.pratham.cloudstorage.ui_v2.components.graphite.GStatusBadge
import com.pratham.cloudstorage.ui_v2.components.graphite.GTextField
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What each role can do, in plain words (VaultRole's own descriptions stay as they are for the API). */
internal fun VaultRole.plainDescription(): String = when (this) {
    VaultRole.Viewer -> "Can look at and download files."
    VaultRole.Editor -> "Can look at, download and add files, and make folders. Can't rename or delete."
    VaultRole.Manager -> "Can also rename, move and delete files, and manage share links. Can't manage people or settings."
    VaultRole.Owner -> "Everything, including people and settings."
}

private val assignableRoles = listOf(VaultRole.Viewer, VaultRole.Editor, VaultRole.Manager)

/**
 * People (G3f). Phone-only: no browser session can open this. Same ProfileManager calls as before
 * (list, create, update, delete under the owner's generation); only the look and the words changed.
 */
@Composable
fun UsersScreenV2(manager: ProfileManager, consoleUrl: String?, onBack: () -> Unit) {
    val c = GraphiteTheme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var generation by remember { mutableStateOf<String?>(null) }
    var profiles by remember { mutableStateOf<List<SecurityProfile>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<PeopleError?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SecurityProfile?>(null) }
    var deleting by remember { mutableStateOf<SecurityProfile?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    BackHandler { onBack() }
    LaunchedEffect(manager, reload) {
        busy = true
        error = null
        try {
            val result = withContext(Dispatchers.IO) {
                val owner = manager.ownerGeneration()
                owner to manager.locally(owner) { listProfiles() }
            }
            generation = result.first
            profiles = result.second
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DebugEventLogger.failure("PEOPLE_LOAD", failure)
            generation = null
            profiles = emptyList()
            error = PeopleError("Couldn't load the people list. Finish setting up your own name and password, then try again.",
                AppProblem("Couldn't load the people list", "PEOPLE_LOAD ${failure.javaClass.simpleName}"))
        } finally { busy = false }
    }

    fun mutate(action: ProfileManager.() -> Unit) {
        val owner = generation ?: return
        if (busy) return
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                profiles = withContext(Dispatchers.IO) {
                    manager.locally(owner) { action(); listProfiles() }
                }
                editorOpen = false
                editing = null
                deleting = null
                message = "Saved. Anyone you changed or removed has to sign in again."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DebugEventLogger.failure("PEOPLE_SAVE", failure)
                error = PeopleError(
                    if (failure is IllegalArgumentException) failure.message ?: "Check the username, password and role."
                    else "Couldn't save. Leave this screen and come back to load the latest list, then try again.",
                    AppProblem("Couldn't save the people list", "PEOPLE_SAVE ${failure.javaClass.simpleName}"))
            } finally { busy = false }
        }
    }

    Column(
        Modifier.fillMaxSize().background(c.bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GIconButton(Lucide.ArrowLeft, "Back", onBack, tint = c.text)
            Text("People", style = EnablitTypographyV2.headlineLarge, color = c.text, modifier = Modifier.weight(1f).semantics { heading() })
        }
        Text(
            "Give each person their own username and password. They open your link and sign in, no invite needed.",
            style = EnablitTypographyV2.bodyMedium,
            color = c.text2
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton(
                "Add someone",
                { editing = null; editorOpen = true; error = null },
                style = GButtonStyle.Primary,
                icon = Lucide.Plus,
                enabled = !busy && generation != null
            )
            GButton(
                "Copy link",
                {
                    consoleUrl?.let {
                        clipboard.setText(AnnotatedString(it))
                        message = "Link copied. Tell each person their username and password separately."
                    }
                },
                icon = Lucide.Copy,
                enabled = consoleUrl != null
            )
        }
        if (busy) GProgressBar(null, GProgressTone.Pending)
        error?.let {
            GErrorCard(
                level = GErrorLevel.Nudge,
                title = "That didn't work",
                why = it.text,
                problem = it.problem,
                fixLabel = if (generation == null && !busy) "Try again" else null,
                onFix = if (generation == null && !busy) ({ reload++ }) else null
            )
        }
        message?.let {
            Text(it, style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (!busy && generation != null && profiles.none { !it.isOwner }) {
            Text("No one else yet. Tap Add someone to give a person their own sign-in.", style = EnablitTypographyV2.bodyMedium, color = c.text2)
        }
        profiles.forEach { profile ->
            val role = VaultRole.fromName(profile.role)
            GCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (profile.isOwner) Lucide.ShieldCheck else Lucide.User, contentDescription = null, tint = c.text2)
                    Column(Modifier.weight(1f)) {
                        Text(profile.displayName, style = EnablitTypographyV2.titleSmall, color = c.text)
                        Text(
                            if (profile.canLogin) "Signs in as ${profile.displayName}" else "Joined with an invite · no password",
                            style = EnablitTypographyV2.bodySmall,
                            color = c.text2
                        )
                    }
                    GStatusBadge(GStatus.Neutral, label = if (profile.isOwner) "You" else role.displayName, showIcon = false)
                }
                if (!profile.isOwner) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GIconButton(Lucide.Pencil, "Edit ${profile.displayName}", { editing = profile; editorOpen = true; error = null }, enabled = !busy)
                        GIconButton(Lucide.Trash2, "Remove ${profile.displayName}", { deleting = profile; error = null }, enabled = !busy)
                    }
                }
            }
        }
        GCard {
            Text("What each role can do", style = EnablitTypographyV2.titleSmall, color = c.text, modifier = Modifier.semantics { heading() })
            assignableRoles.forEach { role ->
                Text("${role.displayName}: ${role.plainDescription()}", style = EnablitTypographyV2.bodySmall, color = c.text2, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }

    if (editorOpen) UserEditorV2(editing, busy, error,
        onDismiss = { if (!busy) { editorOpen = false; editing = null; error = null } },
        onSave = { name, role, password ->
            val captured = editing
            mutate {
                if (captured == null) create(name, role, password)
                else checkNotNull(update(captured.profileId, captured.revision, name, role, password.takeIf { it.isNotEmpty() }))
            }
        })
    deleting?.let { profile ->
        GDialog(
            title = "Remove ${profile.displayName}?",
            message = "Their password and every sign-in stop working right away. Files they added stay where they are.",
            confirmLabel = "Remove",
            onConfirm = { mutate { check(delete(profile.profileId, profile.revision)) } },
            onDismiss = { if (!busy) deleting = null },
            destructive = true,
            icon = Lucide.Trash2,
            confirmLoading = busy,
        ) {
            error?.let { ProblemText(it.text, it.problem) }
        }
    }
}

private class PeopleError(val text: String, val problem: AppProblem)

/** Same rules as before: username 1–64 characters, no control characters; password 8–1024 (optional when editing). */
internal fun userEditorValid(username: String, password: String, needsPassword: Boolean): Boolean =
    username.trim().length in 1..64 && username.none { it.isISOControl() } &&
        (password.length in 8..1024 || (!needsPassword && password.isEmpty()))

@Composable
private fun UserEditorV2(
    profile: SecurityProfile?, busy: Boolean, error: PeopleError?, onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var username by remember { mutableStateOf(profile?.displayName.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(profile?.role ?: VaultRole.Viewer.roleName) }
    val needsPassword = profile?.canLogin != true
    val valid = userEditorValid(username, password, needsPassword)
    GDialog(
        title = if (profile == null) "Add someone" else "Edit ${profile.displayName}",
        message = if (profile == null) "They'll sign in with this username and password." else "Saving signs them out everywhere.",
        confirmLabel = "Save",
        onConfirm = { if (valid) onSave(username.trim(), role, password) },
        onDismiss = onDismiss,
        icon = if (profile == null) Lucide.Plus else Lucide.Pencil,
        confirmLoading = busy,
        confirmEnabled = valid,
    ) {
        GTextField(value = username, onValueChange = { username = it }, label = "Username", enabled = !busy,
            helper = "1–64 characters. Capital letters don't matter.")
        GTextField(
            value = password,
            onValueChange = { password = it },
            label = if (needsPassword) "Password" else "New password (optional)",
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            helper = if (needsPassword) "At least 8 characters." else "Leave empty to keep their password."
        )
        Text("What can they do?", style = EnablitTypographyV2.labelLarge, color = GraphiteTheme.colors.text, modifier = Modifier.padding(top = 4.dp))
        GSegmented(assignableRoles.map { it.roleName to it.displayName }, role, { if (!busy) role = it })
        Text(VaultRole.fromName(role).plainDescription(), style = EnablitTypographyV2.bodySmall, color = GraphiteTheme.colors.text2)
        if (profile == null) Text(GUESTS_UNDER_18, style = EnablitTypographyV2.bodySmall, color = GraphiteTheme.colors.text2)
        error?.let { ProblemText(it.text, it.problem) }
    }
}
