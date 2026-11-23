package app.lumen.editor.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import java.io.DataInputStream

/** Encoded AAC samples ready for MediaMuxer, with the format to add the track with. */
class EncodedAudio(val format: MediaFormat, val samples: List<Sample>) {
    class Sample(val data: ByteArray, val ptsUs: Long, val flags: Int)
}

/** The slideshow's sound: the decoded clip cut to the video length with a fade-out (and a fade-in mid-song), encoded as AAC-LC. */
object MusicTrack {
    private const val TIMEOUT_US = 10_000L
    const val FADE_SECONDS = 1f
    /** Fade-in when the clip starts mid-song, so it does not open with a click. */
    const val FADE_IN_SECONDS = 0.3f

    fun encode(music: DecodedMusic, seconds: Float, cancelled: () -> Boolean = { false }): EncodedAudio {
        val rate = music.sampleRate
        val ch = music.channels
        val total = minOf(music.frames, (seconds * rate).toLong())
        val fade = (FADE_SECONDS * rate).toLong()
        val fadeIn = if (music.startSeconds > 0f) (FADE_IN_SECONDS * rate).toLong() else 0L
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, ch).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000 * ch)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 16)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val samples = ArrayList<EncodedAudio.Sample>()
        var outFormat: MediaFormat? = null
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val info = MediaCodec.BufferInfo()
            DataInputStream(music.pcm.inputStream().buffered(1 shl 16)).use { input ->
                var frame = 0L
                var inputDone = false
                val bytesPerFrame = 2 * ch
                var raw = ByteArray(0)
                while (true) {
                    if (cancelled()) error("cancelled")
                    if (!inputDone) {
                        val i = codec.dequeueInputBuffer(TIMEOUT_US)
                        if (i >= 0) {
                            val buf = codec.getInputBuffer(i)!!
                            val n = minOf((buf.capacity() / bytesPerFrame).toLong(), total - frame).toInt()
                            if (n <= 0) {
                                codec.queueInputBuffer(i, 0, 0, frame * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                if (raw.size < n * bytesPerFrame) raw = ByteArray(n * bytesPerFrame)
                                input.readFully(raw, 0, n * bytesPerFrame)
                                // Apply the end fade in place (16-bit little endian).
                                for (k in 0 until n) {
                                    val g = MusicPcm.fadeGain(frame + k, total, fade) * MusicPcm.fadeInGain(frame + k, fadeIn)
                                    if (g >= 1f) continue
                                    for (c in 0 until ch) {
                                        val p = (k * ch + c) * 2
                                        val s = ((raw[p].toInt() and 0xFF) or (raw[p + 1].toInt() shl 8)).toShort()
                                        val v = (s * g).toInt()
                                        raw[p] = v.toByte(); raw[p + 1] = (v shr 8).toByte()
                                    }
                                }
                                buf.clear(); buf.put(raw, 0, n * bytesPerFrame)
                                codec.queueInputBuffer(i, 0, n * bytesPerFrame, frame * 1_000_000L / rate, 0)
                                frame += n
                            }
                        }
                    }
                    val o = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        outFormat = codec.outputFormat
                    } else if (o >= 0) {
                        val buf = codec.getOutputBuffer(o)!!
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            samples += EncodedAudio.Sample(ByteArray(info.size).also { buf.get(it) }, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                        }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
        return EncodedAudio(outFormat ?: error("AAC encoder gave no format"), samples)
    }
}
