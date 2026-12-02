package app.lumen.editor.ui.editor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FaceRetouchingNatural
import androidx.compose.material.icons.outlined.FilterCenterFocus
import androidx.compose.material.icons.outlined.FilterFrames
import androidx.compose.material.icons.outlined.Flare
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Healing
import androidx.compose.material.icons.outlined.Height
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lens
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.WbIncandescent
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Icon for each editor tool, by the Tool enum name (also used by the Home tool grid). Material icons, Apache-2.0.
 * Unknown names get a neutral icon so a new tool never crashes the bar.
 */
fun toolIcon(name: String): ImageVector = when (name) {
    "Preset" -> Icons.Outlined.AutoAwesome
    "Crop" -> Icons.Outlined.Crop
    "Adjust" -> Icons.Outlined.Tune
    "Filter" -> Icons.Outlined.PhotoFilter
    "Face" -> Icons.Outlined.Face
    "Makeup" -> Icons.Outlined.FaceRetouchingNatural
    "Hair" -> Icons.Outlined.Waves
    "Body" -> Icons.Outlined.Accessibility
    "FaceRestore" -> Icons.Outlined.AutoFixHigh
    "Cutout" -> Icons.Outlined.ContentCut
    "Bokeh" -> Icons.Outlined.BlurOn
    "Remove" -> Icons.Outlined.CleaningServices
    "Clone" -> Icons.Outlined.Healing
    "Curves" -> Icons.Outlined.ShowChart
    "Color" -> Icons.Outlined.Palette
    "Selective" -> Icons.Outlined.Colorize
    "Local" -> Icons.Outlined.FilterCenterFocus
    "Layers" -> Icons.Outlined.TextFields
    "Paint" -> Icons.Outlined.Brush
    "Mosaic" -> Icons.Outlined.GridOn
    "Effect" -> Icons.Outlined.Flare
    "LightFx" -> Icons.Outlined.WbIncandescent
    "Lens" -> Icons.Outlined.Lens
    "Frame" -> Icons.Outlined.FilterFrames
    "Region" -> Icons.Outlined.Layers
    "Sky" -> Icons.Outlined.Cloud
    "Liquify" -> Icons.Outlined.Gesture
    "Reshape" -> Icons.Outlined.Transform
    "Stretch" -> Icons.Outlined.Height
    "Text" -> Icons.Outlined.Title
    "OldPhoto" -> Icons.Outlined.History
    else -> Icons.Outlined.Tune
}

/** Icon for each tool-bar group, by the ToolGroup enum name. */
fun toolGroupIcon(name: String): ImageVector = when (name) {
    "Presets" -> Icons.Outlined.AutoAwesome
    "Portrait" -> Icons.Outlined.Face
    "Adjust" -> Icons.Outlined.Tune
    "Filters" -> Icons.Outlined.PhotoFilter
    "Background" -> Icons.Outlined.ContentCut
    "Draw" -> Icons.Outlined.Brush
    else -> Icons.Outlined.Gesture
}
