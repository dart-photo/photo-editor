package app.lumen.editor.camera

import app.lumen.editor.engine.FaceWarp
import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Camera face effects (10 §10.3 "Vui nhộn"): Em bé (baby) and Già đi (older). Not generative: the face is reshaped with
 * the editor's own face warp (so a capture stays editable), the colour is adjusted, and older faces get wrinkles and age
 * spots drawn along the landmarks ([marks]), baby faces rosy cheeks. Pure maths, shared by the live preview and the capture.
 */
object FaceFx {
    const val NONE = "none"
    const val BABY = "baby"
    const val OLD = "old"
    val ALL = listOf(NONE, BABY, OLD)

    /** The reshape (and nothing else) of [fx], as face edit sliders. */
    fun shape(fx: String): FaceEdit = when (fx) {
        // Big eyes, small nose and mouth, short chin, narrow jaw, high round forehead, full cheeks.
        BABY -> FaceEdit(eyeSize = 1f, nose = 0.9f, mouth = -0.5f, chin = -1f, jaw = 0.8f, slim = 0.5f, forehead = 1f, cheeks = 1f, plump = 0.6f)
        // Smaller eyes, wider jaw, longer chin, a broader nose and thinner mouth.
        OLD -> FaceEdit(eyeSize = -0.4f, jaw = -0.6f, chin = 0.4f, nose = -0.4f, mouth = -0.25f, slim = -0.35f)
        else -> FaceEdit()
    }

    /** Face warp primitives for the live preview: [fx]'s shape on every face (landmark uv arrays). */
    fun prims(fx: String, faces: List<FloatArray>, srcAspect: Float): FloatArray {
        if (fx !in listOf(BABY, OLD) || faces.isEmpty()) return FloatArray(0)
        val fs = faces.filter { it.size == Face.COUNT * 2 }.map { p ->
            var l = 1f; var t = 1f; var r = 0f; var b = 0f
            for (i in 0 until Face.COUNT) { l = minOf(l, p[i * 2]); r = maxOf(r, p[i * 2]); t = minOf(t, p[i * 2 + 1]); b = maxOf(b, p[i * 2 + 1]) }
            Face(p, l, t, r, b)
        }
        val e = shape(fx)
        return FaceWarp.primitives(fs, fs.indices.map { e.copy(index = it) }, srcAspect)
    }

    /** Something drawn on the face, in photo pixels. */
    sealed interface Mark {
        /** A soft line through [xy] (x0, y0, x1, y1…). */
        class Line(val xy: FloatArray, val width: Float, val argb: Long, val blur: Float) : Mark
        class Spot(val cx: Float, val cy: Float, val r: Float, val argb: Long) : Mark
        /** A soft oval of colour (blush). */
        class Glow(val cx: Float, val cy: Float, val rx: Float, val ry: Float, val argb: Long) : Mark
    }

    private const val WRINKLE = 0x9A4E3224L
    /** The lit edge beside each fold, so a line reads as a crease rather than a pen mark. */
    private const val FOLD_LIGHT = 0x48FFF2E6L
    private const val SPOT = 0x5A6E4630L
    private const val ROSY = 0x70FF8FA0L

