package app.lumen.editor.engine

import app.lumen.editor.model.AdjustKey
import app.lumen.editor.model.Adjustments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoEnhanceTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun solid(w: Int, h: Int, c: Int) = IntArray(w * h) { c }

    private fun assertSane(a: Adjustments) {
        for (k in AdjustKey.entries) {
            val v = a[k]
            assertTrue("$k=$v", v.isFinite() && v >= k.min && v <= k.max)
        }
    }

    @Test fun flatGrayIsNeutral() {
        val a = AutoEnhance.analyze(solid(16, 16, argb(128, 128, 128)), 16, 16)
        assertSane(a); assertEquals(0f, a.temperature, 1e-3f); assertEquals(0f, a.tint, 1e-3f)
    }

    @Test fun degenerateInputsDoNotCrash() { // Review Focus 5
        assertSane(AutoEnhance.analyze(solid(8, 8, argb(0, 0, 0)), 8, 8))
        assertSane(AutoEnhance.analyze(solid(8, 8, argb(255, 255, 255)), 8, 8))
        assertSane(AutoEnhance.analyze(intArrayOf(argb(10, 20, 30)), 1, 1))
        assertSane(AutoEnhance.analyze(IntArray(0), 0, 0))
        assertSane(AutoEnhance.analyze(IntArray(0), 5, 5))
    }

    @Test fun darkImageGetsPositiveExposure() {
        val px = IntArray(100) { argb(40 + it % 30, 40 + it % 30, 40 + it % 30) }
        assertTrue(AutoEnhance.analyze(px, 10, 10).exposure > 0f)
    }

    @Test fun blueCastGetsPositiveTemperature() {
        val px = IntArray(100) { argb(90, 100, 130) }
        assertTrue(AutoEnhance.analyze(px, 10, 10).temperature > 0f)
    }

    @Test fun backlitGetsShadowsAndHighlights() {
        val px = IntArray(100) { i -> when { i < 40 -> argb(20, 20, 20); i < 60 -> argb(240, 240, 240); else -> argb(128, 128, 128) } }
        val a = AutoEnhance.analyze(px, 10, 10)
        assertTrue(a.shadows > 0f); assertTrue(a.highlights < 0f)
    }

    @Test fun mergeKeepsUserSliders() {
        val m = AutoEnhance.merge(Adjustments(contrast = 0.3f, grain = 0.2f, sharpen = 0.5f), Adjustments(exposure = 0.2f))
        assertEquals(0.3f, m.contrast, 0f); assertEquals(0.2f, m.grain, 0f); assertEquals(0.5f, m.sharpen, 0f); assertEquals(0.2f, m.exposure, 0f)
    }
}
