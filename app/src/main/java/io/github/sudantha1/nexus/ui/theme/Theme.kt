package io.github.sudantha1.nexus.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sudantha1.nexus.core.model.AnimationMode
import io.github.sudantha1.nexus.core.model.ThemeMode

@Composable
fun NexusTheme(
    themeMode: ThemeMode,
    animationMode: AnimationMode,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val perf = rememberPerformanceProfile(animationMode)

    val effectiveDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK_SLATE, ThemeMode.AMOLED -> true
    }
    val isAmoled = themeMode == ThemeMode.AMOLED

    val colorScheme = when {
        isAmoled -> AmoledMonochromeScheme
        effectiveDark -> DarkSlateMonochromeScheme
        else -> LightMonochromeScheme
    }

    val containerAlpha = if (perf.useOpaqueSurfacesForGpuSaving) 1.0f else 0.86f
    val elevatedAlpha = if (perf.useOpaqueSurfacesForGpuSaving) 1.0f else 0.93f

    val glassPalette = remember(effectiveDark, isAmoled, containerAlpha, elevatedAlpha) {
        when {
            isAmoled -> NexusGlassPalette(
                frostedContainer = AmoledSurface.copy(alpha = containerAlpha),
                frostedElevated = AmoledSurfaceVariant.copy(alpha = elevatedAlpha),
                hairlineBorder = Color.White.copy(alpha = 0.11f),
                pillBackground = AmoledSurfaceVariant,
                isDark = true,
                isAmoled = true,
            )
            effectiveDark -> NexusGlassPalette(
                frostedContainer = SlateDarkSurface.copy(alpha = containerAlpha),
                frostedElevated = SlateDarkSurfaceVariant.copy(alpha = elevatedAlpha),
                hairlineBorder = Color.White.copy(alpha = 0.09f),
                pillBackground = SlateDarkSurfaceVariant,
                isDark = true,
                isAmoled = false,
            )
            else -> NexusGlassPalette(
                frostedContainer = SlateLightSurface.copy(alpha = containerAlpha),
                frostedElevated = SlateLightSurface.copy(alpha = elevatedAlpha),
                hairlineBorder = Color.Black.copy(alpha = 0.08f),
                pillBackground = SlateLightSurfaceVariant,
                isDark = false,
                isAmoled = false,
            )
        }
    }

    CompositionLocalProvider(
        LocalPerformanceProfile provides perf,
        LocalNexusGlass provides glassPalette,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NexusTypography,
            content = content,
        )
    }
}

/**
 * Subtle frosted translucent surface modifier with 1dp specular hairline rim.
 * Automatically degrades to solid opaque surface on low-RAM / battery-saver mode.
 */
fun Modifier.frostedSurface(
    shape: Shape = RoundedCornerShape(20.dp),
    elevated: Boolean = false,
    borderWidth: Dp = 1.dp,
): Modifier = composed {
    val glass = LocalNexusGlass.current
    val fill = if (elevated) glass.frostedElevated else glass.frostedContainer
    this
        .clip(shape)
        .background(fill, shape)
        .border(borderWidth, glass.hairlineBorder, shape)
}
