package app.lumen.editor.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Color

/**
 * Brand colours sampled from the Lumen logo (logo.png): cyan, blue, violet and magenta aperture blades on deep navy.
 * UI code uses MaterialTheme.colorScheme roles; these raw values are for the schemes, the brand gradient, and marks
 * drawn ON the photo (handles, selection rings), which must stay the same in both themes.
 */
object Brand {
    val Cyan = Color(0xFF42D0FD)
    val Blue = Color(0xFF2E6BFF)
    val Violet = Color(0xFF6A3CF5)
    val Magenta = Color(0xFFB44CF0)
    val Pink = Color(0xFFEA70C6)
    val Navy = Color(0xFF070818)

    /** Selection / handle colour for overlays on the photo: bright cyan reads on almost any image. */
    val Overlay = Cyan

    /** The logo's blade sweep across whatever it paints (the wordmark's own width), for small brand accents. */
    val gradient: Brush = object : ShaderBrush() {
        override fun createShader(size: Size): Shader =
            LinearGradientShader(Offset.Zero, Offset(size.width, 0f), listOf(Cyan, Blue, Violet, Magenta))
    }
}

// Text/background pairs are at least 4.5:1 in both schemes (primary on surface ≈ 7:1).
val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFA98BFF),
    onPrimary = Color(0xFF1E0A5C),
    primaryContainer = Color(0xFF4B2BC7),
    onPrimaryContainer = Color(0xFFE8DEFF),
    inversePrimary = Color(0xFF5B2EE8),
    secondary = Brand.Cyan,
    onSecondary = Color(0xFF00344A),
    secondaryContainer = Color(0xFF004C6B),
    onSecondaryContainer = Color(0xFFC3EEFF),
    tertiary = Brand.Pink,
    onTertiary = Color(0xFF4A0A3A),
    tertiaryContainer = Color(0xFF7A2364),
    onTertiaryContainer = Color(0xFFFFD8EE),
    background = Brand.Navy,
    onBackground = Color(0xFFE6E6F5),
    surface = Brand.Navy,
    onSurface = Color(0xFFE6E6F5),
    surfaceVariant = Color(0xFF1E2038),
    onSurfaceVariant = Color(0xFFC3C4DD),
    surfaceTint = Color(0xFFA98BFF),
    outline = Color(0xFF8E90AE),
    outlineVariant = Color(0xFF34365A),
    surfaceDim = Brand.Navy,
    surfaceBright = Color(0xFF2A2C48),
    surfaceContainerLowest = Color(0xFF04050F),
    surfaceContainerLow = Color(0xFF0D0F24),
    surfaceContainer = Color(0xFF12142B),
    surfaceContainerHigh = Color(0xFF1A1C36),
    surfaceContainerHighest = Color(0xFF232541),
)

val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF5B2EE8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE7DEFF),
    onPrimaryContainer = Color(0xFF1D0763),
    inversePrimary = Color(0xFFA98BFF),
    secondary = Color(0xFF006A8E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC4EBFF),
    onSecondaryContainer = Color(0xFF001E2C),
    tertiary = Color(0xFFA0307F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFD8EE),
    onTertiaryContainer = Color(0xFF3A0030),
    background = Color(0xFFFBF8FF),
    onBackground = Color(0xFF1B1B2A),
    surface = Color(0xFFFBF8FF),
    onSurface = Color(0xFF1B1B2A),
    surfaceVariant = Color(0xFFE4E1F2),
    onSurfaceVariant = Color(0xFF474659),
    surfaceTint = Color(0xFF5B2EE8),
    outline = Color(0xFF777689),
    outlineVariant = Color(0xFFC8C5D9),
    surfaceDim = Color(0xFFDCD9E6),
    surfaceBright = Color(0xFFFBF8FF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF5F2FD),
    surfaceContainer = Color(0xFFEFECF8),
    surfaceContainerHigh = Color(0xFFE9E6F3),
    surfaceContainerHighest = Color(0xFFE3E0ED),
)
