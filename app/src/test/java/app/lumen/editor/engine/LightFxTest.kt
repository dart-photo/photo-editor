package app.lumen.editor.engine

import app.lumen.editor.model.AmbientLight
import app.lumen.editor.model.LeakLight
import app.lumen.editor.model.LightState
import app.lumen.editor.model.RayLight
import app.lumen.editor.model.SpotLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LightFxTest {
    @Test fun nanIntensityFallsBackToDefault() {
        val c = LightFx.clamp(LightState(
            rays = RayLight(intensity = Float.NaN, length = Float.NaN),
            ambient = AmbientLight("sunset", intensity = Float.NaN),
            leak = LeakLight("warm", intensity = Float.NaN),
        ))
        assertEquals(RayLight().intensity, c.rays.intensity, 0f)
        assertEquals(RayLight().length, c.rays.length, 0f)
        assertEquals(AmbientLight().intensity, c.ambient.intensity, 0f)
        assertEquals(LeakLight().intensity, c.leak.intensity, 0f)
    }

    @Test fun unknownIdsBecomeNone() {
        val c = LightFx.clamp(LightState(ambient = AmbientLight("from-the-future"), leak = LeakLight("???")))
        assertEquals("none", c.ambient.id)
        assertEquals("none", c.leak.id)
    }

    @Test fun keepsFirstFourSpots() {
        val spots = (0 until 6).map { SpotLight(0.1f * it, 0.5f) }
        val c = LightFx.clamp(LightState(spots = spots))
        assertEquals(SpotLight.MAX, c.spots.size)
        assertEquals(spots.take(4).map { it.x }, c.spots.map { it.x })
    }

    @Test fun wrapsAngleAndClampsRanges() {
        val c = LightFx.clamp(LightState(
            rays = RayLight(angle = 400f, spread = 3f, length = 9f, intensity = -2f, x = 10f, y = -10f),
            ambient = AmbientLight("neon", angle = -190f),
            spots = listOf(SpotLight(Float.NaN, 0.5f, radius = 5f, exposure = 9f, warmth = -9f)),
        ))
        assertEquals(40f, c.rays.angle, 1e-3f)
        assertEquals(1f, c.rays.spread, 0f)
        assertEquals(1.5f, c.rays.length, 0f)
        assertEquals(0f, c.rays.intensity, 0f)
        assertEquals(1.5f, c.rays.x, 0f)
        assertEquals(-0.5f, c.rays.y, 0f)
        assertEquals(170f, c.ambient.angle, 1e-3f)
        assertEquals(0.5f, c.spots[0].x, 0f)
        assertEquals(0.6f, c.spots[0].radius, 0f)
        assertEquals(1f, c.spots[0].exposure, 0f)
        assertEquals(-1f, c.spots[0].warmth, 0f)
    }

    @Test fun clampSurvivesInfinity() {
        val c = LightFx.clamp(LightState(rays = RayLight(angle = Float.POSITIVE_INFINITY, x = Float.NEGATIVE_INFINITY)))
        assertEquals(RayLight().angle, c.rays.angle, 0f)
        assertEquals(RayLight().x, c.rays.x, 0f)
    }

    @Test fun identityDetection() {
        assertTrue(LightFx.isIdentity(LightState()))
        assertFalse(LightFx.isIdentity(LightState(spots = listOf(SpotLight(0.5f, 0.5f)))))
        assertTrue(LightFx.isIdentity(LightState(ambient = AmbientLight("sunset", intensity = 0f))))
        assertFalse(LightFx.isIdentity(LightState(ambient = AmbientLight("sunset", intensity = 0.4f))))
        assertFalse(LightFx.isIdentity(LightState(rays = RayLight(intensity = 0.3f))))
        assertFalse(LightFx.isIdentity(LightState(leak = LeakLight("flare", intensity = 0.5f))))
        assertTrue(LightFx.isIdentity(LightState(ambient = AmbientLight("bogus", intensity = 1f))))
    }

    @Test fun catalogueIsConsistent() {
        assertTrue(LightFx.AMBIENTS.size >= 6)
        assertTrue(LightFx.LEAKS.size >= 4)
        assertEquals(LightFx.AMBIENTS.size, LightFx.AMBIENTS.map { it.id }.toSet().size)
        assertEquals(LightFx.LEAKS.size, LightFx.LEAKS.map { it.id }.toSet().size)
        assertTrue(LightFx.AMBIENTS.all { it.label.isNotBlank() && it.id != "none" })
        assertTrue(LightFx.LEAKS.all { it.label.isNotBlank() && it.id != "none" })
        assertTrue(LightFx.LEAKS.all { it.code != 0 })
        assertEquals(LightFx.LEAKS.size, LightFx.LEAKS.map { it.code }.toSet().size)
    }
}
