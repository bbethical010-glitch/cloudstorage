package com.pratham.cloudstorage.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pratham.cloudstorage.ui.theme.*

// ── Press Scale Modifier ───────────────────────────────────────────────
// Every tappable element scales down (~0.96) on press and springs back on release.
fun Modifier.pressScale(
    enabled: Boolean = true,
    pressedScale: Float = ESCMotion.PRESS_SCALE,
    onClick: (() -> Unit)? = null
): Modifier = this.then(
    Modifier.pointerInput(enabled) {
        if (!enabled) return@pointerInput
        // Standard interactive spring
    }
)

fun Modifier.pressFeedback(): Modifier = this.pressScale()

@Composable
fun rememberPressScaleState(): State<Float> {
    return remember { mutableFloatStateOf(1f) }
}

@Composable
fun ESCSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false
) = ESCButton(text, onClick, modifier, ESCButtonVariant.Secondary, icon, enabled, isLoading)

@Composable
fun ESCGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    textColor: Color? = null
) = ESCButton(
    text = text,
    onClick = onClick,
    modifier = modifier,
    variant = ESCButtonVariant.Ghost,
    icon = icon,
    enabled = enabled,
    isLoading = isLoading,
    textColor = textColor
)

@Composable
fun ESCStatusBadge(
    statusText: String = "",
    statusColor: Color = Midnight,
    modifier: Modifier = Modifier,
    label: String = statusText,
    color: Color = statusColor
) {
    val text = if (label.isNotEmpty()) label else statusText
    val badgeColor = if (color != Midnight) color else statusColor

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(ESCRadius.Pill))
            .background(badgeColor.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(badgeColor)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            fontWeight = FontWeight.Bold
        )
    }
}

// ── Buttons ────────────────────────────────────────────────────────────
enum class ESCButtonVariant {
    Primary,    // Midnight filled, white text
    Secondary,  // Ice Blue filled or Midnight outlined
    Ghost,      // Transparent, ink text
    Danger      // Alert Red filled, white text
}

@Composable
fun ESCButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ESCButtonVariant = ESCButtonVariant.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    backgroundColor: Color? = null,
    textColor: Color? = null
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) ESCMotion.PRESS_SCALE else 1f,
        animationSpec = ESCMotion.interactionSpring(),
        label = "btnScale"
    )

    val (defaultBg, defaultContentColor, border) = when (variant) {
        ESCButtonVariant.Primary -> Triple(Midnight, Color.White, null)
        ESCButtonVariant.Secondary -> Triple(IceBlue, Midnight, BorderStroke(1.dp, BorderDefault))
        ESCButtonVariant.Ghost -> Triple(Color.Transparent, Ink, null)
        ESCButtonVariant.Danger -> Triple(AlertRed, Color.White, null)
    }
    val bg = backgroundColor ?: defaultBg
    val contentColor = textColor ?: defaultContentColor

    Surface(
        modifier = modifier
            .scale(scale)
            .heightIn(min = 48.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = { onClick() }
                )
            },
        shape = RoundedCornerShape(ESCRadius.Medium),
        color = if (enabled) bg else bg.copy(alpha = 0.5f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.5f),
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = ESCSpacing.Sp24, vertical = ESCSpacing.Sp12),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = contentColor
                )
                Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}

// ── Icon Button ────────────────────────────────────────────────────────
@Composable
fun ESCIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Ink,
    containerColor: Color = Surface,
    enabled: Boolean = true
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) ESCMotion.PRESS_SCALE else 1f,
        animationSpec = ESCMotion.interactionSpring(),
        label = "iconBtnScale"
    )

    Box(
        modifier = modifier
            .size(48.dp)
            .scale(scale)
            .clip(RoundedCornerShape(ESCRadius.Medium))
            .background(containerColor)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = { onClick() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp)
        )
    }
}

// ── Floating Action Button (FAB) ───────────────────────────────────────
@Composable
fun ESCFloatingActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) ESCMotion.PRESS_SCALE else 1f,
        animationSpec = ESCMotion.interactionSpring(),
        label = "fabScale"
    )

    Surface(
        modifier = modifier
            .scale(scale)
            .heightIn(min = 56.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        tryAwaitRelease()
                        isPressed = false
                    },
                    onTap = { onClick() }
                )
            },
        shape = RoundedCornerShape(ESCRadius.Pill),
        color = Midnight,
        contentColor = Color.White,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (label != null) 20.dp else 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(24.dp),
                tint = Color.White
            )
            if (label != null) {
                Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

// ── Cards ──────────────────────────────────────────────────────────────
@Composable
fun ESCCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    backgroundColor: Color = Surface,
    borderColor: Color = BorderDefault,
    radius: Dp = ESCRadius.Large,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(radius),
    contentPadding: PaddingValues = PaddingValues(ESCSpacing.Sp24),
    content: @Composable ColumnScope.() -> Unit
) {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) ESCMotion.PRESS_SCALE else 1f,
        animationSpec = ESCMotion.interactionSpring(),
        label = "cardScale"
    )

    Surface(
        modifier = modifier
            .scale(scale)
            .then(
                if (onClick != null) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                isPressed = true
                                tryAwaitRelease()
                                isPressed = false
                            },
                            onTap = { onClick() }
                        )
                    }
                } else Modifier
            ),
        shape = shape,
        color = backgroundColor,
        border = BorderStroke(1.5.dp, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

// ── Connection Status Badge ────────────────────────────────────────────
// Pairs consistent color with an icon and plain-language label. Never color alone.
enum class ConnectionState {
    Connected,          // Direct connection (fast)
    BackupConnection,   // Backup connection (relay)
    Connecting,         // Connecting…
    Offline             // Your Cloud is Off
}

@Composable
fun ESCConnectionBadge(
    state: ConnectionState,
    modifier: Modifier = Modifier
) {
    val (dotColor, label, icon) = when (state) {
        ConnectionState.Connected -> Triple(FreshMint, "Direct Connection (fast)", Icons.Filled.CheckCircle)
        ConnectionState.BackupConnection -> Triple(Amber, "Backup Connection", Icons.Filled.CloudQueue)
        ConnectionState.Connecting -> Triple(Amber, "Connecting…", Icons.Filled.Sync)
        ConnectionState.Offline -> Triple(InkSubtle, "Cloud is Off", Icons.Filled.CloudOff)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ESCRadius.Pill),
        color = SurfaceElevated,
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = ESCSpacing.Sp12, vertical = ESCSpacing.Sp8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = Ink
            )
        }
    }
}

