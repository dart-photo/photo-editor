package app.lumen.editor.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Filter presets ("looks") defined as colour functions and baked into a 3D LUT.
 * All original; to add your own, add a [Look] or load a .cube file into the same layout.
 *
 * Texture layout: width = N*N, height = N; texel (r + b*N, g) holds f(r, g, b).
 */
object Looks {
    const val N = 33

    class Look(val id: String, val name: String, val transform: (FloatArray) -> Unit)

    val all: List<Look> = listOf(
        Look("none", "Gốc") {},
        Look("warm", "Nắng") { c ->
            c[0] = c[0] * 1.06f + 0.015f
            c[2] = c[2] * 0.90f
            saturate(c, 1.08f)
        },
        Look("cool", "Sương") { c ->
            c[0] *= 0.92f
            c[2] = c[2] * 1.05f + 0.02f
            lift(c, 0.03f)
        },
        Look("film", "Phim") { c ->
            val l = luma(c)
            lift(c, 0.06f)
            c[0] += 0.05f * l - 0.01f * (1 - l)
            c[1] += 0.02f * l + 0.02f * (1 - l)
            c[2] += -0.03f * l + 0.04f * (1 - l)
            saturate(c, 0.9f)
        },
        Look("vivid", "Rực") { c ->
            contrast(c, 1.12f)
            saturate(c, 1.35f)
        },
        Look("matte", "Lì") { c ->
            contrast(c, 0.88f)
            lift(c, 0.08f)
            saturate(c, 0.92f)
        },
        Look("vintage", "Xưa") { c ->
            val l = luma(c)
            mix(c, floatArrayOf(l * 1.07f + 0.03f, l * 0.95f + 0.02f, l * 0.78f), 0.35f)
            lift(c, 0.05f)
        },
        Look("mono", "Đen trắng") { c ->
            val l = luma(c)
            c[0] = l; c[1] = l; c[2] = l
            contrast(c, 1.1f)
        },
        Look("noir", "Noir") { c ->
            val l = luma(c)
            c[0] = l; c[1] = l; c[2] = l
            contrast(c, 1.45f)
        },
    )

    fun byId(id: String): Look = all.firstOrNull { it.id == id } ?: all.first()

    private val cache = ConcurrentHashMap<String, ByteBuffer>()

    /** Baked RGBA texture data (N*N x N). Cached per look. */
    fun texture(id: String): ByteBuffer {
        // A user LUT that is not registered (deleted, or not loaded yet) falls back to "none" without caching.
        if (id.startsWith("user:") && !cache.containsKey(id)) return texture("none")
        return cache.getOrPut(id) { bake(byId(id)) }.duplicate().also { it.position(0) }
    }

    /** Registers a user LUT texture (Looks layout) under an id starting with "user:". */
    fun registerCustom(id: String, texture: ByteBuffer) {
        cache[id] = texture
    }

    private fun bake(look: Look): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(N * N * N * 4).order(ByteOrder.nativeOrder())
        val c = FloatArray(3)
        for (g in 0 until N) {
            for (b in 0 until N) {
                for (r in 0 until N) {
                    c[0] = r / (N - 1f)
                    c[1] = g / (N - 1f)
                    c[2] = b / (N - 1f)
                    look.transform(c)
                    buf.put(byte(c[0])); buf.put(byte(c[1])); buf.put(byte(c[2])); buf.put(255.toByte())
                }
            }
        }
        buf.position(0)
        return buf
    }

    private fun byte(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt().toByte()
    private fun luma(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]
    private fun saturate(c: FloatArray, s: Float) {
        val l = luma(c)
        for (i in 0..2) c[i] = l + (c[i] - l) * s
    }
    private fun contrast(c: FloatArray, k: Float) {
        for (i in 0..2) c[i] = (c[i] - 0.5f) * k + 0.5f
    }
    private fun lift(c: FloatArray, amount: Float) {
        for (i in 0..2) c[i] = c[i] * (1f - amount) + amount
    }
    private fun mix(c: FloatArray, to: FloatArray, t: Float) {
        for (i in 0..2) c[i] = c[i] + (to[i] - c[i]) * t
    }
}
