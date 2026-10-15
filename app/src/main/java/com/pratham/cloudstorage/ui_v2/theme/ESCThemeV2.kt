package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class EnablitColors(
    val canvas: Color = CanvasV2,
    val surface: Color = SurfaceContainerLowestV2,
    val surfaceLow: Color = SurfaceContainerLowV2,
    val surfaceContainer: Color = SurfaceContainerV2,
    val surfaceHigh: Color = SurfaceContainerHighV2,
    val surfaceHighest: Color = SurfaceContainerHighestV2,
    val surfaceDim: Color = SurfaceDimV2,
    val surfaceBright: Color = SurfaceBrightV2,
    val charcoal: Color = CharcoalV2,
    val charcoalMuted: Color = CharcoalMutedV2,
    val charcoalSubtle: Color = CharcoalSubtleV2,
    val outline: Color = OutlineV2,
    val outlineVariant: Color = OutlineVariantV2,
    val yellow: Color = EnablitYellowV2,
    val red: Color = FlameRedV2,
    val blue: Color = ElectricBlueV2,
    val mint: Color = FreshMintV2,
    val amber: Color = WarningAmberV2,
    val error: Color = AlertRedV2
)

val LocalEnablitColors = staticCompositionLocalOf { EnablitColors() }

object EnablitSpacing {
    val Sp2 = 2.dp
    val Sp4 = 4.dp
    val Sp8 = 8.dp
    val Sp12 = 12.dp
    val Sp16 = 16.dp
    val Sp20 = 20.dp
    val Sp24 = 24.dp
    val Sp32 = 32.dp
    val Sp40 = 40.dp
    val Sp48 = 48.dp
    val Sp64 = 64.dp
}

object EnablitRadius {
    val None: Dp = 0.dp
    val Tiny: Dp = 2.dp
    val Small: Dp = 4.dp
    val Medium: Dp = 8.dp
    val Large: Dp = 12.dp
    val ExtraLarge: Dp = 16.dp
    val Pill: Dp = 9999.dp
}

private val LightEnablitColorScheme = lightColorScheme(
    primary = CharcoalV2,
    onPrimary = Color.White,
    primaryContainer = EnablitYellowV2,
    onPrimaryContainer = CharcoalV2,
    secondary = FlameRedV2,
    onSecondary = Color.White,
    secondaryContainer = FlameRedContainerV2,
    onSecondaryContainer = CharcoalV2,
    tertiary = ElectricBlueV2,
    onTertiary = Color.White,
    tertiaryContainer = ElectricBlueContainerV2,
    onTertiaryContainer = CharcoalV2,
    background = CanvasV2,
    onBackground = CharcoalV2,
    surface = CanvasV2,
    onSurface = CharcoalV2,
    surfaceVariant = SurfaceContainerHighV2,
    onSurfaceVariant = CharcoalMutedV2,
    outline = OutlineV2,
    outlineVariant = OutlineVariantV2,
    error = AlertRedV2,
    onError = Color.White
)

@Composable
fun EnablitThemeV2(
    content: @Composable () -> Unit
) {
    val colors = EnablitColors()

    CompositionLocalProvider(
        LocalEnablitColors provides colors
    ) {
        MaterialTheme(
            colorScheme = LightEnablitColorScheme,
            typography = EnablitTypographyV2,
            content = content
        )
    }
}
