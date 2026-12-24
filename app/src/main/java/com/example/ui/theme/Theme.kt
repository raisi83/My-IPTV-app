package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AuroraBroadcastColorScheme = darkColorScheme(
    primary = SignalCyan,
    onPrimary = SignalCyanDark,
    primaryContainer = SignalCyanContainer,
    onPrimaryContainer = SignalCyanBright,
    secondary = BroadcastIndigo,
    onSecondary = ObsidianBackground,
    secondaryContainer = BroadcastIndigoContainer,
    onSecondaryContainer = SlateInk,
    tertiary = AmberBadge,
    onTertiary = ObsidianBackground,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberBadge,
    background = ObsidianBackground,
    onBackground = SlateInk,
    surface = ObsidianSurface,
    onSurface = SlateInk,
    surfaceVariant = ObsidianSurfaceContainerHigh,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = ObsidianSurfaceContainerLowest,
    surfaceContainerLow = ObsidianSurfaceContainerLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceContainerHigh,
    surfaceContainerHighest = ObsidianSurfaceContainerHighest,
    outline = SlateOutline,
    outlineVariant = SlateOutlineVariant,
    error = LiveCoral,
    onError = SlateInk,
    errorContainer = LiveCoralContainer,
    onErrorContainer = ErrorText,
)

private val MyIptvShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MyIptvTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AuroraBroadcastColorScheme,
        typography = Typography,
        shapes = MyIptvShapes,
        content = content,
    )
}
