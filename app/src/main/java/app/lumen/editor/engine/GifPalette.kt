package app.lumen.editor.engine

/** GIF colour reduction: median-cut palette and nearest-colour mapping with optional Floyd–Steinberg dithering. Pure. */
object GifPalette {
    /** Pixels looked at when building a palette; larger frames are sampled evenly. */
    private const val SAMPLE = 40_000

    /** Up to [maxColors] opaque ARGB colours; the exact colours when the picture has no more than that. */
    fun medianCut(argb: IntArray, maxColors: Int = 256): IntArray {
        val limit = maxColors.coerceIn(2, 256)
        val step = maxOf(1, argb.size / SAMPLE)
        val distinct = LinkedHashSet<Int>()
        var i = 0
        while (i < argb.size && distinct.size <= limit) { distinct += argb[i] and 0xFFFFFF; i += step }
        if (distinct.size <= limit) return pad(distinct.map { it or (0xFF shl 24) }.toIntArray())

        val samples = IntArray((argb.size + step - 1) / step) { argb[it * step] and 0xFFFFFF }
        // A box is a range [from, to) of [samples]; each split sorts its range along the widest channel and halves it.
        val boxes = ArrayList<IntArray>()
        boxes += intArrayOf(0, samples.size)
        while (boxes.size < limit) {
            var bestBox = -1
            var bestScore = 0L
            var bestShift = 0
            for ((bi, b) in boxes.withIndex()) {
                if (b[1] - b[0] < 2) continue
                val (range, shift) = widest(samples, b[0], b[1])
                // Wide boxes with many pixels split first, so busy colour regions get more entries.
                val score = range.toLong() * (b[1] - b[0])
                if (range > 0 && score > bestScore) { bestScore = score; bestBox = bi; bestShift = shift }
            }
            if (bestBox < 0) break
            val b = boxes[bestBox]
            val sub = samples.copyOfRange(b[0], b[1])
            val sorted = sub.sortedBy { (it shr bestShift) and 255 }
            for (k in sorted.indices) samples[b[0] + k] = sorted[k]
            val mid = b[0] + (b[1] - b[0]) / 2
            boxes[bestBox] = intArrayOf(b[0], mid)
            boxes += intArrayOf(mid, b[1])
        }
        return pad(IntArray(boxes.size) { k -> average(samples, boxes[k][0], boxes[k][1]) })
    }

    /** At least two entries, since a GIF colour table holds 2^n colours with n ≥ 1. */
    private fun pad(p: IntArray): IntArray = if (p.size >= 2) p else IntArray(2) { p.getOrElse(0) { 0xFF000000.toInt() } }

    private fun widest(s: IntArray, from: Int, to: Int): Pair<Int, Int> {
        var best = -1
        var bestShift = 0
        for (shift in intArrayOf(16, 8, 0)) {
            var lo = 255
            var hi = 0
            for (i in from until to) { val v = (s[i] shr shift) and 255; if (v < lo) lo = v; if (v > hi) hi = v }
            if (hi - lo > best) { best = hi - lo; bestShift = shift }
        }
        return best to bestShift
    }

    private fun average(s: IntArray, from: Int, to: Int): Int {
        var r = 0L; var g = 0L; var b = 0L
        for (i in from until to) { r += (s[i] shr 16) and 255; g += (s[i] shr 8) and 255; b += s[i] and 255 }
        val n = (to - from).coerceAtLeast(1)
        return (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
    }

    private fun nearest(palette: IntArray, r: Int, g: Int, b: Int): Int {
        var best = 0
        var bestD = Int.MAX_VALUE
        for (k in palette.indices) {
            val c = palette[k]
            val dr = ((c shr 16) and 255) - r
            val dg = ((c shr 8) and 255) - g
            val db = (c and 255) - b
            val d = dr * dr * 3 + dg * dg * 4 + db * db * 2    // rough perceptual weights
            if (d < bestD) { bestD = d; best = k; if (d == 0) break }
        }
        return best
    }

    /** Floyd–Steinberg weights: 7/16 right, 3/16 down-left, 5/16 down, 1/16 down-right (arrays hold 3 channels per pixel). */
    private fun spread(cur: FloatArray, next: FloatArray, at: Int, err: Float) {
        cur[at + 3] += err * 0.4375f
        next[at - 3] += err * 0.1875f
        next[at] += err * 0.3125f
        next[at + 3] += err * 0.0625f
    }

    /** Palette index per pixel; [dither] spreads each pixel's error to its neighbours (Floyd–Steinberg). */
    fun map(argb: IntArray, width: Int, height: Int, palette: IntArray, dither: Boolean): ByteArray {
        val out = ByteArray(width * height)
        if (!dither) {
            val cache = HashMap<Int, Int>()
            for (i in out.indices) {
                val c = argb[i] and 0xFFFFFF
                out[i] = cache.getOrPut(c) { nearest(palette, (c shr 16) and 255, (c shr 8) and 255, c and 255) }.toByte()
            }
            return out
        }
        // Cache by 6 bits per channel: dithered colours are rarely repeated exactly.
        val cache = IntArray(1 shl 18) { -1 }
        var errCur = FloatArray((width + 2) * 3)
        var errNext = FloatArray((width + 2) * 3)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val c = argb[y * width + x]
                val e = (x + 1) * 3
                val r = (((c shr 16) and 255) + errCur[e]).toInt().coerceIn(0, 255)
                val g = (((c shr 8) and 255) + errCur[e + 1]).toInt().coerceIn(0, 255)
                val b = ((c and 255) + errCur[e + 2]).toInt().coerceIn(0, 255)
                val key = ((r shr 2) shl 12) or ((g shr 2) shl 6) or (b shr 2)
                var k = cache[key]
                if (k < 0) { k = nearest(palette, r, g, b); cache[key] = k }
                out[y * width + x] = k.toByte()
                val p = palette[k]
                val er = (r - ((p shr 16) and 255)).toFloat()
                val eg = (g - ((p shr 8) and 255)).toFloat()
                val eb = (b - (p and 255)).toFloat()
                spread(errCur, errNext, e, er)
                spread(errCur, errNext, e + 1, eg)
                spread(errCur, errNext, e + 2, eb)
            }
            val t = errCur; errCur = errNext; errNext = t
            errNext.fill(0f)
        }
        return out
    }
}
