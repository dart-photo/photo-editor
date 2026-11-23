package app.lumen.editor.engine

import kotlin.math.max
import kotlin.math.min

/**
 * Which part of a song the slideshow uses: a window as long as the video (at most a minute), slid along the song like
 * CapCut's music trimmer. Pure.
 */
object MusicTrim {
    data class Window(val start: Float, val length: Float) {
        val end: Float get() = start + length
    }

    /** The first [length] seconds; a song shorter than the video is used whole. */
    fun default(duration: Float, length: Float): Window = clamp(0f, length, duration)

    fun clamp(start: Float, length: Float, duration: Float): Window {
        val d = max(0f, duration)
        val len = min(max(0f, length), d)
        return Window(start.coerceIn(0f, d - len), len)
    }

    /** The window moved by [seconds] (dragging the waveform), kept inside the song. */
    fun drag(w: Window, seconds: Float, duration: Float): Window = clamp(w.start + seconds, w.length, duration)

    /** The window for a new video [length], keeping its start when the song allows. */
    fun resize(w: Window, length: Float, duration: Float): Window = clamp(w.start, length, duration)

    /** [times] (seconds in the song) that fall inside [w], measured from its start. */
    fun clip(times: FloatArray, w: Window): FloatArray = times.filter { it >= w.start && it < w.end }.map { it - w.start }.toFloatArray()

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
