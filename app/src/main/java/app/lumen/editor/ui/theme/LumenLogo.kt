package app.lumen.editor.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import app.lumen.editor.R

/**
 * The app logo for the current theme: the light tile of logoDartEditor.png on the light theme, the dark tile on the dark one (the launcher icon
 * cannot follow the in-app theme). Decorative: always shown next to the "Dart PhotoEditor" name, so no content description.
 */
@Composable
fun LumenLogo(size: Dp, modifier: Modifier = Modifier) {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    Image(
        painterResource(if (light) R.drawable.lumen_logo_light else R.drawable.lumen_logo_dark),
        contentDescription = null,
        // The drawables are the logo's rounded tile cropped square; clip away the corners' backdrop.
        modifier = modifier.size(size).clip(RoundedCornerShape(22)),
    )
}
