package com.pratham.cloudstorage.ui_v2.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.ProfileManager
import com.pratham.cloudstorage.SecurityProfile
import com.pratham.cloudstorage.VaultRole
import com.pratham.cloudstorage.ui_v2.components.BrutalistButton
import com.pratham.cloudstorage.ui_v2.components.BrutalistCard
import com.pratham.cloudstorage.ui_v2.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Local host authority only: no browser session or remote profile can open this flow. */
@Composable
fun UsersScreenV2(manager: ProfileManager, consoleUrl: String?, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var generation by remember { mutableStateOf<String?>(null) }
    var profiles by remember { mutableStateOf<List<SecurityProfile>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SecurityProfile?>(null) }
    var deleting by remember { mutableStateOf<SecurityProfile?>(null) }
    var reload by remember { mutableStateOf(0) }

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
        } catch (_: Exception) {
            generation = null
            profiles = emptyList()
            error = "Could not load users. Complete owner setup or retry."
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
                message = "Users updated. Changed or removed users must sign in again."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IllegalArgumentException) {
                error = failure.message ?: "Check the username, password and role."
            } catch (_: Exception) {
                error = "Could not save users. Reopen this screen to load the latest accounts, then retry."
            } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("Back to Settings") }
        Text("USERS & ACCESS", style = EnablitTypographyV2.titleLarge)
        Text("Create a separate username and password for each person. They sign in on the normal console link, without an invitation or the owner's password.")
        TextButton(enabled = consoleUrl != null, onClick = {
            consoleUrl?.let { clipboard.setText(AnnotatedString(it)); message = "Sign-in link copied. Give each person their own credentials separately." }
        }) { Text("Copy user sign-in link") }
        Text("Roles apply to shared files and each user's own private workspace. Only the owner manages users and host settings.")
        for (role in listOf(VaultRole.Viewer, VaultRole.Editor, VaultRole.Manager)) {
            Text("${role.displayName}: ${role.description}", style = EnablitTypographyV2.bodySmall)
        }
        BrutalistButton(
            backgroundColor = GraphiteTheme.colors.primary,
            textColor = GraphiteTheme.colors.onPrimary,
            text = "ADD USER", enabled = !busy && generation != null,
            onClick = { editing = null; editorOpen = true; error = null })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (generation == null && !busy) TextButton(onClick = { reload++ }) { Text("Retry loading users") }
        message?.let { Text(it) }
        if (!busy && generation != null && profiles.none { !it.isOwner }) Text("No other users yet. Tap Add user to create one.")
        profiles.forEach { profile ->
            BrutalistCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(profile.displayName, style = EnablitTypographyV2.titleMedium)
                    Text(VaultRole.fromName(profile.role).displayName)
                    Text(if (profile.canLogin) "Username: ${profile.displayName}" else "Invitation access · no password login")
                    if (!profile.isOwner) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { editing = profile; editorOpen = true; error = null }) { Text("Edit ${profile.displayName}") }
                            TextButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { deleting = profile; error = null }) { Text("Remove ${profile.displayName}") }
                        }
                    }
                }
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
        AlertDialog(onDismissRequest = { if (!busy) deleting = null },
            title = { Text("Remove ${profile.displayName}?") },
            text = { Column { Text("Their password and all sessions will stop working. Stored files are not deleted."); error?.let { Text(it, color = MaterialTheme.colorScheme.error) } } },
            confirmButton = { TextButton(enabled = !busy, onClick = { mutate { check(delete(profile.profileId, profile.revision)) } }) { Text("Remove user") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun UserEditorV2(
    profile: SecurityProfile?, busy: Boolean, error: String?, onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var username by remember { mutableStateOf(profile?.displayName.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(profile?.role ?: "VIEWER") }
    val needsPassword = profile?.canLogin != true
    val valid = username.trim().length in 1..64 && username.none { it.isISOControl() } &&
        (password.length in 8..1024 || (!needsPassword && password.isEmpty()))
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (profile == null) "Add user" else "Edit user") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") },
                    singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                Text("Use a unique username, 1–64 characters. Usernames ignore letter case.")
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(if (needsPassword) "Password" else "New password (optional)") },
                    singleLine = true, enabled = !busy, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Text(if (needsPassword) "Password: 8–1024 characters." else "Leave blank to keep the password. Saving changes signs this user out on all devices.")
                for (option in listOf(VaultRole.Viewer, VaultRole.Editor, VaultRole.Manager)) {
                    FilterChip(selected = role == option.roleName, enabled = !busy, onClick = { role = option.roleName }, label = { Text(option.displayName) })
                }
                Text(VaultRole.fromName(role).description)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = valid && !busy, onClick = { onSave(username.trim(), role, password) }) { Text("Save user") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } })
}
