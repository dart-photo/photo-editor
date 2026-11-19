package app.lumen.editor.engine

import app.lumen.editor.model.CutoutState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CutoutLookTest {
    @Test fun clampRepairsUnknownNames() {
        val c = CutoutLook.clamp(CutoutState(mode = "x", background = "nope"))
        assertEquals("subject", c.mode)
        assertEquals("keep", c.background)
        assertEquals("portrait", CutoutLook.clamp(CutoutState(mode = "portrait")).mode)
        CutoutLook.BACKGROUNDS.forEach { assertEquals(it, CutoutLook.clamp(CutoutState(background = it)).background) }
    }

    @Test fun clampLimitsRanges() {
        val c = CutoutLook.clamp(
            CutoutState(feather = 5f, shift = -3f, blur = -1f, outlineWidth = 9f, shadow = 2f, angle = 450f),
        )
        assertEquals(1f, c.feather, 0f)
        assertEquals(-1f, c.shift, 0f)
        assertEquals(0f, c.blur, 0f)
        assertEquals(1f, c.outlineWidth, 0f)
        assertEquals(1f, c.shadow, 0f)
        assertEquals(90f, c.angle, 1e-3f)
        assertEquals(270f, CutoutLook.clamp(CutoutState(angle = -90f)).angle, 1e-3f)
    }

    @Test fun clampReplacesNaNWithDefaults() {
        val d = CutoutState()
        val c = CutoutLook.clamp(
            CutoutState(
                feather = Float.NaN, shift = Float.NaN, blur = Float.NaN, outlineWidth = Float.NaN,
                shadow = Float.NaN, angle = Float.NaN,
            ),
        )
        assertEquals(d.feather, c.feather, 0f)
        assertEquals(d.shift, c.shift, 0f)
        assertEquals(d.blur, c.blur, 0f)
        assertEquals(d.outlineWidth, c.outlineWidth, 0f)
        assertEquals(d.shadow, c.shadow, 0f)
        assertEquals(d.angle, c.angle, 0f)
        assertEquals(1f, CutoutLook.clamp(CutoutState(shift = Float.POSITIVE_INFINITY)).shift, 0f)
    }

    @Test fun identityWithoutMaskOrWithKeepAndNoEffects() {
        assertTrue(CutoutLook.isIdentity(CutoutState(background = "blur", shadow = 1f), hasMask = false))
        assertTrue(CutoutLook.isIdentity(CutoutState(), hasMask = true))
        assertFalse(CutoutLook.isIdentity(CutoutState(outlineWidth = 0.1f), hasMask = true))
        assertFalse(CutoutLook.isIdentity(CutoutState(shadow = 0.1f), hasMask = true))
        assertFalse(CutoutLook.isIdentity(CutoutState(background = "color"), hasMask = true))
    }

    @Test fun needsAlphaOnlyForTransparent() {
        assertTrue(CutoutLook.needsAlpha(CutoutState(background = "transparent")))
        listOf("keep", "color", "gradient", "blur").forEach {
            assertFalse(CutoutLook.needsAlpha(CutoutState(background = it)))
        }
    }
}
