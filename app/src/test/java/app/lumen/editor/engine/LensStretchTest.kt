package app.lumen.editor.engine

import app.lumen.editor.model.CropState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LensStretchTest {
    private val aspect = 4f / 3f

    @Test fun defaultsAreIdentity() {
        val m = Geometry.lensMap(0.2f, 0.9f, 0f, 0f, aspect)
        assertEquals(0.2f, m.first, 1e-6f); assertEquals(0.9f, m.second, 1e-6f)
        assertEquals(1f, Geometry.stretchFactor(CropState()), 0f)
        assertEquals(400 to 300, Geometry.outputSize(400, 300, CropState()))
        assertEquals(0.37f, Geometry.unstretchY(0.37f, CropState()), 0f)
    }

    @Test fun stretchGrowsOutputHeight() {
        val c = CropState(stretchTop = 0.5f, stretchBottom = 0.9f, stretchAmount = 1f)
        assertEquals(1.4f, Geometry.stretchFactor(c), 1e-5f)
        assertEquals(400 to 420, Geometry.outputSize(400, 300, c))
    }

    @Test fun maxSideCapHoldsOnStretchedHeight() {
        val c = CropState(stretchTop = 0f, stretchBottom = 1f, stretchAmount = 1f)   // height x2
        val (w, h) = Geometry.outputSize(1000, 1000, c, maxSide = 1500)
        assertTrue(maxOf(w, h) <= 1500); assertEquals(1500, h); assertEquals(750, w)
    }

    @Test fun unstretchIsMonotonicAndAnchored() {
        val c = CropState(stretchTop = 0.4f, stretchBottom = 0.8f, stretchAmount = 0.7f)
        assertEquals(0f, Geometry.unstretchY(0f, c), 1e-6f); assertEquals(1f, Geometry.unstretchY(1f, c), 1e-5f)
        var prev = -1f
        for (i in 0..100) { val v = Geometry.unstretchY(i / 100f, c); assertTrue(v >= prev); prev = v }
        // The end of the stretched band maps back to the original band bottom.
        val h = Geometry.stretchFactor(c)
        val bandEnd = (0.4f + 0.4f * 1.7f) / h
        assertEquals(0.8f, Geometry.unstretchY(bandEnd, c), 1e-5f)
        for (i in 0..20) { val y = i / 20f; assertEquals(y, Geometry.stretchY(Geometry.unstretchY(y, c), c), 1e-5f) }
    }

    @Test fun roundTripWithLensStretchRotationAndPerspective() {      // Review Focus 2
        val crop = CropState(0.1f, 0.05f, 0.95f, 0.9f, quarterTurns = 1, straighten = 5f, perspectiveH = 0.3f, perspectiveV = -0.2f,
            lensK1 = 0.8f, lensK2 = -0.5f, stretchTop = 0.3f, stretchBottom = 0.7f, stretchAmount = 0.6f)
        for (i in 0..8) for (j in 0..8) {
            val ox = 0.05f + 0.9f * i / 8f
            val oy = 0.05f + 0.9f * j / 8f
            val s = Geometry.outputToSource(ox, oy, 400, 300, crop)
            val o = Geometry.sourceToOutput(s.first, s.second, 400, 300, crop)
            assertEquals("x at $i,$j", ox, o.first, 1e-3f); assertEquals("y at $i,$j", oy, o.second, 1e-3f)
        }
    }

    @Test fun lensRoundTripBothSigns() {
        for ((k1, k2) in listOf(0.8f to -0.5f, -0.9f to 0.3f, 1f to 1f, -1f to 0f)) for (i in 0..8) for (j in 0..8) {
            val u = i / 8f; val v = j / 8f
            val m = Geometry.lensMap(u, v, k1, k2, aspect)
            val b = Geometry.lensUnmap(m.first, m.second, k1, k2, aspect)
            assertEquals(u, b.first, 1e-4f); assertEquals(v, b.second, 1e-4f)
        }
    }

    @Test fun barrelCorrectionNeverSamplesOutsideAtCorners() {        // Review Focus 3
        for (k1 in listOf(0.5f, 1f)) for (u in listOf(0f, 1f)) for (v in listOf(0f, 1f)) {
            val m = Geometry.lensMap(u, v, k1, 0f, aspect)
            assertTrue(m.first in -1e-5f..1f + 1e-5f && m.second in -1e-5f..1f + 1e-5f)
        }
    }

    @Test fun extremeAndNanValuesAreRepaired() {                       // Review Focus 1
        val m = Geometry.lensMap(0.1f, 0.2f, 5f, Float.NaN, aspect)
        assertTrue(m.first.isFinite() && m.second.isFinite())
        val same = Geometry.lensMap(0.1f, 0.2f, 1f, 0f, aspect)
        assertEquals(same.first, m.first, 1e-6f)
        val c = CropState(stretchTop = 0.9f, stretchBottom = 0.2f, stretchAmount = Float.NaN)
        assertEquals(1f, Geometry.stretchFactor(c), 0f)
        val c2 = CropState(stretchTop = 0.9f, stretchBottom = 0.2f, stretchAmount = 3f)
        val f = Geometry.stretchFactor(c2)
        assertTrue(f.isFinite() && f in 1f..2f)
        assertTrue(Geometry.unstretchY(0.5f, c2).isFinite())
        val c3 = CropState(stretchTop = Float.NaN, stretchBottom = Float.NaN, stretchAmount = 1f)
        assertTrue(Geometry.stretchFactor(c3).isFinite())
    }
}
