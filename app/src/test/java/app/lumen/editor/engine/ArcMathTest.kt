package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class ArcMathTest {
    @Test fun nearZeroArcIsStraight() {
        assertNull(ArcMath.geometry(300f, 40f, 0f))
        assertNull(ArcMath.geometry(300f, 40f, 0.005f))
        assertNull(ArcMath.geometry(300f, 40f, Float.NaN))
        assertNull(ArcMath.geometry(0f, 40f, 0.5f))
    }

    @Test fun radiusMakesTheArcAsLongAsTheText() {
        val a = ArcMath.geometry(300f, 40f, 0.5f)!!
        assertEquals(150f, a.sweepDeg, 1e-3f)
        assertEquals(300f, a.radius * (a.sweepDeg / 180f * PI.toFloat()), 1e-2f)
        assertTrue(a.upward)
        // Upward arch runs left to right over the top of its circle.
        assertEquals(-165f, a.startDeg, 1e-3f)
    }

    @Test fun negativeArcBendsDownward() {
        val a = ArcMath.geometry(300f, 40f, -0.5f)!!
        assertTrue(!a.upward)
        assertEquals(165f, a.startDeg, 1e-3f)
        assertEquals(-150f, a.signedSweepDeg, 1e-3f)
    }

    @Test fun fullArcSweepsThreeHundredDegrees() {
        assertEquals(300f, ArcMath.geometry(300f, 40f, 1f)!!.sweepDeg, 1e-3f)
        assertEquals(300f, ArcMath.geometry(300f, 40f, 4f)!!.sweepDeg, 1e-3f)
    }

    @Test fun boxGetsTallerAndNarrowerWithMoreArc() {
        val small = ArcMath.geometry(300f, 40f, 0.1f)!!
        val big = ArcMath.geometry(300f, 40f, 0.6f)!!
        assertTrue(big.boxH > small.boxH)
        assertTrue(big.boxW < small.boxW)
        // A slight arc is about as wide as the text plus the glyph height margin.
        assertTrue(small.boxW in 280f..320f)
    }

    @Test fun boxHoldsTheGlyphBandOnTheRightSide() {
        val up = ArcMath.geometry(300f, 40f, 0.5f)!!
        // Glyphs stand outside an upward arch: the top of the box is above the top of the baseline circle.
        assertTrue(up.minY <= -up.radius - 40f * 0.9f)
        val down = ArcMath.geometry(300f, 40f, -0.5f)!!
        // Downward: the glyphs sit inside the circle, the box bottom reaches just below the baseline.
        assertTrue(down.maxY >= down.radius)
        assertTrue(down.maxY <= down.radius + 40f * 0.4f)
    }
}
