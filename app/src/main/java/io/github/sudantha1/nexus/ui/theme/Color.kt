package io.github.sudantha1.nexus.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Neutral Monochrome & Slate Palette — zero garish multi-colored accents
val SlateLightBackground = Color(0xFFF6F7F9)
val SlateLightSurface = Color(0xFFFFFFFF)
val SlateLightSurfaceVariant = Color(0xFFECEEF2)
val SlateLightInk = Color(0xFF111317)
val SlateLightInkMuted = Color(0xFF5A616C)
val SlateLightOutline = Color(0xFFD5D9E0)

val SlateDarkBackground = Color(0xFF0D0F12)
val SlateDarkSurface = Color(0xFF15181E)
val SlateDarkSurfaceVariant = Color(0xFF1E232B)
val SlateDarkInk = Color(0xFFF1F3F5)
val SlateDarkInkMuted = Color(0xFF969FA9)
val SlateDarkOutline = Color(0xFF2A303A)

val AmoledBackground = Color(0xFF000000)
val AmoledSurface = Color(0xFF090B0E)
val AmoledSurfaceVariant = Color(0xFF13161C)
val AmoledInk = Color(0xFFF5F7F9)
val AmoledInkMuted = Color(0xFF8C949E)
val AmoledOutline = Color(0xFF1F242D)

val DangerMonochrome = Color(0xFFE06C75)

val LightMonochromeScheme = lightColorScheme(
    primary = SlateLightInk,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2E5EB),
    onPrimaryContainer = SlateLightInk,
    secondary = Color(0xFF343A42),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = SlateLightSurfaceVariant,
    onSecondaryContainer = SlateLightInk,
    tertiary = SlateLightInkMuted,
    onTertiary = Color(0xFFFFFFFF),
    background = SlateLightBackground,
    onBackground = SlateLightInk,
    surface = SlateLightSurface,
    onSurface = SlateLightInk,
    surfaceVariant = SlateLightSurfaceVariant,
    onSurfaceVariant = SlateLightInkMuted,
    outline = SlateLightOutline,
    outlineVariant = Color(0xFFE4E7EC),
    error = Color(0xFFB42318),
    onError = Color(0xFFFFFFFF),
)

val DarkSlateMonochromeScheme = darkColorScheme(
    primary = SlateDarkInk,
    onPrimary = Color(0xFF0D0F12),
    primaryContainer = Color(0xFF262C36),
    onPrimaryContainer = SlateDarkInk,
    secondary = Color(0xFFCED4DA),
    onSecondary = Color(0xFF111317),
    secondaryContainer = SlateDarkSurfaceVariant,
    onSecondaryContainer = SlateDarkInk,
    tertiary = SlateDarkInkMuted,
    onTertiary = Color(0xFF111317),
    background = SlateDarkBackground,
    onBackground = SlateDarkInk,
    surface = SlateDarkSurface,
    onSurface = SlateDarkInk,
    surfaceVariant = SlateDarkSurfaceVariant,
    onSurfaceVariant = SlateDarkInkMuted,
    outline = SlateDarkOutline,
    outlineVariant = Color(0xFF1F242C),
    error = DangerMonochrome,
    onError = Color(0xFF140809),
)

val AmoledMonochromeScheme = darkColorScheme(
    primary = AmoledInk,
    onPrimary = AmoledBackground,
    primaryContainer = Color(0xFF1A1E26),
    onPrimaryContainer = AmoledInk,
    secondary = Color(0xFFD0D5DD),
    onSecondary = AmoledBackground,
    secondaryContainer = AmoledSurfaceVariant,
    onSecondaryContainer = AmoledInk,
    tertiary = AmoledInkMuted,
    onTertiary = AmoledBackground,
    background = AmoledBackground,
    onBackground = AmoledInk,
    surface = AmoledSurface,
    onSurface = AmoledInk,
    surfaceVariant = AmoledSurfaceVariant,
    onSurfaceVariant = AmoledInkMuted,
    outline = AmoledOutline,
    outlineVariant = Color(0xFF151920),
    error = DangerMonochrome,
    onError = AmoledBackground,
)

@Immutable
data class NexusGlassPalette(
    val frostedContainer: Color,
    val frostedElevated: Color,
    val hairlineBorder: Color,
    val pillBackground: Color,
    val isDark: Boolean,
    val isAmoled: Boolean,
)

val LocalNexusGlass = staticCompositionLocalOf {
    NexusGlassPalette(
        frostedContainer = SlateDarkSurface.copy(alpha = 0.86f),
        frostedElevated = SlateDarkSurfaceVariant.copy(alpha = 0.92f),
        hairlineBorder = Color.White.copy(alpha = 0.09f),
        pillBackground = SlateDarkSurfaceVariant,
        isDark = true,
        isAmoled = false,
    )
}
