package app.lumen.editor.engine

import app.lumen.editor.model.AmbientLight
import app.lumen.editor.model.LeakLight
import app.lumen.editor.model.LightState
import app.lumen.editor.model.RayLight
import app.lumen.editor.model.SpotLight

/** Light-effects catalogue and draft repair. Pure Kotlin; [Leak.code] is what the shader switches on. */
object LightFx {
    data class Ambient(val id: String, val label: String, val colorA: Long, val colorB: Long)
    data class Leak(val id: String, val label: String, val code: Int)

    val AMBIENTS: List<Ambient> = listOf(
        Ambient("sunset", "Hoàng hôn", 0xFFFF7A3D, 0xFFB03A8C),
        Ambient("golden", "Nắng vàng", 0xFFFFC857, 0xFFFF8F3A),
        Ambient("dawn", "Bình minh", 0xFFFFB6A3, 0xFF8FB4FF),
        Ambient("neon", "Neon", 0xFFFF3DCB, 0xFF2EE6FF),
        Ambient("forest", "Rừng", 0xFF9BE37A, 0xFF1F7A5A),
        Ambient("cool", "Lạnh", 0xFF7FB8FF, 0xFF3A4FBF),
    )

    // Codes start at 1 so 0 can mean "off" in the shader.
    val LEAKS: List<Leak> = listOf(
        Leak("warm", "Rò sáng ấm", 1),
        Leak("rose", "Hồng", 2),
        Leak("rainbow", "Cầu vồng", 3),
        Leak("flare", "Loé ống kính", 4),
    )

    fun ambientById(id: String): Ambient? = AMBIENTS.firstOrNull { it.id == id }
    fun leakById(id: String): Leak? = LEAKS.firstOrNull { it.id == id }

    // NaN and infinities come from corrupt drafts; fall back instead of letting them reach the shader.
    private fun fix(v: Float, lo: Float, hi: Float, fallback: Float): Float =
        if (v.isNaN() || v.isInfinite()) fallback else v.coerceIn(lo, hi)

    private fun wrapAngle(a: Float, fallback: Float): Float {
        if (a.isNaN() || a.isInfinite()) return fallback
        return ((a + 180f) % 360f + 360f) % 360f - 180f
    }

    fun clamp(l: LightState): LightState {
        val d = RayLight()
        val r = l.rays
        val rays = RayLight(
            x = fix(r.x, -0.5f, 1.5f, d.x),
            y = fix(r.y, -0.5f, 1.5f, d.y),
            angle = wrapAngle(r.angle, d.angle),
            spread = fix(r.spread, 0f, 1f, d.spread),
            length = fix(r.length, 0.1f, 1.5f, d.length),
            intensity = fix(r.intensity, 0f, 1f, d.intensity),
            color = r.color,
        )
        val da = AmbientLight()
        val a = l.ambient
        val ambient = AmbientLight(
            id = if (ambientById(a.id) != null) a.id else "none",
            intensity = fix(a.intensity, 0f, 1f, da.intensity),
            angle = wrapAngle(a.angle, da.angle),
        )
        val ds = SpotLight(0.5f, 0.5f)
        val spots = l.spots.take(SpotLight.MAX).map { s ->
            SpotLight(
                x = fix(s.x, -0.5f, 1.5f, ds.x),
                y = fix(s.y, -0.5f, 1.5f, ds.y),
                radius = fix(s.radius, 0.03f, 0.6f, ds.radius),
                exposure = fix(s.exposure, -1f, 1f, ds.exposure),
                warmth = fix(s.warmth, -1f, 1f, ds.warmth),
            )
        }
        val dl = LeakLight()
        val k = l.leak
        val leak = LeakLight(
            id = if (leakById(k.id) != null) k.id else "none",
            intensity = fix(k.intensity, 0f, 1f, dl.intensity),
            x = fix(k.x, -0.5f, 1.5f, dl.x),
            y = fix(k.y, -0.5f, 1.5f, dl.y),
        )
        return LightState(rays, ambient, spots, leak)
    }

    fun isIdentity(l: LightState): Boolean {
        val c = clamp(l)
        return c.rays.intensity <= 0f &&
            (c.ambient.id == "none" || c.ambient.intensity <= 0f) &&
            c.spots.isEmpty() &&
            (c.leak.id == "none" || c.leak.intensity <= 0f)
    }
}
