package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.example.model.AppearanceSettings
import com.example.model.ThemeAccent

val LocalAppearanceSettings = staticCompositionLocalOf { AppearanceSettings.DEFAULT }

fun ThemeAccent.swatchColor(): Color = when (this) {
    ThemeAccent.COBALT -> SignalCyan
    ThemeAccent.EMERALD -> AccentEmerald
    ThemeAccent.AMBER -> AccentAmber
    ThemeAccent.CRIMSON -> AccentCrimson
    ThemeAccent.VIOLET -> AccentViolet
}

private fun colorSchemeFor(accent: ThemeAccent): ColorScheme {
    val primary: Color
    val onPrimary: Color
    val primaryContainer: Color
    val onPrimaryContainer: Color

    when (accent) {
        ThemeAccent.COBALT -> {
            primary = SignalCyan
            onPrimary = SignalCyanDark
            primaryContainer = SignalCyanContainer
            onPrimaryContainer = SignalCyanBright
        }
        ThemeAccent.EMERALD -> {
            primary = AccentEmerald
            onPrimary = AccentEmeraldOn
            primaryContainer = AccentEmeraldContainer
            onPrimaryContainer = AccentEmeraldBright
        }
        ThemeAccent.AMBER -> {
            primary = AccentAmber
            onPrimary = AccentAmberOn
            primaryContainer = AccentAmberContainer
            onPrimaryContainer = AccentAmberBright
        }
        ThemeAccent.CRIMSON -> {
            primary = AccentCrimson
            onPrimary = AccentCrimsonOn
            primaryContainer = AccentCrimsonContainer
            onPrimaryContainer = AccentCrimsonBright
        }
        ThemeAccent.VIOLET -> {
            primary = AccentViolet
            onPrimary = AccentVioletOn
            primaryContainer = AccentVioletContainer
            onPrimaryContainer = AccentVioletBright
        }
    }

    return darkColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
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
}

private fun TextStyle.scaledBy(factor: Float): TextStyle = if (factor == 1f) {
    this
} else {
    copy(
        fontSize = if (fontSize.isSpecified) fontSize * factor else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * factor else lineHeight,
    )
}

private fun scaledTypography(factor: Float): Typography = if (factor == 1f) {
    Typography
} else {
    Typography(
        displayLarge = Typography.displayLarge.scaledBy(factor),
        displayMedium = Typography.displayMedium.scaledBy(factor),
        displaySmall = Typography.displaySmall.scaledBy(factor),
        headlineLarge = Typography.headlineLarge.scaledBy(factor),
        headlineMedium = Typography.headlineMedium.scaledBy(factor),
        headlineSmall = Typography.headlineSmall.scaledBy(factor),
        titleLarge = Typography.titleLarge.scaledBy(factor),
        titleMedium = Typography.titleMedium.scaledBy(factor),
        titleSmall = Typography.titleSmall.scaledBy(factor),
        bodyLarge = Typography.bodyLarge.scaledBy(factor),
        bodyMedium = Typography.bodyMedium.scaledBy(factor),
        bodySmall = Typography.bodySmall.scaledBy(factor),
        labelLarge = Typography.labelLarge.scaledBy(factor),
        labelMedium = Typography.labelMedium.scaledBy(factor),
        labelSmall = Typography.labelSmall.scaledBy(factor),
    )
}

private val MyIptvShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp),
)

@Composable
fun MyIptvTheme(
    appearance: AppearanceSettings = AppearanceSettings.DEFAULT,
    content: @Composable () -> Unit,
) {
    val colorScheme = remember(appearance.accent) { colorSchemeFor(appearance.accent) }
    val typography = remember(appearance.fontScale) { scaledTypography(appearance.fontScale.scale) }

    CompositionLocalProvider(LocalAppearanceSettings provides appearance) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = MyIptvShapes,
            content = content,
        )
    }
}
