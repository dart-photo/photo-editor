package app.lumen.editor.engine

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Transition { Fade, Slide, KenBurns }

/**
 * One photo drawn in a slideshow frame, back to front: [alpha] 0..1, [shiftX] in frame widths (slide),
 * [scale] ≥ 1 and [panX] / [panY] in frame fractions (Ken Burns zoom), applied to a cover-fitted photo.
 */
/** What the preview and the exports draw: photo layers per frame, plus beat effects (none for a plain show). */
interface SlidePlan {
    val frameCount: Int
    fun layersAt(frame: Int): List<SlideLayer>
    fun fxAt(frame: Int): BeatFx = BeatFx()
}

data class SlideLayer(val index: Int, val alpha: Float = 1f, val shiftX: Float = 0f, val scale: Float = 1f, val panX: Float = 0f, val panY: Float = 0f)

/**
 * Frame plan of a photo slideshow (10 §10.6, 13 E4): each photo holds [secondsPerPhoto]; the change to the next
 * photo takes the last [transitionFrames] of its time, so the total is count × seconds. Pure.
 */
class SlideshowTiming(private val count: Int, secondsPerPhoto: Float, private val transition: Transition, fps: Int) : SlidePlan {
    private val framesPerPhoto = max(1, (secondsPerPhoto.coerceIn(0.2f, 60f) * fps.coerceIn(1, 60)).roundToInt())
    override val frameCount = count.coerceAtLeast(0) * framesPerPhoto
    val transitionFrames = max(1, min((TRANSITION_SECONDS * fps.coerceIn(1, 60)).roundToInt(), framesPerPhoto / 2))

    /** Layers of frame [frame] (clamped to the show). */
    override fun layersAt(frame: Int): List<SlideLayer> {
        if (count <= 0) return emptyList()
        val f = frame.coerceIn(0, frameCount - 1)
        val i = f / framesPerPhoto
        val local = f - i * framesPerPhoto
        val changeStart = framesPerPhoto - transitionFrames
        if (i == count - 1 || local < changeStart) return listOf(still(i, f))
        // Never exactly 0 or 1, so the first and last frames of a change differ from the holds around them.
        val p = (local - changeStart + 1).toFloat() / (transitionFrames + 1)
        return when (transition) {
            Transition.Slide -> {
                val s = smooth(p)
                listOf(SlideLayer(i, shiftX = -s), SlideLayer(i + 1, shiftX = 1f - s))
            }
            Transition.Fade -> listOf(SlideLayer(i), SlideLayer(i + 1, alpha = p))
            Transition.KenBurns -> listOf(still(i, f), still(i + 1, f).copy(alpha = p))
        }
    }

    /** Photo [i] alone; with Ken Burns it zooms from 1 to [KEN_BURNS_ZOOM] across all the frames it is visible. */
    private fun still(i: Int, f: Int): SlideLayer {
        if (transition != Transition.KenBurns) return SlideLayer(i)
        val start = i * framesPerPhoto - if (i > 0) transitionFrames else 0
        val end = (i + 1) * framesPerPhoto - 1
        val q = ((f - start).toFloat() / max(1, end - start)).coerceIn(0f, 1f)
        // Alternate the drift so consecutive photos do not all slide the same way.
        val dir = if (i % 2 == 0) 1f else -1f
        return SlideLayer(i, scale = 1f + (KEN_BURNS_ZOOM - 1f) * q, panX = dir * PAN * (q - 0.5f), panY = -dir * PAN * 0.5f * (q - 0.5f))
    }

    private fun smooth(t: Float) = t * t * (3f - 2f * t)

    companion object {
        const val TRANSITION_SECONDS = 0.6f
        const val KEN_BURNS_ZOOM = 1.12f
        private const val PAN = 0.04f

        /** Output size for a long side and width / height ratio; both even (H.264 4:2:0) and at least 2. */
        fun videoSize(longSide: Int, aspect: Float): Pair<Int, Int> {
            val a = if (aspect.isFinite() && aspect > 0f) aspect else 1f
            val l = longSide.coerceAtLeast(2)
            val (w, h) = if (a >= 1f) l to (l / a).roundToInt() else (l * a).roundToInt() to l
            fun even(v: Int) = max(2, v - v % 2)
            return even(w) to even(h)
        }
    }
}
