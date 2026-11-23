package app.lumen.editor.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.nio.ByteOrder

/**
 * One music clip decoded for the slideshow: 16-bit little-endian interleaved PCM in [pcm] (at most 2 channels) and a mono
 * copy for beat tracking, both at [sampleRate]. [startSeconds] is where the clip starts in the song.
 */
class DecodedMusic(val pcm: File, val sampleRate: Int, val channels: Int, val frames: Long, val mono: FloatArray, val startSeconds: Float = 0f) {
    val seconds: Float get() = frames.toFloat() / sampleRate
}

/**
 * A whole song at a glance: its length, the loudest sample of every 1/[MusicDecoder.PEAKS_PER_SECOND] s (waveform), and
 * a mono copy of its first [MusicDecoder.MAX_ANALYSE_SECONDS] at [monoRate] for beat tracking.
 */
class MusicOverview(val seconds: Float, val peaks: FloatArray, val mono: FloatArray, val monoRate: Int)

/** Decodes audio files Android can play (MP3, AAC/M4A, OGG, FLAC, WAV…) with MediaExtractor + MediaCodec. */
object MusicDecoder {
    /** Longest clip the slideshow decodes: a one-minute video can end a little past 60 s, on its last beat. */
    const val MAX_SECONDS = 65
    /** How much of a song gets beat-tracked (and so can be chosen). */
    const val MAX_ANALYSE_SECONDS = 240
    /** Longest song the overview reads. */
    const val MAX_OVERVIEW_SECONDS = 20 * 60
    const val PEAKS_PER_SECOND = 10
    private const val TIMEOUT_US = 10_000L

    /** The song's length and loudness peaks (first 20 minutes) and its mono samples for beat tracking. */
    fun overview(context: Context, uri: Uri, onProgress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): MusicOverview {
        var peaks = FloatArray(PEAKS_PER_SECOND * 300)
        var bucket = 1
        var frames = 0L
        var rate = 0
        var cur = 0f
        // Mono for the beat tracker at half rate for 32 kHz and up (pairs averaged): half the memory, and the model only
        // looks up to 11 kHz anyway.
        var halve = false
        var mono = FloatArray(0)
        var monoN = 0
        var monoMax = 0
        var pair = 0f
        run(context, uri, 0f, MAX_OVERVIEW_SECONDS.toFloat(), onProgress, cancelled, onFormat = { r, _ ->
            rate = r
            bucket = maxOf(1, r / PEAKS_PER_SECOND)
            halve = r >= 32000
            monoMax = (if (halve) r / 2 else r) * MAX_ANALYSE_SECONDS
            mono = FloatArray(minOf(monoMax, (if (halve) r / 2 else r) * 60))
        }) { _, _, m ->
            val a = if (m < 0f) -m else m
            if (a > cur) cur = a
            if (monoN < monoMax) {
                if (!halve || frames % 2 == 1L) {
                    if (monoN >= mono.size) mono = mono.copyOf(minOf(monoMax, mono.size * 2))
                    mono[monoN++] = if (halve) (pair + m) * 0.5f else m
                } else pair = m
            }
            frames++
            if (frames % bucket == 0L) {
                val i = (frames / bucket - 1).toInt()
                if (i >= peaks.size) peaks = peaks.copyOf(peaks.size * 2)
                peaks[i] = cur
                cur = 0f
            }
        }
        if (rate == 0 || frames == 0L) error("no audio decoded")
        return MusicOverview(frames.toFloat() / rate, peaks.copyOf((frames / bucket).toInt()), mono.copyOf(monoN), if (halve) rate / 2 else rate)
    }

