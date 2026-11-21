package app.lumen.editor.engine

import app.lumen.editor.model.Adjustments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LowLightTest {
    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun photo(w: Int, h: Int, f: (Int, Int) -> Int) = IntArray(w * h) { f(it % w, it / w) }

    @Test fun darkPhotoGetsStrongLiftAndLowDenoise() {
        val px = photo(100, 80) { x, _ -> grey(15 + x / 4) }
        val fix = LowLight.suggest(px, 100, 80)
        assertTrue("$fix", fix.localTone >= 0.5f)
        assertTrue("$fix", fix.shadows > 0f)
        assertTrue("$fix", fix.denoise >= 1)
    }

    @Test fun wellExposedPhotoGetsOnlyAGentleTouch() {
        val px = photo(100, 80) { x, _ -> grey(60 + x * 15 / 10) }
        val fix = LowLight.suggest(px, 100, 80)
        assertTrue("$fix", fix.localTone <= 0.35f)
        assertEquals(1, fix.denoise)
    }

    @Test fun backlitPhotoPullsHighlightsDown() {
        // Top quarter clipped sky, the rest dark.
        val px = photo(100, 80) { _, y -> if (y < 20) grey(252) else grey(25) }
        val fix = LowLight.suggest(px, 100, 80)
        assertTrue("$fix", fix.highlights < 0f)
        assertTrue("$fix", fix.localTone >= 0.5f)
    }

    @Test fun mergeWritesOnlyItsFieldsAndKeepsAStrongerDenoise() {
        val cur = Adjustments(exposure = 0.3f, denoise = 3, saturation = 0.2f)
        val m = LowLight.merge(cur, LowLight.Fix(localTone = 0.6f, shadows = 0.3f, highlights = -0.2f, denoise = 1))
        assertEquals(0.3f, m.exposure)
        assertEquals(0.2f, m.saturation)
        assertEquals(0.6f, m.localTone)
        assertEquals(0.3f, m.shadows)
        assertEquals(-0.2f, m.highlights)
        assertEquals(3, m.denoise)
        assertEquals(1, LowLight.merge(Adjustments(), LowLight.Fix(0.5f, 0.2f, 0f, 1)).denoise)
    }

    @Test fun emptyInputIsNeutral() {
        val fix = LowLight.suggest(IntArray(0), 0, 0)
        assertEquals(0f, fix.localTone)
        assertEquals(0, fix.denoise)
    }
}