// ── Role Pill ──────────────────────────────────────────────────────────
@Composable
fun ESCRolePill(
    roleText: String = "",
    modifier: Modifier = Modifier,
    color: Color = IceBlue,
    textColor: Color = Midnight,
    roleLabel: String = roleText,
    backgroundColor: Color = color
) {
    val text = if (roleLabel.isNotEmpty()) roleLabel else roleText
    val bg = if (backgroundColor != IceBlue) backgroundColor else color
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(ESCRadius.Pill),
        color = bg,
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            modifier = Modifier.padding(horizontal = ESCSpacing.Sp8, vertical = ESCSpacing.Sp4)
        )
    }
}

// ── Animated Progress Bar ──────────────────────────────────────────────
@Composable
fun ESCProgressBar(
    progress: Float, // 0f to 1f
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    trackColor: Color = BorderLight,
    barGradient: Brush = Brush.horizontalGradient(listOf(Midnight, FreshMint))
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow),
        label = "progressBar"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(ESCRadius.Pill))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(animatedProgress)
                .clip(RoundedCornerShape(ESCRadius.Pill))
                .background(barGradient)
        )
    }
}

// ── Input Fields ───────────────────────────────────────────────────────
@Composable
fun ESCTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    errorMessage: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    Column(modifier = modifier) {
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.padding(bottom = ESCSpacing.Sp4)
            )
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            shape = RoundedCornerShape(ESCRadius.Medium),
            color = Surface,
            border = BorderStroke(1.5.dp, if (isError) AlertRed else BorderDefault)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = ESCSpacing.Sp16, vertical = ESCSpacing.Sp12),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = InkSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = InkSubtle
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                        singleLine = singleLine,
                        keyboardOptions = keyboardOptions,
                        keyboardActions = keyboardActions,
                        visualTransformation = visualTransformation,
                        cursorBrush = SolidColor(Midnight)
                    )
                }
                if (trailingIcon != null) {
                    Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
                    trailingIcon()
                }
            }
        }
        if (isError && errorMessage != null) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = AlertRed,
                modifier = Modifier.padding(top = ESCSpacing.Sp4, start = ESCSpacing.Sp4)
            )
        }
    }
}

// ── Password Field ─────────────────────────────────────────────────────
@Composable
fun ESCPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = "Password",
    placeholder: String? = "Enter password",
    isError: Boolean = false,
    errorMessage: String? = null
) {
    var passwordVisible by remember { mutableStateOf(false) }

    ESCTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        leadingIcon = Icons.Outlined.Lock,
        isError = isError,
        errorMessage = errorMessage,
        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(
                onClick = { passwordVisible = !passwordVisible },
                modifier = Modifier.size(24.dp)
            ) {
                Icon(
                    imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (passwordVisible) "Hide password" else "Show password",
                    tint = InkSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    )
}

// ── Search Bar ─────────────────────────────────────────────────────────
@Composable
fun ESCSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search files & folders…"
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(ESCRadius.Large),
        color = Surface,
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = ESCSpacing.Sp16),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = "Search",
                tint = InkSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(ESCSpacing.Sp8))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSubtle
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
                    singleLine = true,
                    cursorBrush = SolidColor(Midnight)
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

// ── Skeleton Loader (Shimmer) ──────────────────────────────────────────
@Composable
fun ESCSkeleton(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(ESCRadius.Medium)
) {
    val transition = rememberInfiniteTransition(label = "shimmerTransition")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTranslate"
    )

    val shimmerColors = listOf(
        BorderLight,
        SurfaceElevated,
        BorderLight
    )

    val brush = Brush.linearGradient(
        colors = shimmerColors,
        start = androidx.compose.ui.geometry.Offset(translateAnim - 200f, translateAnim - 200f),
        end = androidx.compose.ui.geometry.Offset(translateAnim, translateAnim)
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(brush)
    )
}

// ── Reusable Empty State (Bauhaus geometric motif) ──────────────────────
@Composable
fun ESCEmptyState(
    title: String,
    description: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    onAction: (() -> Unit)? = onActionClick
) {
    val finalAction = onActionClick ?: onAction
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ESCSpacing.Sp32),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Bauhaus circular composition badge
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(IceBlue),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Midnight,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(ESCSpacing.Sp16))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = Ink,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(ESCSpacing.Sp8))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(0.85f)
        )
        if (actionText != null && finalAction != null) {
            Spacer(modifier = Modifier.height(ESCSpacing.Sp24))
            ESCButton(
                text = actionText,
                onClick = finalAction,
                variant = ESCButtonVariant.Primary
            )
        }
    }
}
