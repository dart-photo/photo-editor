package app.lumen.editor.engine.ai

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pre / post-processing for PP-OCRv5 mobile text detection and latin recognition (13 C3). Pure maths, no android.*; the
 * numbers follow the models' inference.yml (checked with onnxruntime, see assets/models/MODELS.md).
 */
object OcrMath {
    const val DET_MAX_SIDE = 960
    const val DET_THRESH = 0.3f
    /** Mean probability a component needs (DB "box_thresh", a little lower so faint watermarks still count). */
    const val BOX_THRESH = 0.5f
    const val MIN_AREA = 20
    /** DB shrinks text regions; boxes grow back by this × the component height on every side. */
    const val UNCLIP = 0.6f
    const val REC_H = 48
    const val REC_W = 320

    private val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
    private val STD = floatArrayOf(0.229f, 0.224f, 0.225f)

    /** Detector input size: long side [maxSide], both sides rounded to multiples of 32 (at least 32). */
    fun detSize(w: Int, h: Int, maxSide: Int = DET_MAX_SIDE): Pair<Int, Int> {
        val sc = maxSide.toFloat() / max(1, max(w, h))
        fun fit(v: Int) = max(32, (v * sc / 32f).roundToInt() * 32)
        return fit(w) to fit(h)
    }

    /** [argb] (already resized) as NCHW float: B, G, R planes, /255 then ImageNet mean / std in that BGR order. */
    fun detTensor(argb: IntArray, w: Int, h: Int): FloatArray {
        val n = w * h
        val out = FloatArray(3 * n)
        for (i in 0 until n) {
            val p = argb[i]
            val b = (p and 255) / 255f
            val g = ((p shr 8) and 255) / 255f
            val r = ((p shr 16) and 255) / 255f
            out[i] = (b - MEAN[0]) / STD[0]
            out[n + i] = (g - MEAN[1]) / STD[1]
            out[2 * n + i] = (r - MEAN[2]) / STD[2]
        }
        return out
    }

