package app.lumen.editor.engine

/** Small PCM helpers for the slideshow music: 16-bit interleaved samples to mono float, and the end fade. */
object MusicPcm {
    /** The first [count] samples of interleaved [pcm] with [channels] channels, averaged to mono in -1..1. */
    fun toMono(pcm: ShortArray, count: Int, channels: Int): FloatArray {
        val c = channels.coerceAtLeast(1)
        val frames = count / c
        return FloatArray(frames) { f ->
            var s = 0
            for (k in 0 until c) s += pcm[f * c + k]
            s.toFloat() / c / 32768f
        }
    }

    /** Gain of frame [index] of a clip of [total] frames whose last [fade] frames ramp linearly down to silence. */
    fun fadeGain(index: Long, total: Long, fade: Long): Float {
        if (index >= total) return 0f
        val f = fade.coerceIn(1, total)
        val left = total - index
        return if (left >= f) 1f else left.toFloat() / f
    }

    /** Gain of frame [index] when the first [fade] frames ramp up from silence (a clip that starts mid-song). */
    fun fadeInGain(index: Long, fade: Long): Float = if (fade <= 0) 1f else minOf(1f, (index + 1).toFloat() / fade)
}
