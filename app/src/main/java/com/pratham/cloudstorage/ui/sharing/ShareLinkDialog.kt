package com.pratham.cloudstorage.ui.sharing

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.designsystem.Color
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareLinkDialog(
    onDismiss: () -> Unit,
    initialName: String = "",
    initialPath: String = "",
    initialExpirationDate: Date? = null,
    initialPasswordProtected: Boolean = false,
    initialPermission: ShareLink.Permission = ShareLink.Permission.VIEWER,
    onSave: (String, String, Date?, Boolean, ShareLink.Permission) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var path by remember { mutableStateOf(initialPath) }
    var expirationDate by remember { mutableStateOf(initialExpirationDate) }
    var passwordProtected by remember { mutableStateOf(initialPasswordProtected) }
    var permission by remember { mutableStateOf(initialPermission) }
    var password by remember { mutableStateOf("") }
    var showingPassword by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf(false) }
    var pathError by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val getString = { id: Int -> context.getString(id) }

    // Formatters for date and time
    val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    // Validation
    val isFormValid = name.isNotBlank() && path.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = getString(com.pratham.cloudstorage.R.string.create_share_link),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
                    .heightIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Name field with validation
                TextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = it.isBlank()
                    },
                    label = {
                        Text(
                            text = getString(com.pratham.cloudstorage.R.string.share_name),
                            color = if (nameError) Color.Error else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    placeholder = {
                        Text(text = getString(com.pratham.cloudstorage.R.string.enter_share_name))
                    },
                    singleLine = true,
                    isError = nameError,
                    supportingText = {
                        if (nameError) {
                            Text(
                                text = getString(com.pratham.cloudstorage.R.string.please_enter_name),
                                color = Color.Error,
                                fontSize = 10.sp
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                )

                // Path field with validation
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    Text(
                        text = getString(com.pratham.cloudstorage.R.string.path),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (pathError) Color.Error else MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = path,
                        style = MaterialTheme.typography.bodySmall.copy(color = Color.TextSecondary),
                        overflow = TextOverflow.Ellipsis,
                        maxLines = 1,
                        modifier = Modifier.weight(1f)
                    )
                    // In a real app, we might have a button to pick a folder
                    IconButton(
                        onClick = { /* TODO: Implement folder picker */ },
                        modifier = Modifier
                            .size(40.dp)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.pick_folder)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Expiration date picker
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    Text(
                        text = getString(com.pratham.cloudstorage.R.string.expires),
                        style = MaterialTheme.typography.bodySmall
                    )
                    val expirationText = expirationDate?.let { dateFormat.format(it) } ?: getString(com.pratham.cloudstorage.R.string.never)
                    Text(
                        text = expirationText,
                        style = MaterialTheme.typography.bodySmall.copy(color = Color.TextSecondary)
                    )
                    IconButton(
                        onClick = {
                            showDatePickerDialog(context) { selectedDate ->
                                expirationDate = selectedDate
                            }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.select_expiration_date)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Password protection toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    Checkbox(
                        checked = passwordProtected,
                        onCheckedChange = { passwordProtected = it },
                        modifier = Modifier
                            .size(24.dp)
                            .semantics {
                                this.contentDescription = if (passwordProtected)
                                    getString(com.pratham.cloudstorage.R.string.enable_password_protection)
                                else
                                    getString(com.pratham.cloudstorage.R.string.disable_password_protection)
                                this.role = Role.Checkbox
                            }
                    )
                    Text(
                        text = getString(com.pratham.cloudstorage.R.string.password_protected),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    if (passwordProtected) {
                        TextField(
                            value = password,
                            onValueChange = { password = it },
                            label = {
                                Text(
                                    text = getString(com.pratham.cloudstorage.R.string.password),
                                    color = if (password.isEmpty()) Color.Error else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            placeholder = {
                                Text(
                                    text = getString(com.pratham.cloudstorage.R.string.enter_password)
                                )
                            },
                            isError = password.isEmpty(),
                            supportingText = {
                                if (password.isEmpty()) {
                                    Text(text = getString(com.pratham.cloudstorage.R.string.enter_password))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp)
                        )
                    }
                }

                // Permission selector with accessible dropdown
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    Text(
                        text = getString(com.pratham.cloudstorage.R.string.permission_level),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    var expanded by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = permission.name,
                            onValueChange = { /* handled by dropdown */ },
                            label = {
                                Text(
                                    text = getString(com.pratham.cloudstorage.R.string.permission_level),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            },
                            readOnly = true,
                            trailingIcon = {
                                IconButton(
                                    onClick = { expanded = !expanded },
                                    modifier = Modifier
                                        .size(40.dp)
                                        .semantics {
                                            this.contentDescription = getString(com.pratham.cloudstorage.R.string.open_permission_dropdown)
                                            this.role = Role.Button
                                        }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expanded = !expanded },
                            isError = false
                        )
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text(getString(com.pratham.cloudstorage.R.string.viewer)) },
                                onClick = {
                                    permission = ShareLink.Permission.VIEWER
                                    expanded = false
                                }
                            )
                            Divider()
                            DropdownMenuItem(
                                text = { Text(getString(com.pratham.cloudstorage.R.string.contributor)) },
                                onClick = {
                                    permission = ShareLink.Permission.CONTRIBUTOR
                                    expanded = false
                                }
                            )
                            Divider()
                            DropdownMenuItem(
                                text = { Text(getString(com.pratham.cloudstorage.R.string.manager)) },
                                onClick = {
                                    permission = ShareLink.Permission.MANAGER
                                    expanded = false
                                }
                            )
                            Divider()
                            DropdownMenuItem(
                                text = { Text(getString(com.pratham.cloudstorage.R.string.owner)) },
                                onClick = {
                                    permission = ShareLink.Permission.OWNER
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                // Info icon for help
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                ) {
                    IconButton(
                        onClick = { /* Show help dialog */ },
                        modifier = Modifier
                            .size(40.dp)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.learn_more)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isFormValid) {
                        onSave(
                            name,
                            path,
                            expirationDate,
                            passwordProtected,
                            permission
                        )
                        onDismiss()
                    }
                },
                enabled = isFormValid,
                modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = getString(com.pratham.cloudstorage.R.string.create),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onDismiss() },
                modifier = Modifier
                    .padding(8.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = getString(com.pratham.cloudstorage.R.string.cancel),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    )
}

private fun showDatePickerDialog(
    context: Context,
    onDateSelected: (Date) -> Unit
) {
    // Using the old DatePickerDialog for simplicity, but in a real app we might use MaterialDatePicker
    val calendar = Calendar.getInstance()
    DatePickerDialog(
        context,
        { view, year, monthOfYear, dayOfMonth ->
            val newCalendar = Calendar.getInstance().apply {
                set(year, monthOfYear, dayOfMonth)
            }
            onDateSelected(newCalendar.time)
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH)
    ).show()
}
