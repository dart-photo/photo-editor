package app.lumen.editor.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ViewZoom

/** Pure maths of [ZoomFrame]: the fitted frame and the layer transform that draws it zoomed (same box as [ViewZoom.box]). */
object ZoomFrameMath {
    /** The largest [aspect] (width / height) frame centred in [w] × [h]; a bad ratio gives a square. */
    fun fit(w: Float, h: Float, aspect: Float): Geometry.Box =
        Geometry.fit(w, h, if (aspect.isFinite() && aspect > 0f) aspect else 1f)

    /** Scale and translation of the frame layer (scaled about its own centre, which is the area's centre). */
    fun layer(z: ViewZoom.State): Triple<Float, Float, Float> = Triple(z.scale, z.panX, z.panY)
}

/** Zoom of one [ZoomFrame]; keep it in a ViewModel or [rememberZoomFrameState]. */
class ZoomFrameState {
    var zoom by mutableStateOf(ViewZoom.State())
    val zoomed: Boolean get() = !zoom.isIdentity
    fun reset() { zoom = ViewZoom.State() }
}

@Composable
fun rememberZoomFrameState(): ZoomFrameState = remember { ZoomFrameState() }

/**
 * A preview frame shared by screens that show a picture of a fixed ratio (slideshow, collage, ID photo): the frame is as
 * large as fits the area for any [aspect], nothing is drawn outside it, and it zooms (1–8×) with two fingers when
 * [pinch] is on and with the + / − / fit [buttons]. [content] is laid out at the frame's unzoomed size, so its own
 * drawing and touch maths stay in frame coordinates. The zoom resets when [aspect] changes.
 */
@Composable
fun ZoomFrame(
    aspect: Float,
    modifier: Modifier = Modifier,
    state: ZoomFrameState = rememberZoomFrameState(),
    pinch: Boolean = true,
    buttons: Boolean = true,
    frameModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    LaunchedEffect(aspect) { state.reset() }
    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        if (w <= 0f || h <= 0f || !w.isFinite() || !h.isFinite()) return@BoxWithConstraints
        val fit = ZoomFrameMath.fit(w, h, aspect)
        val currentFit by rememberUpdatedState(fit)
        val density = LocalDensity.current
        val gestures = if (!pinch) Modifier else Modifier.pointerInput(state) {
            // Seen before the content (Initial pass): only two fingers zoom and pan, so taps and drags reach the content.
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.count { it.pressed } >= 2) {
                        val c = event.calculateCentroid(useCurrent = false)
                        val pan = event.calculatePan()
                        state.zoom = ViewZoom.pinch(currentFit, w, h, state.zoom, c.x, c.y, event.calculateZoom(), pan.x, pan.y)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
        Box(
            Modifier.fillMaxSize()
                .then(if (state.zoomed) Modifier.systemGestureExclusion() else Modifier)
                .then(gestures),
            contentAlignment = Alignment.Center,
        ) {
            val (s, tx, ty) = ZoomFrameMath.layer(state.zoom)
            Box(
                with(density) { Modifier.size(fit.width.toDp(), fit.height.toDp()) }
                    .graphicsLayer { scaleX = s; scaleY = s; translationX = tx; translationY = ty; clip = true }
                    .then(frameModifier),
                content = content,
            )
        }
        if (buttons) ZoomButtons(
            Modifier.align(Alignment.BottomEnd).padding(8.dp),
            zoomed = state.zoomed,
            onStep = { f -> state.zoom = ViewZoom.step(fit, w, h, state.zoom, f) },
            onReset = state::reset,
        )
    }
}

/** Zoom controls over a preview: +, −, and back to fit while zoomed (editor and [ZoomFrame]). */
@Composable
fun ZoomButtons(modifier: Modifier, zoomed: Boolean, onStep: (Float) -> Unit, onReset: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable
        fun btn(label: String, desc: String, onClick: () -> Unit) {
            Surface(
                onClick = onClick,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                shadowElevation = 2.dp,
                modifier = Modifier.size(40.dp).semantics { contentDescription = desc },
            ) {
                Box(contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.titleMedium) }
            }
        }
        btn("+", stringResource(R.string.zoom_in)) { onStep(1.5f) }
        btn("−", stringResource(R.string.zoom_out)) { onStep(1f / 1.5f) }
        if (zoomed) btn("⤢", stringResource(R.string.zoom_fit), onReset)
    }
}