    /** One connected text region on the probability map (pixels; right / bottom exclusive). */
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int, val score: Float, val area: Int)

    /** Text line in SOURCE uv; [core] = height of the detected (shrunk) region, uv of the image height. */
    data class TextLine(val left: Float, val top: Float, val right: Float, val bottom: Float, val core: Float)

    /** 4-connected components of prob > [thresh]; drops ones under [minArea] pixels or with a mean score under [minScore]. */
    fun boxes(prob: FloatArray, w: Int, h: Int, thresh: Float = DET_THRESH, minArea: Int = MIN_AREA, minScore: Float = BOX_THRESH): List<Box> {
        val n = w * h
        val seen = BooleanArray(n)
        val stack = IntArray(n)
        val out = ArrayList<Box>()
        for (start in 0 until n) {
            if (seen[start] || !(prob[start] > thresh)) continue
            var sp = 0
            stack[sp++] = start
            seen[start] = true
            var l = w; var t = h; var r = -1; var b = -1
            var area = 0
            var sum = 0.0
            while (sp > 0) {
                val i = stack[--sp]
                val x = i % w
                val y = i / w
                area++
                sum += prob[i]
                l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y)
                if (x > 0 && !seen[i - 1] && prob[i - 1] > thresh) { seen[i - 1] = true; stack[sp++] = i - 1 }
                if (x < w - 1 && !seen[i + 1] && prob[i + 1] > thresh) { seen[i + 1] = true; stack[sp++] = i + 1 }
                if (y > 0 && !seen[i - w] && prob[i - w] > thresh) { seen[i - w] = true; stack[sp++] = i - w }
                if (y < h - 1 && !seen[i + w] && prob[i + w] > thresh) { seen[i + w] = true; stack[sp++] = i + w }
            }
            val score = (sum / area).toFloat()
            if (area >= minArea && score >= minScore) out += Box(l, t, r + 1, b + 1, score, area)
        }
        return out
    }

    /** Boxes (on a [pw] × [ph] map covering the whole photo) → lines in uv, grown by [pad] × the component height and clamped. */
    fun lines(boxes: List<Box>, pw: Int, ph: Int, pad: Float = UNCLIP): List<TextLine> = boxes.map { b ->
        val d = pad * (b.bottom - b.top)
        TextLine(
            ((b.left - d) / pw).coerceIn(0f, 1f), ((b.top - d) / ph).coerceIn(0f, 1f),
            ((b.right + d) / pw).coerceIn(0f, 1f), ((b.bottom + d) / ph).coerceIn(0f, 1f),
            (b.bottom - b.top).toFloat() / ph,
        )
    }

    /** Rows top to bottom (a line joins a row when its centre lies inside the row's first line), each row left to right. */
    fun readingOrder(lines: List<TextLine>): List<TextLine> {
        val rows = ArrayList<MutableList<TextLine>>()
        for (l in lines.sortedBy { it.top }) {
            val c = (l.top + l.bottom) / 2f
            val row = rows.lastOrNull { r -> c > r[0].top && c < r[0].bottom }
            if (row != null) row += l else rows += mutableListOf(l)
        }
        return rows.flatMap { r -> r.sortedBy { it.left } }
    }

    /**
     * Lines grouped by proximity (rects grown by [gap] × their core height touch, transitively). MI-GAN works on a 512 px
     * crop around its hole, so each group is inpainted on its own and scattered text stays sharp.
     */
    fun clusters(lines: List<TextLine>, gap: Float = 2f): List<List<TextLine>> {
        val parent = IntArray(lines.size) { it }
        fun root(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; parent[i] = r; return r }
        fun near(a: TextLine, b: TextLine): Boolean {
            val g = gap * max(a.core, b.core)
            return a.left - g <= b.right && b.left - g <= a.right && a.top - g <= b.bottom && b.top - g <= a.bottom
        }
        for (i in lines.indices) for (j in i + 1 until lines.size) if (near(lines[i], lines[j])) parent[root(i)] = root(j)
        return lines.indices.groupBy { root(it) }.values.map { idx -> idx.map { lines[it] } }
    }

    /** w × h hole (255 = remove) covering every line rectangle. */
    fun hole(lines: List<TextLine>, w: Int, h: Int): ByteArray {
        val a = ByteArray(w * h)
        for (l in lines) {
            val x0 = (l.left * w).toInt().coerceIn(0, w)
            val x1 = kotlin.math.ceil(l.right * w).toInt().coerceIn(0, w)
            val y0 = (l.top * h).toInt().coerceIn(0, h)
            val y1 = kotlin.math.ceil(l.bottom * h).toInt().coerceIn(0, h)
            for (y in y0 until y1) for (x in x0 until x1) a[y * w + x] = 255.toByte()
        }
        return a
    }

    /** Width of a [cw] × [ch] crop resized to height 48 (at least 8). */
    fun recWidth(cw: Int, ch: Int): Int = max(8, (REC_H.toFloat() * cw / max(1, ch)).roundToInt())

    /** Per column of a 48-high grey crop (0..1): max − min. Gaps between words are flat, letters are not. */
    fun inkProfile(grey: FloatArray, w: Int): FloatArray {
        val h = grey.size / max(1, w)
        return FloatArray(w) { x ->
            var lo = 1f; var hi = 0f
            for (y in 0 until h) { val v = grey[y * w + x]; lo = min(lo, v); hi = max(hi, v) }
            max(0f, hi - lo)
        }
    }

    /**
     * Splits a line [profile].size px wide into pieces ≤ [maxW]: each cut goes to the flattest column in the last 40 % of the
     * piece (the latest one on ties), so long lines are read in parts that the recogniser handles, cut between words.
     */
    fun chunks(profile: FloatArray, maxW: Int = REC_W): List<IntRange> {
        val w = profile.size
        val out = ArrayList<IntRange>()
        var start = 0
        while (w - start > maxW) {
            val from = start + (maxW * 0.6f).toInt()
            var best = start + maxW
            var bestV = Float.MAX_VALUE
            for (x in from..start + maxW) if (profile[x] <= bestV) { bestV = profile[x]; best = x }
            out += start until best
            start = best
        }
        out += start until w
        return out
    }

    /** [argb] (w × h, w ≤ [padW]) as NCHW BGR, (x/255 − 0.5)/0.5, right-padded with 0 to [padW]. */
    fun recTensor(argb: IntArray, w: Int, h: Int, padW: Int = REC_W): FloatArray {
        val plane = h * padW
        val out = FloatArray(3 * plane)
        for (y in 0 until h) for (x in 0 until min(w, padW)) {
            val p = argb[y * w + x]
            val o = y * padW + x
            out[o] = (p and 255) / 127.5f - 1f
            out[plane + o] = ((p shr 8) and 255) / 127.5f - 1f
            out[2 * plane + o] = ((p shr 16) and 255) / 127.5f - 1f
        }
        return out
    }

    /** Greedy CTC: argmax per step, merge repeats, drop the blank (index 0). [out] = T × C. */
    fun ctcDecode(out: FloatArray, t: Int, c: Int, dict: List<String>): String {
        val sb = StringBuilder()
        var prev = 0
        for (s in 0 until t) {
            var best = 0
            var bv = -Float.MAX_VALUE
            for (k in 0 until c) { val v = out[s * c + k]; if (v > bv) { bv = v; best = k } }
            if (best != prev && best != 0 && best < dict.size) sb.append(dict[best])
            prev = best
        }
        return sb.toString()
    }

    /** Dictionary file lines → index table: blank first, the characters, then a space (PaddleOCR's use_space_char). */
    fun parseDict(lines: List<String>): List<String> = listOf("") + lines.filter { it.isNotEmpty() } + " "

    /** Pieces of one line read separately, joined with single spaces. */
    fun joinChunks(parts: List<String>): String = parts.joinToString(" ") { it.trim() }.replace(Regex(" {2,}"), " ").trim()

    /**
     * Colour of the text in [rect] (l, t, r, b px): ground = median of the rect border, ink = median of the pixels furthest
     * from it (over half the largest distance). A box without contrast returns black or white, whichever reads on the ground.
     */
    fun inkColor(argb: IntArray, w: Int, h: Int, rect: IntArray): Int {
        val x0 = rect[0].coerceIn(0, w - 1); val x1 = rect[2].coerceIn(x0 + 1, w)
        val y0 = rect[1].coerceIn(0, h - 1); val y1 = rect[3].coerceIn(y0 + 1, h)
        val ring = ArrayList<Int>()
        for (x in x0 until x1) { ring += argb[y0 * w + x]; ring += argb[(y1 - 1) * w + x] }
        for (y in y0 until y1) { ring += argb[y * w + x0]; ring += argb[y * w + x1 - 1] }
        val bg = medianColor(ring)
        fun dist(p: Int): Float {
            val dr = ((p shr 16) and 255) - ((bg shr 16) and 255)
            val dg = ((p shr 8) and 255) - ((bg shr 8) and 255)
            val db = (p and 255) - (bg and 255)
            return sqrt((dr * dr + dg * dg + db * db).toFloat())
        }
        var maxD = 0f
        for (y in y0 until y1) for (x in x0 until x1) maxD = max(maxD, dist(argb[y * w + x]))
        if (maxD < MIN_INK_CONTRAST) {
            val luma = 0.299f * ((bg shr 16) and 255) + 0.587f * ((bg shr 8) and 255) + 0.114f * (bg and 255)
            return if (luma > 128f) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val ink = ArrayList<Int>()
        for (y in y0 until y1) for (x in x0 until x1) { val p = argb[y * w + x]; if (dist(p) > 0.5f * maxD) ink += p }
        return medianColor(ink)
    }

    private const val MIN_INK_CONTRAST = 30f

    private fun medianColor(px: List<Int>): Int {
        fun med(shift: Int): Int { val v = px.map { (it shr shift) and 255 }.sorted(); return v[v.size / 2] }
        return (0xFF shl 24) or (med(16) shl 16) or (med(8) shl 8) or med(0)
    }

    /**
     * Font size (px) for a replacement text: 1.25 × the detected core height, then scaled so the text spans the box width
     * ([measuredW] = its width at that first size), by no more than ±40 % so a short / long replacement keeps the line's look.
     */
    fun fitFont(core: Float, boxW: Float, measuredW: Float): Float {
        val base = 1.25f * core
        if (!(measuredW > 0f) || !(boxW > 0f)) return base
        return base * (boxW / measuredW).coerceIn(0.6f, 1.4f)
    }
}
