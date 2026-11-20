package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Distance field of the cutout mask (the G channel of the cutout texture), so every outline style is an exact band test. */
object CutoutDistance {
    /** The range the shader assumes: 255 = this fraction of the mask short side. */
    const val MAX_FRACTION = 0.12f

    private const val INF = 1e20f

    /** Subject centroid (source uv) and the radius of a circle with the subject's outline length (mask short-side fractions). */
    class Shape(val cx: Float, val cy: Float, val radius: Float)

    /**
     * Euclidean distance from every pixel to the nearest pixel with mask >= 128, in mask short sides, stored so
     * 255 = [maxFraction]; 0 inside the subject. An empty mask has no subject to measure from: everything is 255.
     */
    fun outside(mask: Mask, maxFraction: Float = MAX_FRACTION): ByteArray {
        val w = mask.width
        val h = mask.height
        val out = ByteArray(w * h)
        val a = mask.alpha
        val f = FloatArray(w * h) { if ((a[it].toInt() and 0xFF) >= 128) 0f else INF }
        // Exact squared transform (Felzenszwalb-Huttenlocher): columns first, then rows.
        val n = maxOf(w, h)
        val line = FloatArray(n)
        val res = FloatArray(n)
        val v = IntArray(n)
        val z = FloatArray(n + 1)
        for (x in 0 until w) {
            for (y in 0 until h) line[y] = f[y * w + x]
            transform(line, res, v, z, h)
            for (y in 0 until h) f[y * w + x] = res[y]
        }
        for (y in 0 until h) {
            for (x in 0 until w) line[x] = f[y * w + x]
            transform(line, res, v, z, w)
            for (x in 0 until w) f[y * w + x] = res[x]
        }
        val scale = 255f / (maxFraction * min(w, h))
        for (i in out.indices) {
            val d = f[i]
            out[i] = if (d >= INF / 2) 255.toByte() else (sqrt(d) * scale).roundToInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    // 1-D lower envelope of parabolas.
    private fun transform(f: FloatArray, d: FloatArray, v: IntArray, z: FloatArray, n: Int) {
        var k = 0
        v[0] = 0
        z[0] = -INF
        z[1] = INF
        for (q in 1 until n) {
            var s: Float
            while (true) {
                val p = v[k]
                s = ((f[q] + q.toFloat() * q) - (f[p] + p.toFloat() * p)) / (2f * q - 2f * p)
                if (s <= z[k] && k > 0) k-- else break
            }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = INF
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            val dq = (q - v[k]).toFloat()
            d[q] = dq * dq + f[v[k]]
        }
    }

    /** Null for an empty mask. The perimeter is counted in boundary pixels, which for a smooth edge is ~0.9 of its length. */
    fun shape(mask: Mask): Shape? {
        val w = mask.width
        val h = mask.height
        val a = mask.alpha
        fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && (a[y * w + x].toInt() and 0xFF) >= 128
        var count = 0L
        var sx = 0.0
        var sy = 0.0
        var edge = 0L
        for (y in 0 until h) for (x in 0 until w) {
            if (!on(x, y)) continue
            count++
            sx += x + 0.5
            sy += y + 0.5
            if (!on(x - 1, y) || !on(x + 1, y) || !on(x, y - 1) || !on(x, y + 1)) edge++
        }
        if (count == 0L) return null
        val perimeter = edge / 0.9
        return Shape((sx / count / w).toFloat(), (sy / count / h).toFloat(), (perimeter / (2 * PI) / min(w, h)).toFloat())
    }
}
