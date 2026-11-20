package app.lumen.editor.data

import app.lumen.editor.engine.Looks
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.roundToInt
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings

/** A 3D LUT loaded from an Adobe-style .cube file. [rgb] has size³·3 floats, red varies fastest. */
class CubeLut(val size: Int, val rgb: FloatArray) {

    /** Trilinear lookup; inputs are clamped to 0..1. */
    fun sample(r: Float, g: Float, b: Float): FloatArray {
        val max = (size - 1).toFloat()
        val fr = r.coerceIn(0f, 1f) * max
        val fg = g.coerceIn(0f, 1f) * max
        val fb = b.coerceIn(0f, 1f) * max
        val r0 = minOf(floor(fr).toInt(), size - 2).coerceAtLeast(0)
        val g0 = minOf(floor(fg).toInt(), size - 2).coerceAtLeast(0)
        val b0 = minOf(floor(fb).toInt(), size - 2).coerceAtLeast(0)
        val tr = fr - r0
        val tg = fg - g0
        val tb = fb - b0
        val out = FloatArray(3)
        for (db in 0..1) for (dg in 0..1) for (dr in 0..1) {
            val w = (if (dr == 1) tr else 1f - tr) * (if (dg == 1) tg else 1f - tg) * (if (db == 1) tb else 1f - tb)
            val i = (((b0 + db) * size + (g0 + dg)) * size + (r0 + dr)) * 3
            out[0] += rgb[i] * w
            out[1] += rgb[i + 1] * w
            out[2] += rgb[i + 2] * w
        }
        return out
    }

    /** Resamples to the [Looks.N] layout: RGBA, width N*N, height N, texel (r + b*N, g). */
    fun toLooksTexture(): ByteBuffer {
        val n = Looks.N
        val buf = ByteBuffer.allocateDirect(n * n * n * 4).order(ByteOrder.nativeOrder())
        for (g in 0 until n) for (b in 0 until n) for (r in 0 until n) {
            val c = sample(r / (n - 1f), g / (n - 1f), b / (n - 1f))
            buf.put(toByte(c[0])); buf.put(toByte(c[1])); buf.put(toByte(c[2])); buf.put(255.toByte())
        }
        buf.position(0)
        return buf
    }

    private fun toByte(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt().toByte()

    companion object {
        const val MAX_SIZE = 65

        /** Never throws: any malformed input becomes a failure with a readable reason. */
        fun parse(text: String): Result<CubeLut> = try {
            Result.success(parseOrThrow(text))
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        }

        private fun parseOrThrow(text: String): CubeLut {
            var size = 0
            var data: FloatArray? = null
            var count = 0
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"))
                if (line[0].isLetter()) {
                    when (parts[0]) {
                        "LUT_3D_SIZE" -> {
                            val n = parts.getOrNull(1)?.toIntOrNull()
                            require(n != null && n in 2..MAX_SIZE) { Strings.t(R.string.core_cube_size, MAX_SIZE) }
                            size = n
                            data = FloatArray(n * n * n * 3)
                        }
                        "LUT_1D_SIZE" -> throw IllegalArgumentException(Strings.t(R.string.core_cube_1d))
                    }
                    continue
                }
                val d = data
                require(d != null) { Strings.t(R.string.core_cube_no_size) }
                require(parts.size == 3) { Strings.t(R.string.core_cube_row3) }
                require(count + 3 <= d.size) { Strings.t(R.string.core_cube_extra) }
                for (p in parts) {
                    val v = p.toFloatOrNull()
                    require(v != null && v.isFinite()) { Strings.t(R.string.core_cube_bad_number, p) }
                    d[count++] = v.coerceIn(0f, 1f)
                }
            }
            require(data != null) { Strings.t(R.string.core_cube_no_size) }
            require(count == data.size) { Strings.t(R.string.core_cube_missing) }
            return CubeLut(size, data)
        }
    }
}
