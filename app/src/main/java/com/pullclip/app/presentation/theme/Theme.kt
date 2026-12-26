package com.pullclip.app.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = PullClipPrimary,
    onPrimary = PullClipOnPrimary,
    primaryContainer = PullClipPrimaryContainer,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = PullClipSecondary,
    onSecondary = Color.White,
    secondaryContainer = PullClipPrimaryContainer, // NavigationBar indicator, tonal buttons
    onSecondaryContainer = OnPrimaryContainerLight,
    tertiary = PullClipTertiary,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = OnSurfaceMutedLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = Color(0xFFDC2626),
)

private val DarkColors = darkColorScheme(
    primary = PullClipTertiary, // the light primary is too dark on these surfaces
    onPrimary = Color.White,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = PullClipPrimaryContainer,
    secondary = PullClipSecondary,
    onSecondary = Color.White,
    secondaryContainer = PrimaryContainerDark,
    onSecondaryContainer = PullClipPrimaryContainer,
    tertiary = PullClipTertiary,
    onTertiary = Color.White,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = OnSurfaceMutedDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    error = Color(0xFFF87171),
)

/** Colors Material 3 has no slot for. */
@Immutable
data class PullClipColors(
    val brand: Brush,
    val audio: Brush,
    val background: Brush,
    val success: Color,
)

val LocalPullClipColors = staticCompositionLocalOf { pullClipColors(darkTheme = false) }

private val BrandBrush = Brush.horizontalGradient(listOf(PullClipPrimary, PullClipSecondary))

private fun pullClipColors(darkTheme: Boolean) = PullClipColors(
    brand = BrandBrush,
    audio = Brush.linearGradient(listOf(PullClipSecondary, PullClipTertiary)),
    background = if (darkTheme) {
        Brush.verticalGradient(listOf(DarkBackground, DarkSurface))
    } else {
        Brush.verticalGradient(listOf(LightBackground, LightSurfaceVariant))
    },
    success = if (darkTheme) SuccessDark else Success,
)

private val PullClipShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
)

@Composable
fun PullClipTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val extra = pullClipColors(darkTheme)
    CompositionLocalProvider(LocalPullClipColors provides extra) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = PullClipTypography,
            shapes = PullClipShapes,
            content = content,
        )
    }
}

/** Shorthand: `PullClipTheme.colors.brand`. */
object PullClipTheme {
    val colors: PullClipColors
        @Composable get() = LocalPullClipColors.current
}
