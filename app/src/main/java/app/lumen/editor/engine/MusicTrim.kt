package app.lumen.editor.engine

import kotlin.math.max
import kotlin.math.min

/** Which part of a song the slideshow uses: a window of 5 s – 2 min, kept inside the song. Pure. */
object MusicTrim {
    const val MIN_SECONDS = 5f
    const val MAX_SECONDS = 120f

    data class Window(val start: Float, val length: Float) {
        val end: Float get() = start + length
    }

    fun default(duration: Float): Window = clamp(0f, MAX_SECONDS, duration)

    /** [start] / [length] limited to the song of [duration] seconds; a song shorter than 5 s is used whole. */
    fun clamp(start: Float, length: Float, duration: Float): Window {
        val d = max(0f, duration)
        val len = length.coerceIn(min(MIN_SECONDS, d), min(MAX_SECONDS, d))
        return Window(start.coerceIn(0f, d - len), len)
    }

    /**
     * The window from the two handles of a range slider at [start] and [end]. When the range is too long or too short,
     * the handle that was not dragged follows ([movedEnd] says which one was).
     */
    fun fromRange(start: Float, end: Float, duration: Float, movedEnd: Boolean): Window {
        val len = (end - start).coerceIn(MIN_SECONDS, MAX_SECONDS)
        return if (movedEnd) clamp(end - len, len, duration) else clamp(start, len, duration)
    }

    /** [n] bars for a waveform: the loudest peak of each group, scaled so the loudest bar is 1. */
    fun bars(peaks: FloatArray, n: Int): FloatArray {
        if (peaks.isEmpty() || n <= 0) return FloatArray(max(n, 0))
        val out = FloatArray(n) { k ->
            val a = k * peaks.size / n
            val b = max(a + 1, (k + 1) * peaks.size / n).coerceAtMost(peaks.size)
            var m = 0f
            for (i in a until b) m = max(m, peaks[i])
            m
        }
        val top = out.max()
        if (top > 0f) for (i in out.indices) out[i] /= top
        return out
    }

    /** "m:ss". */
    fun label(seconds: Float): String {
        val s = max(0, seconds.toInt())
        return "%d:%02d".format(s / 60, s % 60)
    }
}
