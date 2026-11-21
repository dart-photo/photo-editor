package app.lumen.editor.engine

import java.io.OutputStream

/**
 * Animated GIF89a writer (13 E4, own code instead of a library): one median-cut local palette per frame,
 * LZW image data, NETSCAPE2.0 looping. A frame identical to the previous one only lengthens its delay.
 * [loop] 0 = forever.
 */
class GifEncoder(private val out: OutputStream, private val width: Int, private val height: Int, loop: Int = 0) {
    private var pending: IntArray? = null
    private var pendingDelay = 0
    private var pendingDither = false
    private var finished = false

    init {
        require(width in 1..65535 && height in 1..65535)
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        short(width)
        short(height)
        // No global colour table; colour resolution 8 bits.
        out.write(0x70)
        out.write(0)
        out.write(0)
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 11))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(3, 1))
        short(loop.coerceIn(0, 65535))
        out.write(0)
    }

    private fun short(v: Int) {
        out.write(v and 255)
        out.write((v shr 8) and 255)
    }

    /** Adds a frame of [width] × [height] ARGB pixels shown for [delayCs] hundredths of a second. */
    fun addFrame(argb: IntArray, delayCs: Int, dither: Boolean = false) {
        check(!finished)
        require(argb.size == width * height)
        val prev = pending
        if (prev != null && prev.contentEquals(argb) && pendingDelay + delayCs <= 65535) {
            pendingDelay += delayCs
            return
        }
        flush()
        pending = argb.copyOf()
        pendingDelay = delayCs
        pendingDither = dither
    }

    private fun flush() {
        val argb = pending ?: return
        pending = null
        val palette = GifPalette.medianCut(argb, 256)
        val indices = GifPalette.map(argb, width, height, palette, pendingDither)
        var bitsPerIndex = 1
        while ((1 shl bitsPerIndex) < palette.size) bitsPerIndex++
        // Graphic control: disposal "leave in place", delay, no transparency.
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0x04))
        short(pendingDelay.coerceIn(0, 65535))
        out.write(0)
        out.write(0)
        // Image descriptor with a local colour table of 2^bitsPerIndex entries.
        out.write(0x2C)
        short(0); short(0); short(width); short(height)
        out.write(0x80 or (bitsPerIndex - 1))
        for (k in 0 until (1 shl bitsPerIndex)) {
            val c = palette.getOrElse(k) { 0 }
            out.write((c shr 16) and 255)
            out.write((c shr 8) and 255)
            out.write(c and 255)
        }
        val minCode = maxOf(2, bitsPerIndex)
        out.write(minCode)
        val data = GifLzw.encode(indices, minCode)
        var p = 0
        while (p < data.size) {
            val n = minOf(255, data.size - p)
            out.write(n)
            out.write(data, p, n)
            p += n
        }
        out.write(0)
    }

    /** Writes the last frame and the trailer; the stream is left open. */
    fun finish() {
        if (finished) return
        flush()
        out.write(0x3B)
        out.flush()
        finished = true
    }
}
