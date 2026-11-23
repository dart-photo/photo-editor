package app.lumen.editor.engine

import app.lumen.editor.model.FilterState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import app.lumen.editor.R
import androidx.annotation.StringRes
import app.lumen.editor.ui.i18n.Strings

/**
 * Filter presets ("looks") defined as colour functions and baked into a 3D LUT.
 * All original; to add your own, add a [Look] or load a .cube file into the same layout.
 *
 * Texture layout: width = N*N, height = N; texel (r + b*N, g) holds f(r, g, b).
 */
object Looks {
    const val N = 33

    class Look(val id: String, @StringRes val nameRes: Int, val transform: (FloatArray) -> Unit) {
        /** Display name in the current UI language; panels may use [nameRes] with stringResource instead. */
        val name: String get() = Strings.t(nameRes)
    }

    val all: List<Look> = listOf(
        Look("none", R.string.core_look_none) {},
        Look("warm", R.string.core_look_warm) { c ->
            c[0] = c[0] * 1.06f + 0.015f
            c[2] = c[2] * 0.90f
            saturate(c, 1.08f)
        },
        Look("cool", R.string.core_look_cool) { c ->
            c[0] *= 0.92f
            c[2] = c[2] * 1.05f + 0.02f
            lift(c, 0.03f)
        },
        Look("film", R.string.core_look_film) { c ->
            val l = luma(c)
            lift(c, 0.06f)
            c[0] += 0.05f * l - 0.01f * (1 - l)
            c[1] += 0.02f * l + 0.02f * (1 - l)
            c[2] += -0.03f * l + 0.04f * (1 - l)
            saturate(c, 0.9f)
        },
        Look("vivid", R.string.core_look_vivid) { c ->
            contrast(c, 1.12f)
            saturate(c, 1.35f)
        },
        Look("matte", R.string.core_look_matte) { c ->
            contrast(c, 0.88f)
            lift(c, 0.08f)
            saturate(c, 0.92f)
        },
        Look("vintage", R.string.core_look_vintage) { c ->
            val l = luma(c)
            mix(c, floatArrayOf(l * 1.07f + 0.03f, l * 0.95f + 0.02f, l * 0.78f), 0.35f)
            lift(c, 0.05f)
        },
        Look("mono", R.string.core_look_mono) { c ->
            val l = luma(c)
            c[0] = l; c[1] = l; c[2] = l
            contrast(c, 1.1f)
        },
        Look("noir", R.string.core_look_noir) { c ->
            val l = luma(c)
            c[0] = l; c[1] = l; c[2] = l
            contrast(c, 1.45f)
        },
        // Camera looks (all original colour functions).
        Look("kodak", R.string.core_look_kodak) { c ->
            val l = luma(c)
            c[0] = c[0] * 1.05f + 0.03f * (1 - l)
            c[1] = c[1] * 1.0f + 0.015f
            c[2] = c[2] * 0.88f + 0.02f * (1 - l)
            contrast(c, 1.06f)
            saturate(c, 1.1f)
        },
        Look("fuji", R.string.core_look_fuji) { c ->
            val l = luma(c)
            c[0] = c[0] * 0.97f
            c[1] = c[1] * 1.03f + 0.02f * (1 - l)
            c[2] = c[2] * 1.02f + 0.03f * (1 - l)
            lift(c, 0.03f)
            saturate(c, 0.95f)
        },
        Look("seoul", R.string.core_look_seoul) { c ->
            lift(c, 0.07f)
            contrast(c, 0.9f)
            c[0] = c[0] * 1.02f + 0.02f
            c[2] = c[2] * 1.02f + 0.015f
            saturate(c, 0.85f)
        },
        Look("cream", R.string.core_look_cream) { c ->
            val l = luma(c)
            mix(c, floatArrayOf(l * 1.04f + 0.04f, l * 0.98f + 0.035f, l * 0.88f + 0.02f), 0.25f)
            lift(c, 0.05f)
        },
        Look("ocean", R.string.core_look_ocean) { c ->
            val l = luma(c)
            // Teal shadows, warm highlights.
            c[0] += 0.06f * l - 0.05f * (1 - l)
            c[1] += 0.01f * l + 0.03f * (1 - l)
            c[2] += -0.05f * l + 0.07f * (1 - l)
            contrast(c, 1.08f)
        },
        Look("sakura", R.string.core_look_sakura) { c ->
            c[0] = c[0] * 1.04f + 0.03f
            c[1] = c[1] * 0.97f + 0.01f
            c[2] = c[2] * 1.01f + 0.03f
            lift(c, 0.04f)
            saturate(c, 0.95f)
        },
        Look("forest", R.string.core_look_forest) { c ->
            c[0] *= 0.94f
            c[1] = c[1] * 1.05f + 0.01f
            c[2] *= 0.95f
            contrast(c, 1.05f)
            saturate(c, 1.05f)
        },
        Look("sunset", R.string.core_look_sunset) { c ->
            val l = luma(c)
            c[0] = c[0] * 1.08f + 0.04f * l
            c[1] = c[1] * 0.98f + 0.01f
            c[2] = c[2] * 0.84f + 0.04f * (1 - l)
            saturate(c, 1.15f)
        },
        Look("retro", R.string.core_look_retro) { c ->
            val l = luma(c)
            mix(c, floatArrayOf(l * 1.1f + 0.04f, l * 0.96f + 0.03f, l * 0.7f + 0.05f), 0.3f)
            contrast(c, 0.92f)
            lift(c, 0.08f)
        },
        Look("contrast_bw", R.string.core_look_contrast_bw) { c ->
            val l = luma(c)
            val s = l * l * (3f - 2f * l)
            c[0] = s; c[1] = s; c[2] = s
            contrast(c, 1.25f)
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
        // A composite may hold the old LUT of this id.
        synchronized(composites) { composites.clear() }
    }

    // Filters of the chain with a real effect, in order: the main one, then the stack.
    private fun chain(f: FilterState): List<Pair<String, Float>> =
        (listOf(f.id to f.intensity) + f.stack.map { it.id to it.intensity })
            .filter { it.first != "none" }
            .map { it.first to (if (it.second.isFinite()) it.second.coerceIn(0f, 1f) else 1f) }

    /** True when stacked filters exist, so their strengths are baked into [composite] and the shader mix stays 1. */
    fun hasStack(f: FilterState): Boolean = f.stack.any { it.id != "none" }

    /** True when the LUT must be [composite]: stacked filters or an active colour match (13 A4); the shader mix is then 1. */
    fun needsComposite(f: FilterState): Boolean = hasStack(f) || ColorTransfer.isActive(f.match)

    /** What the LUT texture holds for [f]: the plain look id when there is nothing to composite (old behaviour), else the chain; null = no filter at all. */
    fun lutKey(f: FilterState): String? {
        if (!needsComposite(f)) return f.id.takeIf { it != "none" }
        val c = chain(f)
        val m = ColorTransfer.key(f.match)
        return if (c.isEmpty() && m == null) null else chainKey(c, m)
    }

    private fun chainKey(c: List<Pair<String, Float>>, match: String?) =
        "stack:" + c.joinToString("|") { "${it.first}@${it.second}" } + (match?.let { "|$it" } ?: "")

    // Few entries: dragging a strength slider makes a new chain per step and each LUT is ~143 KB.
    private val composites = object : LinkedHashMap<String, ByteBuffer>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteBuffer>) = size > 4
    }

    /**
     * The whole chain (main filter at its strength, then every stacked layer at its own) baked into ONE LUT, same layout as [texture];
     * null when there is no filter. Each step is a trilinear lookup of that look's LUT blended by its strength, like the shader does.
     * An active colour match ([ColorTransfer]) is applied first: the photo is matched, then filtered.
     */
    fun composite(f: FilterState): ByteBuffer? {
        val steps = chain(f)
        val match = f.match?.takeIf { ColorTransfer.isActive(it) }
        if (steps.isEmpty() && match == null) return null
        val key = chainKey(steps, ColorTransfer.key(match))
        synchronized(composites) { composites[key] }?.let { return it.duplicate().also { b -> b.position(0) } }
        val luts = steps.map { texture(it.first) }
        val out = ByteBuffer.allocateDirect(N * N * N * 4).order(ByteOrder.nativeOrder())
        val c = FloatArray(3)
        val s = FloatArray(3)
        for (g in 0 until N) for (b in 0 until N) for (r in 0 until N) {
            c[0] = r / (N - 1f); c[1] = g / (N - 1f); c[2] = b / (N - 1f)
            if (match != null) ColorTransfer.apply(c, match)
            for ((i, step) in steps.withIndex()) {
                sample(luts[i], c, s)
                for (k in 0..2) c[k] = c[k] + (s[k] - c[k]) * step.second
            }
            out.put(byte(c[0])); out.put(byte(c[1])); out.put(byte(c[2])); out.put(255.toByte())
        }
        out.position(0)
        synchronized(composites) { composites[key] = out }
        return out.duplicate().also { it.position(0) }
    }

    private fun at(lut: ByteBuffer, r: Int, g: Int, b: Int, ch: Int): Float = (lut.get(((g * N + b) * N + r) * 4 + ch).toInt() and 0xFF) / 255f

    // Trilinear lookup, the same maths as the shader's texture fetch on the 33^3 grid.
    private fun sample(lut: ByteBuffer, c: FloatArray, out: FloatArray) {
        val p = FloatArray(3) { c[it].coerceIn(0f, 1f) * (N - 1) }
        val i0 = IntArray(3) { minOf(p[it].toInt(), N - 1) }
        val i1 = IntArray(3) { minOf(i0[it] + 1, N - 1) }
        val t = FloatArray(3) { p[it] - i0[it] }
        for (ch in 0..2) {
            var acc = 0f
            for (dz in 0..1) for (dy in 0..1) for (dx in 0..1) {
                val w = (if (dx == 0) 1f - t[0] else t[0]) * (if (dy == 0) 1f - t[1] else t[1]) * (if (dz == 0) 1f - t[2] else t[2])
                if (w == 0f) continue
                acc += w * at(lut, if (dx == 0) i0[0] else i1[0], if (dy == 0) i0[1] else i1[1], if (dz == 0) i0[2] else i1[2], ch)
            }
            out[ch] = acc
        }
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
