package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceMath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Synthetic MediaPipe-style faces for makeup tests (square source, uv). Upright face of height 0.8 × [scale] centred at
 * ([cx], [cy]); every landmark not placed below sits at the face centre. [angleDeg] turns the whole face about its centre
 * (image coordinates, y down, positive = clockwise on screen).
 * Layout at scale 1 (offsets from the centre): oval 0.3 × 0.4; eyes ±0.12 at −0.08 (iris centres 468 / 473, iris radius 0.012);
 * brows at −0.17; nose tip 1 at +0.05, alae 129 / 358 at ±0.04; lips at +0.2; chin 152 at +0.4; forehead 10 at −0.4;
 * cheek points 234 / 454 at ±0.3, 0; cheek apples 50 / 280 at ±0.13, +0.06.
 */
object SynthFaces {
    fun face(cx: Float = 0.5f, cy: Float = 0.5f, scale: Float = 1f, angleDeg: Float = 0f): Face {
        val p = FloatArray(Face.COUNT * 2)
        fun put(i: Int, dx: Float, dy: Float) { p[i * 2] = dx; p[i * 2 + 1] = dy }
        fun ring(indices: IntArray, ox: Float, oy: Float, rx: Float, ry: Float, startDeg: Float, dir: Float) {
            for ((k, idx) in indices.withIndex()) {
                val a = (startDeg + dir * k * 360f / indices.size) * PI / 180.0
                put(idx, (ox + rx * cos(a)).toFloat(), (oy + ry * sin(a)).toFloat())
            }
        }
        ring(FaceMath.OVAL, 0f, 0f, 0.3f, 0.4f, -90f, 1f)
        // Eye rings start at the outer corner and run along the lower lid first (ring position 8 = inner corner).
        ring(FaceMath.EYE_L, -0.12f, -0.08f, 0.04f, 0.015f, 180f, -1f)
        ring(FaceMath.EYE_R, 0.12f, -0.08f, 0.04f, 0.015f, 0f, 1f)
        ring(FaceMath.LIPS_OUTER, 0f, 0.2f, 0.08f, 0.03f, 180f, -1f)
        ring(FaceMath.LIPS_INNER, 0f, 0.2f, 0.05f, 0.01f, 180f, -1f)
        for ((list, dx) in listOf(FaceMath.BROW_L to -0.12f, FaceMath.BROW_R to 0.12f)) {
            val half = list.size / 2
            for (i in 0 until half) {
                val t = (i / (half - 1f) - 0.5f) * 0.08f
                val x = dx + (if (dx < 0) t else -t)
                put(list[i], x, -0.17f)
                put(list[half + i], x, -0.18f)
            }
        }
        // Irises: centre + four boundary points (right, top, left, bottom).
        for ((c, ox) in listOf(468 to -0.12f, 473 to 0.12f)) {
            put(c, ox, -0.08f)
            put(c + 1, ox + 0.012f, -0.08f)
            put(c + 2, ox, -0.092f)
            put(c + 3, ox - 0.012f, -0.08f)
            put(c + 4, ox, -0.068f)
        }
        put(33, -0.16f, -0.08f); put(133, -0.08f, -0.08f); put(263, 0.16f, -0.08f); put(362, 0.08f, -0.08f)
        put(159, -0.12f, -0.095f); put(145, -0.12f, -0.065f); put(386, 0.12f, -0.095f); put(374, 0.12f, -0.065f)
        put(1, 0f, 0.05f); put(129, -0.04f, 0.04f); put(358, 0.04f, 0.04f); put(6, 0f, -0.08f); put(168, 0f, -0.12f)
        put(152, 0f, 0.4f); put(10, 0f, -0.4f)
        put(234, -0.3f, 0f); put(454, 0.3f, 0f)
        put(50, -0.13f, 0.06f); put(280, 0.13f, 0.06f)
        put(61, -0.08f, 0.2f); put(291, 0.08f, 0.2f); put(13, 0f, 0.195f); put(14, 0f, 0.205f)

        val a = angleDeg * PI.toFloat() / 180f
        val c = cos(a)
        val s = sin(a)
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (i in 0 until Face.COUNT) {
            val x = p[i * 2] * scale
            val y = p[i * 2 + 1] * scale
            p[i * 2] = cx + x * c - y * s
            p[i * 2 + 1] = cy + x * s + y * c
            l = minOf(l, p[i * 2]); r = maxOf(r, p[i * 2]); t = minOf(t, p[i * 2 + 1]); b = maxOf(b, p[i * 2 + 1])
        }
        return Face(p, l, t, r, b)
    }
}
