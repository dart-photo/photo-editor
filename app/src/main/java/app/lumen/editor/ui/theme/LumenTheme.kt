package app.lumen.editor.ui.theme

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.luminance

/**
 * The four brand key colours (design system, 2026-12-01): orange #FF9900 is the only primary (filled buttons),
 * mint #00CC99 is the accent on dark, olive #597931 the accent on light (mint is only 2:1 on white), forest #003300 is
 * the text on orange, and #031A0D the dark canvas. UI code uses MaterialTheme.colorScheme roles; these raw values are for
 * the schemes, the brand gradient, and marks drawn ON the photo (handles, selection rings), which stay the same in both
 * themes.
 *
 * Orange text is only 2:1 on a light background, so the light scheme's `primary` (text buttons, selected labels,
 * selection rings) is the accent-text olive #3E5522; orange stays the filled-button colour there via [brandButtonColors].
 */
object Brand {
    val Orange = Color(0xFFFF9900)
    val OrangeLight = Color(0xFFFFAD33)
    val Mint = Color(0xFF00CC99)
    val Olive = Color(0xFF597931)
    val OliveDark = Color(0xFF3E5522)
    val Forest = Color(0xFF003300)
    val ForestNight = Color(0xFF031A0D)

    /** Selection / handle colour for overlays on the photo: bright mint reads on almost any image and is not a skin tone. */
    val Overlay = Mint

    /** Gradients only use shades of one colour: orange on the dark theme, olive (readable as large text) on the light one. */
    val gradientDark: Brush = horizontal(OrangeLight, Orange)
    val gradientLight: Brush = horizontal(Olive, OliveDark)

    /** Spans whatever it paints (the wordmark's own width), left to right. */
    private fun horizontal(from: Color, to: Color): Brush = object : ShaderBrush() {
        override fun createShader(size: Size): Shader =
            LinearGradientShader(Offset.Zero, Offset(size.width, 0f), listOf(from, to))
    }
}

/** The brand gradient for the current theme, for small brand accents such as the wordmark. */
@Composable
fun brandGradient(): Brush =
    if (MaterialTheme.colorScheme.background.luminance() > 0.5f) Brand.gradientLight else Brand.gradientDark

/** Main call-to-action button: orange with forest text (6.6:1) in both themes. */
@Composable
fun brandButtonColors(): ButtonColors =
    ButtonDefaults.buttonColors(containerColor = Brand.Orange, contentColor = Brand.Forest)

// Text/background pairs are at least 4.5:1 in both schemes, on every surface container (primary on background ≈ 7.7:1+).
val DarkColors: ColorScheme = darkColorScheme(
    primary = Brand.Orange,
    onPrimary = Brand.Forest,
    primaryContainer = Color(0xFF4D2E00),
    onPrimaryContainer = Color(0xFFFFE6BF),
    inversePrimary = Brand.OliveDark,
    secondary = Brand.Mint,
    onSecondary = Color(0xFF003D2E),
    secondaryContainer = Color(0xFF00513D),
    onSecondaryContainer = Color(0xFFBFF2E4),
    tertiary = Color(0xFF9BB07A),
    onTertiary = Color(0xFF1F2B11),
    tertiaryContainer = Brand.OliveDark,
    onTertiaryContainer = Color(0xFFDCE5CE),
    background = Brand.ForestNight,
    onBackground = Color(0xFFEEF3EF),
    surface = Brand.ForestNight,
    onSurface = Color(0xFFEEF3EF),
    surfaceVariant = Color(0xFF0A2414),
    onSurfaceVariant = Color(0xFFB5C4B9),
    // Tonal elevation tints the forest canvas with mint, not orange (orange over green turns muddy).
    surfaceTint = Brand.Mint,
    outline = Color(0xFF84988A),
    outlineVariant = Color(0xFF24402E),
    surfaceDim = Brand.ForestNight,
    surfaceBright = Color(0xFF24412F),
    surfaceContainerLowest = Color(0xFF010F07),
    surfaceContainerLow = Color(0xFF072112),
    surfaceContainer = Color(0xFF0A2414),
    surfaceContainerHigh = Color(0xFF112D1C),
    surfaceContainerHighest = Color(0xFF183725),
)

val LightColors: ColorScheme = lightColorScheme(
    primary = Brand.OliveDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE6BF),
    onPrimaryContainer = Color(0xFF4D2E00),
    inversePrimary = Brand.Orange,
    secondary = Color(0xFF00805F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBFF2E4),
    onSecondaryContainer = Color(0xFF003D2E),
    tertiary = Brand.Olive,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE5CE),
    onTertiaryContainer = Color(0xFF1F2B11),
    background = Color(0xFFF7F6F2),
    onBackground = Color(0xFF1C1C1C),
    surface = Color(0xFFF7F6F2),
    onSurface = Color(0xFF1C1C1C),
    surfaceVariant = Color(0xFFE8E6E0),
    // Muted text: the design system's #6E6B66 is 4.7:1 on the canvas but 4.0:1 on the highest container, so one step darker.
    onSurfaceVariant = Color(0xFF625F5A),
    surfaceTint = Brand.OliveDark,
    outline = Color(0xFF7F7C76),
    outlineVariant = Color(0xFFD6D4CE),
    surfaceDim = Color(0xFFE2E0DA),
    surfaceBright = Color(0xFFF7F6F2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F1EC),
    surfaceContainer = Color(0xFFEDEBE6),
    surfaceContainerHigh = Color(0xFFE8E6E0),
    surfaceContainerHighest = Color(0xFFE2E0DA),
)
