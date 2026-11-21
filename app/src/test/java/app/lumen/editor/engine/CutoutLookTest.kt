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
        // "image" needs its photo; without one it is repaired to keep (BackgroundPlateTest).
        CutoutLook.BACKGROUNDS.forEach { assertEquals(it, CutoutLook.clamp(CutoutState(background = it, bgImage = "/d/bg.jpg")).background) }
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

    @Test fun oldStatesClampToTheOldLook() {
        val c = CutoutLook.clamp(CutoutState())
        assertEquals("solid", c.outlineStyle)
        assertEquals(0f, c.outline2Width, 0f)
        assertEquals(0.01f, c.shadowX, 0f)
        assertEquals(0.015f, c.shadowY, 0f)
        assertEquals(0.5f, c.shadowBlur, 0f)
    }

    @Test fun clampCoversNewFields() {
        val c = CutoutLook.clamp(
            CutoutState(
                outlineStyle = "wavy", outline2Width = 3f, shadowX = 0.5f, shadowY = -0.5f, shadowBlur = -1f,
                edgeSmooth = 2f, hairRefine = -1f,
            ),
        )
        assertEquals("solid", c.outlineStyle)
        assertEquals(1f, c.outline2Width, 0f)
        assertEquals(0.1f, c.shadowX, 0f)
        assertEquals(-0.1f, c.shadowY, 0f)
        assertEquals(0f, c.shadowBlur, 0f)
        assertEquals(1f, c.edgeSmooth, 0f)
        assertEquals(0f, c.hairRefine, 0f)
        CutoutLook.STYLES.forEach { assertEquals(it, CutoutLook.clamp(CutoutState(outlineStyle = it)).outlineStyle) }
        val n = CutoutLook.clamp(CutoutState(shadowX = Float.NaN, shadowBlur = Float.NaN, outline2Width = Float.NaN))
        assertEquals(0.01f, n.shadowX, 0f)
        assertEquals(0.5f, n.shadowBlur, 0f)
        assertEquals(0f, n.outline2Width, 0f)
    }

    @Test fun secondOutlineBreaksIdentity() {
        assertFalse(CutoutLook.isIdentity(CutoutState(outline2Width = 0.2f), hasMask = true))
    }

    @Test fun styleIndexFollowsTheListAndUnknownIsSolid() {
        CutoutLook.STYLES.forEachIndexed { i, s -> assertEquals(i, CutoutLook.styleIndex(s)) }
        assertEquals(0, CutoutLook.styleIndex("nope"))
    }

    private fun cover(style: String, d: Float, w: Float = 10f, turn: Float = 0.1f) =
        CutoutLook.outlineCoverage(style, d, w, turn, count = 10f, cellLen = 2f * w, noiseA = 0.5f, noiseB = 1f)

    @Test fun everyStyleIsZeroInsideAndBeyondItsBand() {
        CutoutLook.STYLES.forEach {
            assertEquals(it, 0f, cover(it, 0f), 0f)
            assertEquals(it, 0f, cover(it, -3f), 0f)
            assertEquals(it, 0f, cover(it, 10f * 1.5f), 0f)
            assertEquals(it, 0f, CutoutLook.outlineCoverage(it, 5f, 0f, 0.1f, 10f, 20f, 0.5f, 1f), 0f)
        }
    }

    @Test fun solidIsFullInTheBandAndDoubleHasTwoLines() {
        assertEquals(1f, cover("solid", 5f), 0f)
        assertEquals(1f, cover("double", 1.5f), 0f) // inner line (0, w/3]
        assertEquals(0f, cover("double", 5f), 0f) // gap between the lines
        assertEquals(1f, cover("double", 9f), 0f) // outer line (2w/3, w]
    }

    @Test fun glowFadesOutward() {
        assertTrue(cover("glow", 1f) > cover("glow", 5f))
        assertTrue(cover("glow", 5f) > cover("glow", 9f))
        assertTrue(cover("glow", 9f) > 0f)
    }

    @Test fun dashedAndDotsAlternateAlongTheAngle() {
        assertEquals(1f, cover("dashed", 5f, turn = 0.02f), 0f) // fract(0.2) < 0.5
        assertEquals(0f, cover("dashed", 5f, turn = 0.07f), 0f) // fract(0.7) >= 0.5
        // Dots: the middle of a cell at mid band is full, the cell edge is empty.
        assertEquals(1f, CutoutLook.outlineCoverage("dots", 5f, 10f, 0.05f, 10f, 20f, 0.5f, 1f), 0f)
        assertEquals(0f, CutoutLook.outlineCoverage("dots", 5f, 10f, 0.0f, 10f, 20f, 0.5f, 1f), 0f)
    }

    @Test fun pencilIsRaggedAndHatched() {
        val wide = CutoutLook.outlineCoverage("pencil", 11f, 10f, 0f, 1f, 1f, 1f, 1f) // width * 1.2
        val narrow = CutoutLook.outlineCoverage("pencil", 11f, 10f, 0f, 1f, 1f, 0f, 1f) // width * 0.8
        assertTrue(wide > narrow)
        assertEquals(0.55f, CutoutLook.outlineCoverage("pencil", 5f, 10f, 0f, 1f, 1f, 0.5f, 0f), 1e-6f)
    }

    @Test fun secondOutlineSitsOutsideTheFirst() {
        val w1 = 10f
        val w2 = 6f
        val gap = CutoutLook.outlineGap("double", w1)
        assertEquals(1.5f, gap, 1e-6f)
        assertEquals(0f, CutoutLook.outlineGap("solid", w1), 0f)
        assertEquals(0f, CutoutLook.bandCoverage(5f, w1 + gap, w2), 0f)
        assertEquals(1f, CutoutLook.bandCoverage(w1 + gap + 3f, w1 + gap, w2), 0f)
        assertEquals(0f, CutoutLook.bandCoverage(w1 + gap + w2 + 2f, w1 + gap, w2), 0f)
        assertEquals(0f, cover("solid", w1 + 3f), 0f)
    }

    @Test fun needsAlphaOnlyForTransparent() {
        assertTrue(CutoutLook.needsAlpha(CutoutState(background = "transparent")))
        listOf("keep", "color", "gradient", "blur").forEach {
            assertFalse(CutoutLook.needsAlpha(CutoutState(background = it)))
        }
    }
}
