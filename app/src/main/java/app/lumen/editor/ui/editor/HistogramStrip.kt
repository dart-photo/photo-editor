package app.lumen.editor.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.Histogram
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.model.EditState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.MaterialTheme
import app.lumen.editor.R

private const val DEBOUNCE_MS = 250L
private const val RENDER_SIDE = 256
private const val CLIP_WARN = 0.005f

/** Live luminance/RGB histogram of the edited preview. */
@Composable
fun HistogramStrip(previewView: PreviewView, state: EditState, modifier: Modifier = Modifier) {
    var hist by remember { mutableStateOf<Histogram?>(null) }
    // One lock per strip: a render that outlives its cancelled effect still finishes before the next starts.
    val renderLock = remember { Mutex() }

    LaunchedEffect(state) {
        delay(DEBOUNCE_MS) // sliders emit many states; only the last one in a burst reaches the render
        renderLock.withLock {
            // NonCancellable: the GL job is already queued, so we must still receive and recycle its bitmap.
            val result = withContext(NonCancellable) {
                // GL not ready (or render failed): keep the previous histogram.
                val bmp = runCatching { previewView.render(null, RENDER_SIDE) }.getOrNull() ?: return@withContext null
                try {
                    withContext(Dispatchers.Default) {
                        val px = IntArray(bmp.width * bmp.height)
                        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                        Histogram.of(px)
                    }
                } finally {
                    bmp.recycle()
                }
            }
            if (result != null) hist = result
        }
    }

    val h = hist
    val histogramDescription = stringResource(R.string.core_histogram)
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.height(56.dp).semantics { contentDescription = histogramDescription }) {
        if (h == null || h.total == 0) return@Canvas
        // Bins 0 and 255 are excluded from the scale so clipped pixels do not flatten the rest.
        // Square-root scale: one tall spike (a white sky) would otherwise flatten everything else.
        val peak = (1..254).maxOf { maxOf(h.luma[it], h.r[it], h.g[it], h.b[it]) }.coerceAtLeast(1)

        val area = Path().apply {
            moveTo(0f, size.height)
            for (i in 0..255) lineTo(size.width * i / 255f, size.height - size.height * kotlin.math.sqrt(h.luma[i].coerceAtMost(peak).toFloat() / peak))
            lineTo(size.width, size.height)
            close()
        }
        drawPath(area, ink.copy(alpha = 0.35f))
        channelLine(h.r, peak, Color.Red.copy(alpha = 0.6f))
        channelLine(h.g, peak, Color.Green.copy(alpha = 0.6f))
        channelLine(h.b, peak, Color(0xFF4DA3FF).copy(alpha = 0.6f))

        val tri = 8.dp.toPx()
        if (h.clippedShadows > CLIP_WARN) drawPath(corner(0f, tri, 1f), ink)
        if (h.clippedHighlights > CLIP_WARN) drawPath(corner(size.width, tri, -1f), ink)
    }
}

private fun DrawScope.channelLine(bins: IntArray, peak: Int, color: Color) {
    val path = Path()
    for (i in 0..255) {
        val x = size.width * i / 255f
        val y = size.height - size.height * kotlin.math.sqrt(bins[i].coerceAtMost(peak).toFloat() / peak)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color, style = Stroke(width = 1.dp.toPx()))
}

/** Small corner triangle at the top; [dir] is +1 for the left corner, -1 for the right. */
private fun corner(x: Float, size: Float, dir: Float): Path = Path().apply {
    moveTo(x, 0f)
    lineTo(x + dir * size, 0f)
    lineTo(x, size)
    close()
}
