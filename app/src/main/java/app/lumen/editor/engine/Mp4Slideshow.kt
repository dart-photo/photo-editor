package app.lumen.editor.engine

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** H.264 MP4 writer for the slideshow (13 E4): ARGB frames → I420 → MediaCodec (YUV420Flexible input images) → MediaMuxer. */
object Mp4Slideshow {
    private const val TIMEOUT_US = 10_000L
    private const val EOS_IDLE_POLLS = 300

    /**
     * Encodes [frameCount] frames of [width] × [height] (both even) at [fps] into [file]. [render] fills the ARGB pixels of
     * frame i; [onProgress] gets 0..1; [cancelled] stops early (the file is then incomplete and should be deleted).
     * [audio], when given, becomes the file's sound track (both tracks must be added before the muxer starts).
     */
    fun encode(
        file: File,
        width: Int,
        height: Int,
        fps: Int,
        frameCount: Int,
        render: (Int, IntArray) -> Unit,
        onProgress: (Float) -> Unit = {},
        cancelled: () -> Boolean = { false },
        audio: EncodedAudio? = null,
    ) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            // About 0.1 bit per pixel per frame: 6 Mbit/s for 1080p30, plenty for still photos.
            setInteger(MediaFormat.KEY_BIT_RATE, (width.toLong() * height * fps / 10).coerceIn(500_000L, 20_000_000L).toInt())
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxing = false
        val info = MediaCodec.BufferInfo()
        val argb = IntArray(width * height)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            fun drain(endOfStream: Boolean) {
                // After EOS, give up after ~3 s of silence: some encoders never emit an EOS buffer, and an unbounded wait
                // left the export stuck at 100 % once on the emulator.
                var idle = 0
                while (true) {
                    val out = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                    when {
                        out == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream || ++idle > EOS_IDLE_POLLS) return
                        out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            track = muxer.addTrack(codec.outputFormat)
                            val audioTrack = audio?.let { muxer.addTrack(it.format) }
                            muxer.start()
                            muxing = true
                            if (audio != null && audioTrack != null) {
                                val ai = MediaCodec.BufferInfo()
                                for (a in audio.samples) {
                                    ai.set(0, a.data.size, a.ptsUs, a.flags)
                                    muxer.writeSampleData(audioTrack, ByteBuffer.wrap(a.data), ai)
                                }
                            }
                        }
                        out >= 0 -> {
                            val buf = codec.getOutputBuffer(out)
                            // Codec config (SPS / PPS) already travels in the output format.
                            if (buf != null && info.size > 0 && muxing && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                muxer.writeSampleData(track, buf, info)
                            }
                            codec.releaseOutputBuffer(out, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                        }
                    }
                }
            }

            var frame = 0
            while (frame <= frameCount) {
                if (cancelled()) return
                val input = codec.dequeueInputBuffer(TIMEOUT_US)
                if (input < 0) { drain(false); continue }
                val pts = frame * 1_000_000L / fps
                if (frame == frameCount) {
                    codec.queueInputBuffer(input, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                } else {
                    render(frame, argb)
                    val yuv = YuvConvert.toI420(argb, width, height)
                    val image = codec.getInputImage(input) ?: error("encoder gave no input image")
                    writePlane(image.planes[0].buffer, image.planes[0].rowStride, image.planes[0].pixelStride, yuv, 0, width, height)
                    val cw = width / 2
                    val ch = height / 2
                    writePlane(image.planes[1].buffer, image.planes[1].rowStride, image.planes[1].pixelStride, yuv, width * height, cw, ch)
                    writePlane(image.planes[2].buffer, image.planes[2].rowStride, image.planes[2].pixelStride, yuv, width * height + cw * ch, cw, ch)
                    codec.queueInputBuffer(input, 0, width * height * 3 / 2, pts, 0)
                    onProgress((frame + 1).toFloat() / frameCount)
                }
                frame++
                drain(false)
            }
            drain(true)
        } finally {
            runCatching { codec.stop() }
            codec.release()
            if (muxing) runCatching { muxer.stop() }
            muxer.release()
        }
    }

    /** Copies a w × h plane of [src] (from [offset]) into an Image plane with its own row and pixel strides. */
    private fun writePlane(dst: ByteBuffer, rowStride: Int, pixelStride: Int, src: ByteArray, offset: Int, w: Int, h: Int) {
        for (y in 0 until h) {
            val rowStart = y * rowStride
            if (pixelStride == 1) {
                dst.position(rowStart)
                dst.put(src, offset + y * w, w)
            } else {
                // Semi-planar layouts interleave U and V; writing each sample at its own position works for both.
                for (x in 0 until w) dst.put(rowStart + x * pixelStride, src[offset + y * w + x])
            }
        }
    }
}
