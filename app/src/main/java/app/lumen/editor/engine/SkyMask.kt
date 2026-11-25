package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import kotlin.math.max
import kotlin.math.min

/**
 * The sky of a photo from its depth map (Depth Anything, 255 = nearest): the farthest area that touches the top edge,
 * so a far lake or a window does not count and a tree or building in front of the sky is cut out. Pure.
 */
object SkyMask {
    /** Depth at or below this (0..255) is "as far as the sky". */
    private const val FAR = 25
    /** Less than this share of the photo is not a sky. */
    private const val MIN_SHARE = 0.02f

    /** The sky mask on the depth map's grid (255 = sky), or null when the photo has no sky. */
    fun fromDepth(depth: Mask): Mask? {
        val w = depth.width
        val h = depth.height
        val far = BooleanArray(w * h) { (depth.alpha[it].toInt() and 255) <= FAR }
        val sky = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0
        var tail = 0
        for (x in 0 until w) if (far[x]) { sky[x] = true; queue[tail++] = x }
        while (head < tail) {
            val i = queue[head++]
            val x = i % w
            val y = i / w
            fun visit(j: Int) { if (far[j] && !sky[j]) { sky[j] = true; queue[tail++] = j } }
            if (x > 0) visit(i - 1)
            if (x < w - 1) visit(i + 1)
            if (y > 0) visit(i - w)
            if (y < h - 1) visit(i + w)
        }
        if (tail < MIN_SHARE * w * h) return null
        // Soft one-cell edge so the region blends where the sky meets the skyline.
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx
                val yy = y + dy
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue
                if (sky[yy * w + xx]) s++
                n++
            }
            out[y * w + x] = (255 * s / n).toByte()
        }
        return Mask(w, h, out)
    }

    /** Bilinear sample of [m] at uv, 0..1. */
    fun sample(m: Mask, u: Float, v: Float): Float {
        val fx = (u * m.width - 0.5f).coerceIn(0f, (m.width - 1).toFloat())
        val fy = (v * m.height - 0.5f).coerceIn(0f, (m.height - 1).toFloat())
        val x0 = fx.toInt()
        val y0 = fy.toInt()
        val x1 = min(m.width - 1, x0 + 1)
        val y1 = min(m.height - 1, y0 + 1)
        val tx = fx - x0
        val ty = fy - y0
        fun a(x: Int, y: Int) = (m.alpha[y * m.width + x].toInt() and 255) / 255f
        val top = a(x0, y0) + (a(x1, y0) - a(x0, y0)) * tx
        val bot = a(x0, y1) + (a(x1, y1) - a(x0, y1)) * tx
        return top + (bot - top) * ty
    }

    /**
     * A star field for a night sky, [w] × [h] ARGB (transparent elsewhere): many faint stars, some bright ones with a soft
     * glow, slightly blue or warm, only where [sky] is. Deterministic for a given [seed].
     */
    fun stars(sky: Mask, w: Int, h: Int, seed: Int): IntArray {
        val out = IntArray(w * h)
        val count = max(40, w * h / 700)
        var s = seed.toLong() * 6364136223846793005L + 1442695040888963407L
        fun rnd(): Float { s = s * 6364136223846793005L + 1442695040888963407L; return ((s ushr 33) and 0xFFFFFF).toFloat() / 16777216f }
        for (k in 0 until count) {
            val cx = rnd() * w
            val cy = rnd() * h
            val inSky = sample(sky, cx / w, cy / h)
            val mag = rnd()
            if (inSky < 0.5f) continue
            val bright = 0.35f + 0.65f * mag * mag
            val r = if (mag > 0.93f) 2.6f else 0.6f + 1.1f * mag
            val tint = rnd()
            val cr = if (tint < 0.3f) 200 else 255
            val cb = if (tint > 0.8f) 210 else 255
            val reach = (r * 3).toInt() + 1
            for (y in max(0, (cy - reach).toInt())..min(h - 1, (cy + reach).toInt())) for (x in max(0, (cx - reach).toInt())..min(w - 1, (cx + reach).toInt())) {
                val dx = x + 0.5f - cx
                val dy = y + 0.5f - cy
                val d2 = (dx * dx + dy * dy) / (r * r)
                val core = if (d2 < 1f) 1f - d2 else 0f
                val glow = if (mag > 0.93f) 0.25f * kotlin.math.exp(-d2 / 6f) else 0f
                val a = (bright * max(core, glow) * sample(sky, (x + 0.5f) / w, (y + 0.5f) / h)).coerceIn(0f, 1f)
                if (a <= 0f) continue
                val i = y * w + x
                val prev = (out[i] ushr 24) / 255f
                val na = max(prev, a)
                out[i] = ((na * 255).toInt() shl 24) or (cr shl 16) or (240 shl 8) or cb
            }
        }
        return out
    }
}
