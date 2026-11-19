package app.lumen.editor.engine

import android.opengl.GLES30
import app.lumen.editor.model.EditState
import app.lumen.editor.model.SpotLight
import kotlin.math.hypot

/** Uniforms for the light-effects block of the develop shader (rays, ambient wash, spots, leaks). */
object LightUniforms {
    private fun r(argb: Long) = ((argb shr 16) and 0xFF).toFloat() / 255f
    private fun g(argb: Long) = ((argb shr 8) and 0xFF).toFloat() / 255f
    private fun b(argb: Long) = (argb and 0xFF).toFloat() / 255f

    /** [loc] returns a uniform location (-1 when the shader does not declare it, which GL ignores). */
    fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) {
        val l = LightFx.clamp(s.light)
        val on = !LightFx.isIdentity(l)
        GLES30.glUniform1i(loc("uLightOn"), if (on) 1 else 0)
        if (!on) return

        val short = minOf(srcW, srcH).coerceAtLeast(1).toFloat()
        val diag = hypot(srcW.toFloat(), srcH.toFloat())

        val ray = l.rays
        GLES30.glUniform1f(loc("uRayI"), ray.intensity)
        GLES30.glUniform2f(loc("uRayPos"), ray.x, ray.y)
        GLES30.glUniform1f(loc("uRayAngle"), Math.toRadians(ray.angle.toDouble()).toFloat())
        // Spread 1 = 180 degrees in total, so the half-width is spread * 90 degrees.
        GLES30.glUniform1f(loc("uRaySpread"), ray.spread * (Math.PI / 2).toFloat())
        // Length is a fraction of the diagonal; the shader measures distance in short sides.
        GLES30.glUniform1f(loc("uRayLen"), ray.length * diag / short)
        GLES30.glUniform3f(loc("uRayColor"), r(ray.color), g(ray.color), b(ray.color))

        val amb = LightFx.ambientById(l.ambient.id)
        if (amb != null) {
            val rad = Math.toRadians(l.ambient.angle.toDouble())
            GLES30.glUniform1f(loc("uAmbI"), l.ambient.intensity)
            GLES30.glUniform3f(loc("uAmbA"), r(amb.colorA), g(amb.colorA), b(amb.colorA))
            GLES30.glUniform3f(loc("uAmbB"), r(amb.colorB), g(amb.colorB), b(amb.colorB))
            GLES30.glUniform2f(loc("uAmbDir"), Math.cos(rad).toFloat(), Math.sin(rad).toFloat())
        } else {
            GLES30.glUniform1f(loc("uAmbI"), 0f)
        }

        val pos = FloatArray(SpotLight.MAX * 2)
        val rads = FloatArray(SpotLight.MAX)
        val ew = FloatArray(SpotLight.MAX * 2)
        l.spots.forEachIndexed { i, p ->
            pos[i * 2] = p.x
            pos[i * 2 + 1] = p.y
            rads[i] = p.radius
            ew[i * 2] = p.exposure
            ew[i * 2 + 1] = p.warmth
        }
        GLES30.glUniform1i(loc("uSpotN"), l.spots.size)
        GLES30.glUniform2fv(loc("uSpotPos"), SpotLight.MAX, pos, 0)
        GLES30.glUniform1fv(loc("uSpotRad"), SpotLight.MAX, rads, 0)
        GLES30.glUniform2fv(loc("uSpotEW"), SpotLight.MAX, ew, 0)

        val leak = LightFx.leakById(l.leak.id)
        GLES30.glUniform1i(loc("uLeakCode"), leak?.code ?: 0)
        GLES30.glUniform1f(loc("uLeakI"), if (leak != null) l.leak.intensity else 0f)
        GLES30.glUniform2f(loc("uLeakPos"), l.leak.x, l.leak.y)
    }
}
