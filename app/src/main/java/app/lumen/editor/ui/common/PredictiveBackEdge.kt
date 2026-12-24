package app.lumen.editor.ui.common

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

/**
 * Reusable predictive-back navigation handler with live edge arrow feedback.
 * - Shows a directional arrow pill on the exact physical edge the user swipes from (left or right).
 * - Dragging back cancels the gesture cleanly and retracts the arrow without navigating away.
 * - Swipes starting inside [blockRegion] (window coordinates, e.g. an active drawing or zoomed preview area)
 *   are ignored even beyond Android's 200dp systemGestureExclusion limit.
 */
@Composable
fun PredictiveBackOverlay(
    enabled: Boolean = true,
    blockRegion: Rect? = null,
    onBack: () -> Unit,
) {
    val currentBlock by rememberUpdatedState(blockRegion)
    val currentOnBack by rememberUpdatedState(onBack)
    var active by remember { mutableStateOf(false) }
    var rawProgress by remember { mutableFloatStateOf(0f) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = enabled) { flow ->
        var blocked: Boolean? = null
        try {
            flow.collect { event ->
                if (blocked == null) {
                    val region = currentBlock
                    blocked = region != null && region.contains(Offset(event.touchX, event.touchY))
                }
                if (blocked == true) return@collect
                active = true
                swipeEdge = event.swipeEdge
                rawProgress = event.progress.coerceIn(0f, 1f)
            }
            val wasBlocked = blocked == true
            active = false
            rawProgress = 0f
            if (!wasBlocked) currentOnBack()
        } catch (_: CancellationException) {
            // User reversed the drag to cancel back navigation.
            active = false
            rawProgress = 0f
        }
    }

    val progress by animateFloatAsState(
        targetValue = if (active) rawProgress else 0f,
        animationSpec = tween(durationMillis = if (active) 0 else 160),
        label = "predictive_back_progress",
    )
    if (progress <= 0.01f) return

    val fromLeft = swipeEdge != BackEventCompat.EDGE_RIGHT
    val density = LocalDensity.current
    val basePx = with(density) { 28.dp.toPx() }
    val slidePx = with(density) { 44.dp.toPx() }
    val xOffset = if (fromLeft) (-basePx + progress * slidePx).roundToInt() else (basePx - progress * slidePx).roundToInt()

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .align(if (fromLeft) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight)
                .absoluteOffset { IntOffset(xOffset, 0) }
                .scale(0.82f + 0.28f * progress)
                .alpha((progress * 2.2f).coerceIn(0f, 1f))
                .size(44.dp)
                .shadow(6.dp, CircleShape)
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (fromLeft) Icons.AutoMirrored.Rounded.ArrowBack else Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = if (progress >= 0.85f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
