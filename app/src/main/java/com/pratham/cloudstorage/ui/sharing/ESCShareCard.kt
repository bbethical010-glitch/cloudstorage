package com.pratham.cloudstorage.ui.sharing

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.designsystem.Color
import com.pratham.cloudstorage.designsystem.Radius
import com.pratham.cloudstorage.designsystem.Spacing
import com.pratham.cloudstorage.designsystem.Typography
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Card component to display a share link with actions and accessibility support.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ESCShareCard(
    share: ShareLink,
    onCopyLink: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleActive: () -> Unit,
    onExtendExpiry: () -> Unit,
    onRegenerateLink: () -> Unit,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    val context = LocalContext.current
    val getString = { id: Int -> context.getString(id) }

    // Ensure minimum touch target size (48dp)
    val density = LocalDensity.current
    val minTouchSize = with(density) { 48.dp.roundToPx().toDp() }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacing.sm) // Changed from 8.dp
            .semantics {
                this.role = Role.Button
                onClick(label = null) { true }
                this.stateDescription = "${share.name}, ${share.filePath}"
            },
        colors = CardDefaults.cardColors(
            containerColor = Color.Surface
        )
    ) {
        // Main content with padding
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.xs), // Changed from 8.dp
            horizontalAlignment = Alignment.Start,
            modifier = Modifier
                .padding(Spacing.md) // Changed from 16.dp
        ) {
            // Header with name and expiration badge
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = share.name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            heading()
                        }
                )

                // Expiration badge
                if (share.expirationDate != null) {
                    val expiresText = when {
                        share.isExpired() -> {
                            "Expired"
                        }
                        share.isExpiringSoon() -> {
                            "Expires soon"
                        }
                        else -> {
                            "Expires ${dateFormat.format(share.expirationDate)}"
                        }
                    }
                    val (bgColor, textColor) = when {
                        share.isExpired() -> Pair(
                            Color.ExpirationExpiredBackground,
                            Color.ExpirationExpiredText
                        )
                        share.isExpiringSoon() -> Pair(
                            Color.ExpirationExpiringSoonBackground,
                            Color.ExpirationExpiringSoonText
                        )
                        else -> Pair(
                            Color.ExpirationValidBackground,
                            Color.ExpirationValidText
                        )
                    }
                    // Verify contrast ratio (should be >= 4.5:1 for normal text)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .sizeIn(minWidth = 60.dp, minHeight = 20.dp)
                            .background(bgColor, com.pratham.cloudstorage.designsystem.Shape.SM)
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs)
                    ) {
                        Text(
                            text = expiresText,
                            fontSize = Typography.textXS,
                            color = textColor,
                            maxLines = 1
                        )
                    }
                }
            }

            Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            // Path
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = "Path",
                    tint = Color.TextSecondary,
                    modifier = Modifier.size(Spacing.xs) // Changed from 20.dp
                )
                Spacer(modifier = Modifier.width(Spacing.xs)) // Changed from 8.dp
                Text(
                    text = share.filePath,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            // Details row: Created, Last Accessed, Clicks/Permission
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Created date
                Column {
                    Text(
                        text = stringResource(id = com.pratham.cloudstorage.R.string.created),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        text = "${dateFormat.format(share.createdDate)} ${timeFormat.format(share.createdDate)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // Last accessed date
                Column {
                    Text(
                        text = stringResource(id = com.pratham.cloudstorage.R.string.last_accessed),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        text = share.lastAccessed?.let { "${dateFormat.format(it)} ${timeFormat.format(it)}" } ?: stringResource(id = com.pratham.cloudstorage.R.string.never),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // Clicks and permission
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Clicks
                    Column {
                        Text(
                            text = stringResource(id = com.pratham.cloudstorage.R.string.clicks),
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            text = "${share.clickCount}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    // Permission badge with accessibility
                    ESCPermissionBadge(permission = share.permission, isSelectable = false)
                }
            }

            Divider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)

            // Actions row with proper spacing and accessibility
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(vertical = Spacing.xs) // Changed from 4.dp
            ) {
                // Regenerate link
                AnimatedVisibility(
                    visible = !isLoading,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    IconButton(
                        onClick = onRegenerateLink,
                        modifier = Modifier
                            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.regenerate_link)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = Color.Primary,
                            modifier = Modifier.size(Spacing.lg) // Changed from 24.dp
                        )
                    }
                }

                // Extend expiry
                AnimatedVisibility(
                    visible = !isLoading,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    IconButton(
                        onClick = onExtendExpiry,
                        modifier = Modifier
                            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.extend_expiry)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = null,
                            tint = Color.Primary,
                            modifier = Modifier.size(Spacing.lg) // Changed from 24.dp
                        )
                    }
                }

                // Toggle active
                AnimatedVisibility(
                    visible = !isLoading,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    IconButton(
                        onClick = onToggleActive,
                        modifier = Modifier
                            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
                            .semantics {
                                this.contentDescription = if (share.isActive)
                                    getString(com.pratham.cloudstorage.R.string.disable_link)
                                else
                                    getString(com.pratham.cloudstorage.R.string.enable_link)
                                this.role = Role.Button
                                this.toggleableState = if (share.isActive)
                                    androidx.compose.ui.state.ToggleableState.On
                                else
                                    androidx.compose.ui.state.ToggleableState.Off
                            }
                    ) {
                        Icon(
                            imageVector = if (share.isActive)
                                Icons.Default.CheckCircle
                            else
                                Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = Color.Primary,
                            modifier = Modifier.size(Spacing.lg) // Changed from 24.dp
                        )
                    }
                }

                // Edit
                AnimatedVisibility(
                    visible = !isLoading,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.edit)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = Color.Primary,
                            modifier = Modifier.size(Spacing.lg) // Changed from 24.dp
                        )
                    }
                }

                // Copy link
                AnimatedVisibility(
                    visible = !isLoading,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    IconButton(
                        onClick = {
                            onCopyLink()
                            // Copy the share URL to clipboard
                            val shareUrl = "https://easystoragecloud.app/s/${share.id}"
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Share Link", shareUrl)
                            clipboard.setPrimaryClip(clip)
                            // Show a toast
                            Toast.makeText(
                                context,
                                getString(com.pratham.cloudstorage.R.string.link_copied),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier
                            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.copy_link)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = Color.Primary,
                            modifier = Modifier.size(Spacing.lg) // Changed from 24.dp
                        )
                    }
                }

                // Delete
                AnimatedVisibility(
                    visible = !isLoading,
                    enter = expandVertically(),
                    exit = shrinkVertically()
                ) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .sizeIn(minWidth = minTouchSize, minHeight = minTouchSize)
                            .semantics {
                                this.contentDescription = getString(com.pratham.cloudstorage.R.string.delete)
                                this.role = Role.Button
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            tint = Color.Error,
                            modifier = Modifier.size(Spacing.lg) // Changed from 24.dp
                        )
                    }
                }
            }

            // Loading indicator
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(Spacing.lg) // Changed from 24.dp
                        .padding(Spacing.xs), // Changed from 8.dp
                    color = Color.Primary
                )
            }
        }
    }
}