    /** What [fx] draws on the face whose landmarks are [pts] (uv) in a [w] × [h] px photo. */
    fun marks(fx: String, pts: FloatArray, w: Int, h: Int): List<Mark> {
        if (fx !in listOf(BABY, OLD) || pts.size < Face.COUNT * 2) return emptyList()
        fun x(i: Int) = pts[i * 2] * w
        fun y(i: Int) = pts[i * 2 + 1] * h
        val fw = hypot(x(454) - x(234), y(454) - y(234)).coerceAtLeast(1f)
        // Face axes: h along the eye line (left to right in the photo), v down the face.
        var hx = x(263) - x(33); var hy = y(263) - y(33)
        val hl = hypot(hx, hy).coerceAtLeast(1e-3f); hx /= hl; hy /= hl
        var vx = -hy; var vy = hx
        if (vx * (x(152) - x(10)) + vy * (y(152) - y(10)) < 0f) { vx = -vx; vy = -vy }
        val out = ArrayList<Mark>()
        if (fx == BABY) {
            for (c in listOf(50, 280)) out += Mark.Glow(x(c) + vx * 0.02f * fw, y(c) + vy * 0.02f * fw, 0.14f * fw, 0.1f * fw, ROSY)
            return out
        }
        val lw = 0.009f * fw
        val blur = 0.005f * fw
        fun line(ox: Float, oy: Float, n: Int, f: (Float) -> Pair<Float, Float>, width: Float = lw) {
            // f(t) gives (along h, along v) in face widths for t in 0..1.
            val xy = FloatArray(n * 2)
            for (k in 0 until n) {
                val (a, b) = f(k.toFloat() / (n - 1))
                xy[k * 2] = ox + (hx * a + vx * b) * fw
                xy[k * 2 + 1] = oy + (hy * a + vy * b) * fw
            }
            out += Mark.Line(xy, width, WRINKLE, blur)
            out += Mark.Line(FloatArray(xy.size) { i -> xy[i] + (if (i % 2 == 0) vx else vy) * 0.008f * fw }, width * 0.8f, FOLD_LIGHT, blur)
        }
        // Forehead: three gently arched lines above the brows.
        for ((k, up) in listOf(0.02f, 0.075f, 0.13f).withIndex()) {
            val span = 0.24f - 0.03f * k
            line(x(151), y(151), 9, { t -> val a = (t * 2 - 1) * span; a to (-up - 0.012f * cos((PI * a / span / 2).toFloat())) })
        }
        // Crow's feet: three rays fanning out from each outer eye corner.
        for ((corner, side) in listOf(33 to -1f, 263 to 1f)) {
            for (deg in listOf(-28f, 0f, 26f)) {
                val r = (deg * PI / 180).toFloat()
                line(x(corner), y(corner), 5, { t -> val d = 0.03f + 0.07f * t; side * d * cos(r) to (d * sin(r) + 0.01f * t * t) })
            }
        }
        // Under-eye bags: a soft U under each eye.
        for (lid in listOf(145, 374)) line(x(lid), y(lid), 7, { t -> val a = (t * 2 - 1) * 0.07f; a to (0.045f + 0.018f * (1 - (a / 0.07f) * (a / 0.07f))) })
        // Smile lines from the nose wings past the mouth corners, and marionette lines below.
        for ((wing, corner, side) in listOf(Triple(129, 61, -1f), Triple(358, 291, 1f))) {
            val sx = x(wing) + side * hx * 0.01f * fw; val sy = y(wing) + side * hy * 0.01f * fw
            val ex = x(corner) + side * hx * 0.035f * fw + vx * 0.03f * fw; val ey = y(corner) + side * hy * 0.035f * fw + vy * 0.03f * fw
            val xy = FloatArray(14)
            for (k in 0 until 7) {
                val t = k / 6f
                val bulge = side * 0.025f * fw * sin((PI * t).toFloat())
                xy[k * 2] = sx + (ex - sx) * t + hx * bulge
                xy[k * 2 + 1] = sy + (ey - sy) * t + hy * bulge
            }
            out += Mark.Line(xy, lw * 1.3f, WRINKLE, blur)
            out += Mark.Line(FloatArray(xy.size) { i -> xy[i] + (if (i % 2 == 0) hx else hy) * side * 0.01f * fw }, lw, FOLD_LIGHT, blur)
            line(x(corner), y(corner), 5, { t -> side * (0.015f + 0.02f * t) to (0.02f + 0.1f * t) })
        }
        // Age spots on the cheeks and forehead, at fixed spots of the face so they do not flicker live.
        for ((anchor, a, b, r) in listOf(
            listOf(50f, -0.05f, -0.03f, 0.014f), listOf(50f, 0.03f, 0.04f, 0.01f), listOf(280f, 0.04f, -0.02f, 0.016f),
            listOf(280f, -0.02f, 0.05f, 0.011f), listOf(151f, -0.12f, -0.05f, 0.012f), listOf(151f, 0.09f, -0.09f, 0.01f),
        )) {
            val i = anchor.toInt()
            out += Mark.Spot(x(i) + (hx * a + vx * b) * fw, y(i) + (hy * a + vy * b) * fw, r * fw, SPOT)
        }
        return out
    }
}
