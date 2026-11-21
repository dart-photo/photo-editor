package app.lumen.editor.engine

import app.lumen.editor.model.CutoutState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundPlateTest {
    @Test fun coverFitFillsTheOutputCentred() {
        // 400×200 plate on a 100×100 output: height decides, 200×100, 50 px overflow each side.
        assertArrayEquals(floatArrayOf(-50f, 0f, 150f, 100f), BackgroundPlate.placement(400, 200, 100, 100, 1f, 0f, 0f), 1e-4f)
    }

    @Test fun positionSlidesWithinTheOverflow() {
        assertArrayEquals(floatArrayOf(0f, 0f, 200f, 100f), BackgroundPlate.placement(400, 200, 100, 100, 1f, -1f, 0f), 1e-4f)
        assertArrayEquals(floatArrayOf(-100f, 0f, 100f, 100f), BackgroundPlate.placement(400, 200, 100, 100, 1f, 1f, 0f), 1e-4f)
    }

    @Test fun zoomIsClampedAndAlwaysCovers() {
        val r = BackgroundPlate.placement(100, 100, 100, 100, 9f, 0f, 1f)
        assertEquals(400f, r[2] - r[0], 1e-3f) // clamped to 4×
        assertTrue(r[0] <= 0f && r[1] <= 0f && r[2] >= 100f && r[3] >= 100f)
        val small = BackgroundPlate.placement(100, 100, 100, 100, 0.2f, 0f, 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 100f, 100f), small, 1e-4f)
    }

    @Test fun photoBackgroundNeedsMaskAndPhoto() {
        val c = CutoutState(background = "image", bgImage = "/d/bg.jpg")
        assertTrue(BackgroundPlate.active(c, hasMask = true))
        assertFalse(BackgroundPlate.active(c, hasMask = false))
        assertFalse(BackgroundPlate.active(c.copy(bgImage = null), hasMask = true))
    }

    @Test fun clampKeepsImageBackgroundOnlyWithItsPhoto() {
        assertEquals("image", CutoutLook.clamp(CutoutState(background = "image", bgImage = "/d/bg.jpg")).background)
        assertEquals("keep", CutoutLook.clamp(CutoutState(background = "image")).background)
        val k = CutoutLook.clamp(CutoutState(background = "image", bgImage = "x", bgScale = Float.NaN, bgX = 5f, bgY = -5f))
        assertEquals(1f, k.bgScale)
        assertEquals(1f, k.bgX)
        assertEquals(-1f, k.bgY)
    }
}
