package coredevices.ring.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import coreapp.ring.generated.resources.Res
import coreapp.ring.generated.resources.gabarito_black
import coreapp.ring.generated.resources.gabarito_bold
import coreapp.ring.generated.resources.gabarito_medium
import org.jetbrains.compose.resources.Font
import theme.CoreAppColorScheme
import theme.currentColorScheme

/**
 * Design tokens scoped to the index feed screens. The shared M3 theme
 * is parameterised for the rest of the app — folding these tokens back
 * into it is a follow-up. New screens read colors via
 * `IndexColors.current` so hex literals stay in this one file.
 */
data class IndexColors(
    val isDark: Boolean,

    // Surfaces
    val surface: Color,
    val surfaceDim: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    /** Bottom sheet background. Deliberately further from [surface] than the container
     *  ramp, so a sheet reads as a separate layer over the screen behind it. */
    val sheetSurface: Color,

    // Foreground / text
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color,
    val scrim: Color,

    // Accent (Pebble red)
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    /** Tinted chip / source-card surface (#FFF1EE light / #2B1512 dark). */
    val redSurface: Color,
    /** Outline for action chips and red-tinted pills. Always the light-pink
     *  #FFDAD4 (matches the prototype's `border: #FFDAD4` for chips). */
    val chipOutline: Color,

    // Status
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
) {
    companion object {
        // Jot: Habigram's palette (bg / card / raised / text / sub), one coral accent.
        val Light = IndexColors(
            isDark = false,
            surface = Color(0xFFF3F3F0),
            surfaceDim = Color(0xFFE9E9E5),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFE9E9E5),
            surfaceContainerHighest = Color(0xFFE2E2DD),
            sheetSurface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF141418),
            onSurfaceVariant = Color(0xFF6E6E78),
            outline = Color(0xFFA6A6AF),
            outlineVariant = Color(0x120A0A0C),
            scrim = Color(0x73000000),
            primary = Color(0xFFF2623E),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFFFE3DA),
            onPrimaryContainer = Color(0xFF4A1405),
            redSurface = Color(0xFFFFF0EA),
            chipOutline = Color(0xFFFFD3C4),
            error = Color(0xFFB3261E),
            errorContainer = Color(0xFFF9DEDC),
            onErrorContainer = Color(0xFF410E0B),
        )

        val Dark = IndexColors(
            isDark = true,
            surface = Color(0xFF0A0A0C),
            surfaceDim = Color(0xFF0A0A0C),
            surfaceContainerLowest = Color(0xFF0A0A0C),
            surfaceContainerLow = Color(0xFF141418),
            surfaceContainer = Color(0xFF141418),
            surfaceContainerHigh = Color(0xFF1E1E24),
            surfaceContainerHighest = Color(0xFF2C2C34),
            sheetSurface = Color(0xFF1E1E24),
            onSurface = Color(0xFFF5F5F7),
            onSurfaceVariant = Color(0xFF9A9AA6),
            outline = Color(0xFF585864),
            outlineVariant = Color(0x0FFFFFFF),
            scrim = Color(0x99000000),
            primary = Color(0xFFFF7A59),
            onPrimary = Color(0xFF0B0B0E),
            primaryContainer = Color(0xFF3A1A10),
            onPrimaryContainer = Color(0xFFFFD3C4),
            redSurface = Color(0xFF24140F),
            chipOutline = Color(0xFF4A2418),
            error = Color(0xFFF2B8B5),
            errorContainer = Color(0xFF8C1D18),
            onErrorContainer = Color(0xFFF9DEDC),
        )

        val Black = Dark
    }
}

val LocalIndexColors = staticCompositionLocalOf<IndexColors> { IndexColors.Light }

object IndexTheme {
    val colors: IndexColors
        @Composable
        @ReadOnlyComposable
        get() = LocalIndexColors.current
}

/**
 * Binds [IndexColors] to the app-level theme setting (Settings → General → App
 * Theme), which resolves Light/Dark/System; only "System" defers to the OS.
 *
 * Provided once per composition root — the ring destinations in `addRingRoutes`
 * and the Index tab — so screens and shared components below just read
 * [IndexTheme]. A nested host would override the outer one.
 */
@Composable
fun IndexThemeHost(content: @Composable () -> Unit) {
    val colors = when (currentColorScheme()) {
        CoreAppColorScheme.Light -> IndexColors.Light
        CoreAppColorScheme.Grey -> IndexColors.Dark
        CoreAppColorScheme.Black -> IndexColors.Black
    }
    val gabarito = FontFamily(
        Font(Res.font.gabarito_medium, FontWeight.Normal),
        Font(Res.font.gabarito_medium, FontWeight.Medium),
        Font(Res.font.gabarito_bold, FontWeight.SemiBold),
        Font(Res.font.gabarito_bold, FontWeight.Bold),
        Font(Res.font.gabarito_black, FontWeight.ExtraBold),
        Font(Res.font.gabarito_black, FontWeight.Black),
    )
    val base = MaterialTheme.typography
    val typography = remember(base, gabarito) { base.withFontFamily(gabarito) }
    CompositionLocalProvider(LocalIndexColors provides colors) {
        MaterialTheme(colorScheme = MaterialTheme.colorScheme, typography = typography, content = content)
    }
}

private fun Typography.withFontFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IndexTheme.toggleButtonColors() = ToggleButtonDefaults.toggleButtonColors(
    containerColor = colors.surfaceContainerLow,
    checkedContainerColor = colors.primaryContainer,
    contentColor = colors.onSurfaceVariant,
    checkedContentColor = colors.onPrimaryContainer
)