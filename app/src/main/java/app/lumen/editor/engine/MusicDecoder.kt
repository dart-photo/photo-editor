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
 * One music file decoded for the slideshow: 16-bit little-endian interleaved PCM in [pcm] (at most 2 channels) and a mono
 * copy for beat tracking, both at [sampleRate].
 */
class DecodedMusic(val pcm: File, val sampleRate: Int, val channels: Int, val frames: Long, val mono: FloatArray) {
    val seconds: Float get() = frames.toFloat() / sampleRate
}

/**
 * Decodes the first [MAX_SECONDS] of any audio file Android can play (MP3, AAC/M4A, OGG, FLAC, WAV…). Two minutes cover
 * the longest show (20 photos × 6 s); past the end the beat timing continues at the song's tempo.
 */
object MusicDecoder {
    const val MAX_SECONDS = 120
    private const val TIMEOUT_US = 10_000L

    fun decode(context: Context, uri: Uri, pcm: File, onProgress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): DecodedMusic {
        val ex = MediaExtractor()
        ex.setDataSource(context, uri, null)
        var codec: MediaCodec? = null
        try {
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: error("no audio track")
            ex.selectTrack(track)
            val format = ex.getTrackFormat(track)
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            val limitUs = MAX_SECONDS * 1_000_000L
            val span = if (durationUs > 0) minOf(durationUs, limitUs) else limitUs
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var float = false
            var mono = FloatArray(rate * 30)
            var frames = 0L
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            pcm.outputStream().buffered(1 shl 16).use { out ->
                var bytes = ByteArray(0)
                while (true) {
                    if (cancelled()) error("cancelled")
                    if (!inputDone) {
                        val i = c.dequeueInputBuffer(TIMEOUT_US)
                        if (i >= 0) {
                            val n = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                            if (n < 0 || ex.sampleTime > limitUs) {
                                c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                c.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                                onProgress((ex.sampleTime.toFloat() / span).coerceIn(0f, 1f))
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
                        val buf = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        val outCh = minOf(channels, 2)
                        val n = if (float) info.size / 4 / channels else info.size / 2 / channels
                        val keep = minOf(n.toLong(), rate.toLong() * MAX_SECONDS - frames).toInt().coerceAtLeast(0)
                        if (bytes.size < keep * outCh * 2) bytes = ByteArray(keep * outCh * 2)
                        if (mono.size < frames + keep) mono = mono.copyOf(maxOf(mono.size * 2, (frames + keep).toInt()))
                        val fb = if (float) buf.asFloatBuffer() else null
                        val sb = if (float) null else buf.asShortBuffer()
                        var p = 0
                        for (k in 0 until keep) {
                            var sum = 0f
                            for (ch in 0 until channels) {
                                val v = if (fb != null) fb.get(k * channels + ch).coerceIn(-1f, 1f) else sb!!.get(k * channels + ch) / 32768f
                                sum += v
                                if (ch < outCh) {
                                    val s = (v * 32767f).toInt()
                                    bytes[p++] = s.toByte(); bytes[p++] = (s shr 8).toByte()
                                }
                            }
                            mono[(frames + k).toInt()] = sum / channels
                        }
                        out.write(bytes, 0, p)
                        frames += keep
                        c.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || frames >= rate.toLong() * MAX_SECONDS) break
                    }
                }
            }
            if (frames == 0L) error("no audio decoded")
            return DecodedMusic(pcm, rate, minOf(channels, 2), frames, mono.copyOf(frames.toInt()))
        } finally {
            codec?.let { runCatching { it.stop() }; it.release() }
            ex.release()
        }
    }
}
