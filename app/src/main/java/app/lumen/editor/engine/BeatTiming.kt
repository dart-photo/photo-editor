package app.lumen.editor.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Beat effect of a music slideshow (CapCut-style): what happens on each beat. */
enum class BeatStyle { Cuts, Punch, Shake, Glitch, Flash, Mix }

/** Per-frame extras drawn after the photo: [rgbSplit] (fraction of the width) and a white [flash] 0..1. */
data class BeatFx(val rgbSplit: Float = 0f, val flash: Float = 0f)

data class BeatFrame(val layer: SlideLayer, val fx: BeatFx)

/**
 * Music slideshow timing: photos change on beats, each holding the beat count (1, 2, 4 or 8) nearest to
 * [secondsPerPhoto]; the first photo starts at 0 and also holds the intro. Each beat sends a short pulse that drives the
 * [style] (zoom punch, shake, RGB split, flash; stronger on cuts and downbeats). Without beats the timing is even.
 * With [totalSeconds] the photos instead share the beats of that length (cuts still on beats). Past the last detected
 * beat the median beat period continues. Pure and deterministic.
 */
class BeatTiming(
    private val count: Int,
    beats: FloatArray,
    private val downbeats: FloatArray,
    val musicSeconds: Float,
    secondsPerPhoto: Float,
    private val style: BeatStyle,
    private val fps: Int,
    /** Wanted video length: the photos share round(length / beat) beats, so the show ends on a beat near it. */
    totalSeconds: Float? = null,
) : SlidePlan {
    private val period: Float = if (beats.size >= 2) {
        beats.toList().zipWithNext { a, b -> b - a }.sorted().let { it[it.size / 2] }.coerceIn(0.2f, 2f)
    } else 0f

    /** Beats per photo: 1, 2, 4 or 8, nearest to the wanted seconds, lowered while the music has too few beats. */
    val beatsPerPhoto: Int
    /** Start time of each photo, seconds. */
    val cuts: FloatArray
    val seconds: Float
    private val allBeats: FloatArray

    init {
        val n = count.coerceAtLeast(0)
        if (totalSeconds != null && n > 0) {
            val total = totalSeconds.coerceAtLeast(0.2f * n)
            if (period == 0f) {
                beatsPerPhoto = 0
                cuts = FloatArray(n) { it * total / n }
                seconds = total
                allBeats = FloatArray(0)
            } else {
                // End on the beat nearest the wanted length (at least one beat per photo) and spread those beats over the
                // photos, cutting on the nearest beat.
                val size = maxOf(beats.size, n + 1, Math.round(total / period) + 2)
                val ext = FloatArray(size) { i -> if (i < beats.size) beats[i] else beats.last() + (i - beats.size + 1) * period }
                var beatsTotal = n
                for (i in n until ext.size) if (kotlin.math.abs(ext[i] - total) < kotlin.math.abs(ext[beatsTotal] - total)) beatsTotal = i
                beatsPerPhoto = maxOf(1, Math.round(beatsTotal.toFloat() / n))
                allBeats = ext
                cuts = FloatArray(n) { i -> if (i == 0) 0f else ext[Math.round(i.toFloat() * beatsTotal / n)] }
                seconds = ext[beatsTotal]
            }
        } else if (period == 0f || n == 0) {
            val s = secondsPerPhoto.coerceIn(0.2f, 60f)
            beatsPerPhoto = 0
            cuts = FloatArray(n) { it * s }
            seconds = n * s
            allBeats = FloatArray(0)
        } else {
            var k = listOf(1, 2, 4, 8).minBy { abs(it * period - secondsPerPhoto) }
            while (k > 1 && n * k >= beats.size) k /= 2
            beatsPerPhoto = k
            val need = n * k + 1
            // Extend past the last detected beat with the median period.
            val ext = FloatArray(max(need, beats.size)) { i -> if (i < beats.size) beats[i] else beats.last() + (i - beats.size + 1) * period }
            allBeats = ext
            cuts = FloatArray(n) { i -> if (i == 0) 0f else ext[i * k] }
            seconds = ext[n * k]
        }
    }

    override val frameCount: Int get() = (seconds * fps).toInt()

    override fun layersAt(frame: Int): List<SlideLayer> = if (count <= 0) emptyList() else listOf(frameAt(frame).layer)
    override fun fxAt(frame: Int): BeatFx = frameAt(frame).fx

    private fun photoAt(t: Float): Int {
        var i = 0
        while (i + 1 < cuts.size && t >= cuts[i + 1]) i++
        return i
    }

    private fun isCut(b: Float) = cuts.any { abs(it - b) < 1e-4f && it > 0f }
    private fun isDown(b: Float) = downbeats.any { abs(it - b) < 0.03f }

    fun frameAt(frame: Int): BeatFrame {
        val t = frame.toFloat() / fps
        val index = photoAt(t)
        // Most recent beat at or before t, and how strong its pulse still is.
        var bi = -1
        for (i in allBeats.indices) { if (allBeats[i] <= t + 1e-4f) bi = i else break }
        if (style == BeatStyle.Cuts || bi < 0) return BeatFrame(SlideLayer(index), BeatFx())
        val b = allBeats[bi]
        val env = exp(-(t - b) / PULSE).let { if (t - b > 0.6f) 0f else it }
        val strength = when {
            isCut(b) -> 1f
            isDown(b) -> 0.75f
            else -> 0.5f
        }
        val e = env * strength
        // Shake direction changes every frame but is fixed by (beat, frame), so an export repeats exactly.
        val sx = sin(frame * 2.7f + bi * 1.3f)
        val sy = cos(frame * 3.3f + bi * 0.7f)
        var scale = 1f; var panX = 0f; var panY = 0f; var split = 0f; var flash = 0f
        when (style) {
            BeatStyle.Punch -> scale = 1f + 0.1f * e
            BeatStyle.Shake -> { scale = 1.06f; panX = 0.025f * e * sx; panY = 0.025f * e * sy }
            BeatStyle.Glitch -> { scale = 1f + 0.02f * e; split = 0.015f * e; panX = 0.01f * e * sx }
            BeatStyle.Flash -> { flash = if (isCut(b)) 0.85f * env else 0f; scale = 1f + 0.03f * e }
            BeatStyle.Mix -> {
                scale = 1f + 0.08f * e
                if (isDown(b) || isCut(b)) { panX = 0.015f * e * sx; panY = 0.015f * e * sy; split = 0.008f * e }
                if (isCut(b)) flash = 0.5f * env
            }
            BeatStyle.Cuts -> Unit
        }
        return BeatFrame(SlideLayer(index, scale = scale, panX = panX, panY = panY), BeatFx(split, flash))
    }

    private companion object {
        /** Pulse decay, seconds: a sharp hit that has mostly gone after a quarter of a beat at 120 BPM. */
        const val PULSE = 0.12f
    }
}
