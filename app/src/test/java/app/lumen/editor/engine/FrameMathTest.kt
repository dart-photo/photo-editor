package app.lumen.editor.engine

import app.lumen.editor.model.FrameState
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameMathTest {
    private fun inside(l: FrameMath.Layout) {
        assertTrue(l.canvasW in 1..FrameMath.MAX_SIDE && l.canvasH in 1..FrameMath.MAX_SIDE)
        assertTrue(l.imageW >= 1 && l.imageH >= 1)
        assertTrue(l.left >= 0 && l.top >= 0)
        assertTrue(l.left + l.imageW <= l.canvasW && l.top + l.imageH <= l.canvasH)
    }

    @Test fun zeroPaddingSameAspectIsIdentity() {
        val l = FrameMath.layout(800, 600, FrameState(active = true, padding = 0f))
        assertEquals(FrameMath.Layout(800, 600, 0, 0, 800, 600), l)
    }

    @Test fun paddingCentresImageWithEqualMargins() {
        val l = FrameMath.layout(1000, 500, FrameState(active = true, padding = 0.1f))
        assertEquals(l.left, l.top)
        assertEquals(1000, l.imageW)
        assertEquals(500, l.imageH)
        assertEquals(1000 + 2 * l.left, l.canvasW)
        assertEquals(500 + 2 * l.top, l.canvasH)
        // The margin is padding x the canvas short side.
        assertEquals(0.1 * l.canvasH, l.left.toDouble(), 1.0)
    }

    @Test fun squareAspectLetterboxesWideImage() {
        val l = FrameMath.layout(1000, 500, FrameState(active = true, aspectW = 1, aspectH = 1, padding = 0f))
        assertEquals(1000, l.canvasW)
        assertEquals(1000, l.canvasH)
        assertEquals(250, l.top)
        assertEquals(0, l.left)
    }

    @Test fun hugeImageWithMaxPaddingStaysWithinLimit() {
        val l = FrameMath.layout(8192, 8192, FrameState(active = true, padding = 0.3f))
        assertTrue(l.canvasW <= FrameMath.MAX_SIDE && l.canvasH <= FrameMath.MAX_SIDE)
        assertTrue(l.imageW < 8192)
        inside(l)
        assertTrue(kotlin.math.abs(l.left - (l.canvasW - l.imageW - l.left)) <= 1)
    }

    @Test fun tinyImageKeepsPositiveSizes() {
        val l = FrameMath.layout(1, 1, FrameState(active = true, padding = 0.3f))
        assertTrue(l.imageW >= 1)
        inside(l)
        inside(FrameMath.layout(0, -5, FrameState(active = true, aspectW = 0, aspectH = 0, padding = 1f)))
    }

    @Test fun degenerateAspectDoesNotDivideByZero() {
        inside(FrameMath.layout(300, 200, FrameState(active = true, aspectW = 0, aspectH = 5)))
        inside(FrameMath.layout(300, 200, FrameState(active = true, aspectW = -3, aspectH = 4, padding = Float.NaN)))
    }

    @Test fun clampFixesFields() {
        val c = FrameMath.clamp(FrameState(padding = 5f, cornerRadius = -1f, background = "weird", aspectW = -1, aspectH = 3))
        assertEquals(0.3f, c.padding, 0f)
        assertEquals(0f, c.cornerRadius, 0f)
        assertEquals("color", c.background)
        assertEquals(0, c.aspectW)
        assertEquals(0, c.aspectH)
        val n = FrameMath.clamp(FrameState(padding = Float.NaN, cornerRadius = Float.NaN))
        assertEquals(0.05f, n.padding, 0f)
        assertEquals(0f, n.cornerRadius, 0f)
        assertEquals(0.2f, FrameMath.clamp(FrameState(cornerRadius = 9f)).cornerRadius, 0f)
        assertEquals("blur", FrameMath.clamp(FrameState(background = "blur")).background)
    }

    @Test fun randomCombinationsAlwaysFit() {
        val rnd = Random(42)
        val aspects = listOf(0 to 0, 1 to 1, 4 to 5, 3 to 4, 9 to 16, 16 to 9)
        repeat(50) {
            val (aw, ah) = aspects[rnd.nextInt(aspects.size)]
            val f = FrameState(active = true, aspectW = aw, aspectH = ah, padding = rnd.nextFloat() * 0.3f)
            inside(FrameMath.layout(1 + rnd.nextInt(9000), 1 + rnd.nextInt(9000), f))
        }
    }

    @Test fun sizePresetsAreSane() {
        val ids = FrameMath.SIZE_PRESETS.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(FrameMath.SIZE_PRESETS.size, FrameMath.SIZE_PRESETS.map { it.labelRes }.toSet().size)
        assertTrue(FrameMath.SIZE_PRESETS.all { it.w >= 0 && it.h >= 0 })
        assertTrue("original" in ids)
        assertTrue(FrameMath.SIZE_PRESETS.first { it.id == "original" }.let { it.w == 0 && it.h == 0 })
    }

    @Test fun mirrorReflectsIntoRange() {
        assertEquals(3f, FrameMath.mirror(-3f, 10f), 1e-4f)
        assertEquals(8f, FrameMath.mirror(12f, 10f), 1e-4f)
        assertEquals(5f, FrameMath.mirror(25f, 10f), 1e-4f)
        assertEquals(7f, FrameMath.mirror(7f, 10f), 1e-4f)
        assertEquals(0f, FrameMath.mirror(Float.NaN, 10f), 0f)
        assertEquals(0f, FrameMath.mirror(5f, 0f), 0f)
    }

    @Test fun clampKeepsNewBackgrounds() {
        assertEquals("mirror", FrameMath.clamp(FrameState(background = "mirror")).background)
        assertEquals("edge", FrameMath.clamp(FrameState(background = "edge")).background)
    }

    @Test fun polaroidLeavesAThickBottomMargin() {
        val l = FrameMath.layout(1000, 800, FrameState(active = true, padding = 0.05f, style = "polaroid"))
        inside(l)
        val bottom = l.canvasH - l.top - l.imageH
        assertEquals(l.left, l.canvasW - l.left - l.imageW)
        assertEquals(l.left.toDouble(), l.top.toDouble(), 1.0)
        assertEquals(3.0 * l.top, bottom.toDouble(), 2.0)
        // With a ratio preset the photo moves up instead of the canvas growing.
        val r = FrameMath.layout(1000, 800, FrameState(active = true, padding = 0.05f, aspectW = 4, aspectH = 5, style = "polaroid"))
        inside(r)
        assertTrue(r.canvasH - r.top - r.imageH > 2 * r.top)
    }

    @Test fun unknownFrameStyleFallsBackToNone() {
        assertEquals("none", FrameMath.clamp(FrameState(style = "lace")).style)
        assertEquals("film", FrameMath.clamp(FrameState(style = "film")).style)
    }
}
