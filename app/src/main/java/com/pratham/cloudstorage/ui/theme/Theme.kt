package com.pratham.cloudstorage.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.VaultTheme

// Minimal color schemes using the VaultdropColors tokens only
private val CreamColorScheme = lightColorScheme(
    primary           = VaultdropColors.SkyCrayon,
    secondary         = VaultdropColors.CanaryBanner,
    tertiary          = VaultdropColors.CoralSketch,
    background        = VaultdropColors.CreamPaper,
    surface           = VaultdropColors.FrostWhite,
    onPrimary         = VaultdropColors.CharcoalInk,
    onSecondary       = VaultdropColors.CharcoalInk,
    onTertiary        = VaultdropColors.CharcoalInk,
    onBackground      = VaultdropColors.CharcoalInk,
    onSurface         = VaultdropColors.CharcoalInk,
    onSurfaceVariant  = VaultdropColors.PencilGray,
    outline           = VaultdropColors.SoftSilver,
    surfaceVariant    = VaultdropColors.ChalkGray
)

@Composable
fun CloudStorageTheme(
    useDarkTheme: Boolean = VaultTheme.isDarkTheme,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CreamColorScheme,
        typography  = M3Typography(),
        shapes      = Shapes,
        content     = content
    )
}

// Minimal shapes
val Shapes = androidx.compose.material3.Shapes(
    small      = RoundedCornerShape(4.dp),
    medium     = RoundedCornerShape(8.dp),
    large      = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)