    /** Decodes [lengthSeconds] (at most [MAX_SECONDS]) from [startSeconds] of the song into [pcm]. */
    fun decode(
        context: Context,
        uri: Uri,
        pcm: File,
        startSeconds: Float = 0f,
        lengthSeconds: Float = MAX_SECONDS.toFloat(),
        onProgress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): DecodedMusic {
        var rate = 0
        var channels = 1
        var mono = FloatArray(44100 * 30)
        var frames = 0
        pcm.outputStream().buffered(1 shl 16).use { out ->
            val two = ByteArray(4)
            run(context, uri, startSeconds, minOf(lengthSeconds, MAX_SECONDS.toFloat()), onProgress, cancelled, onFormat = { r, c -> rate = r; channels = minOf(c, 2) }) { l, r, m ->
                if (frames >= mono.size) mono = mono.copyOf(mono.size * 2)
                mono[frames++] = m
                val a = (l * 32767f).toInt()
                two[0] = a.toByte(); two[1] = (a shr 8).toByte()
                if (channels == 2) {
                    val b = (r * 32767f).toInt()
                    two[2] = b.toByte(); two[3] = (b shr 8).toByte()
                    out.write(two, 0, 4)
                } else out.write(two, 0, 2)
            }
        }
        if (frames == 0) error("no audio decoded")
        return DecodedMusic(pcm, rate, channels, frames.toLong(), mono.copyOf(frames), startSeconds)
    }

    /**
     * Decodes [lengthSeconds] from [startSeconds] and calls [onFrame] for every sample frame with the first two channels
     * (the second repeats the first for mono) and their mono mix, all in -1..1. [onFormat] gets the rate and channel count
     * before the first frame.
     */
    private fun run(
        context: Context,
        uri: Uri,
        startSeconds: Float,
        lengthSeconds: Float,
        onProgress: (Float) -> Unit,
        cancelled: () -> Boolean,
        onFormat: (Int, Int) -> Unit,
        onFrame: (Float, Float, Float) -> Unit,
    ) {
        val ex = MediaExtractor()
        ex.setDataSource(context, uri, null)
        var codec: MediaCodec? = null
        try {
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: error("no audio track")
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val startUs = (startSeconds * 1_000_000L).toLong().coerceAtLeast(0L)
            val endUs = startUs + (lengthSeconds * 1_000_000L).toLong()
            if (startUs > 0) ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var float = false
            var announced = false
            var inputDone = false
            var emitted = 0L
            val maxFrames = { (lengthSeconds.toDouble() * rate).toLong() }
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (cancelled()) error("cancelled")
                if (!inputDone) {
                    val i = c.dequeueInputBuffer(TIMEOUT_US)
                    if (i >= 0) {
                        val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        if (n < 0 || ex.sampleTime > endUs) {
                            c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            onProgress(((ex.sampleTime - startUs).toFloat() / (endUs - startUs)).coerceIn(0f, 1f))
                            ex.advance()
                        }
                    }
                }
                val o = c.dequeueOutputBuffer(info, TIMEOUT_US)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = c.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    if (!announced) { onFormat(rate, channels); announced = true }
                    val buf = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                    buf.position(info.offset); buf.limit(info.offset + info.size)
                    val n = if (float) info.size / 4 / channels else info.size / 2 / channels
                    // After a seek the decoder starts at the previous sync point: drop the frames before the start.
                    val skip = if (info.presentationTimeUs >= startUs) 0 else ((startUs - info.presentationTimeUs) * rate / 1_000_000L).toInt().coerceAtMost(n)
                    val keep = minOf((n - skip).toLong(), maxFrames() - emitted).toInt().coerceAtLeast(0)
                    val fb = if (float) buf.asFloatBuffer() else null
                    val sb = if (float) null else buf.asShortBuffer()
                    for (k in skip until skip + keep) {
                        var sum = 0f
                        var l = 0f
                        var r = 0f
                        for (ch in 0 until channels) {
                            val v = if (fb != null) fb.get(k * channels + ch).coerceIn(-1f, 1f) else sb!!.get(k * channels + ch) / 32768f
                            sum += v
                            if (ch == 0) l = v else if (ch == 1) r = v
                        }
                        onFrame(l, if (channels >= 2) r else l, sum / channels)
                    }
                    emitted += keep
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || emitted >= maxFrames()) break
                }
            }
        } finally {
            codec?.let { runCatching { it.stop() }; it.release() }
            ex.release()
        }
    }
}
