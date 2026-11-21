package app.lumen.editor.engine

/** ARGB to YUV 4:2:0 (BT.601, video range) for the slideshow's H.264 encoder input. Pure. */
object YuvConvert {
    fun rgbToYuv(argb: Int): Triple<Int, Int, Int> {
        val r = (argb shr 16) and 255
        val g = (argb shr 8) and 255
        val b = argb and 255
        return Triple(y(r, g, b), u(r, g, b), v(r, g, b))
    }

    private fun y(r: Int, g: Int, b: Int) = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
    private fun u(r: Int, g: Int, b: Int) = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
    private fun v(r: Int, g: Int, b: Int) = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128

    /** Planar I420: Y (w × h), then U and V (w/2 × h/2), chroma averaged over each 2 × 2 block; [w] and [h] even. */
    fun toI420(argb: IntArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h * 3 / 2)
        for (i in 0 until w * h) {
            val c = argb[i]
            out[i] = y((c shr 16) and 255, (c shr 8) and 255, c and 255).toByte()
        }
        val cw = w / 2
        val uBase = w * h
        val vBase = uBase + cw * (h / 2)
        for (cy in 0 until h / 2) for (cx in 0 until cw) {
            var r = 0; var g = 0; var b = 0
            for (dy in 0..1) for (dx in 0..1) {
                val c = argb[(cy * 2 + dy) * w + cx * 2 + dx]
                r += (c shr 16) and 255; g += (c shr 8) and 255; b += c and 255
            }
            r = (r + 2) / 4; g = (g + 2) / 4; b = (b + 2) / 4
            out[uBase + cy * cw + cx] = u(r, g, b).toByte()
            out[vBase + cy * cw + cx] = v(r, g, b).toByte()
        }
        return out
    }
}
