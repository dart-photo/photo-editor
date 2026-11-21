package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlyawayMathTest {
    private val w = 200

    /** Hair (luma 0.15) above y = 80 on a 0.8 background; flyaways: 1 px dark lines at x 50 / 70 from y 80 to 90. */
    private fun scene(): Pair<ByteArray, FloatArray> {
        val a = ByteArray(w * w) { if (it / w < 80) 255.toByte() else 0 }
        val l = FloatArray(w * w) { if (it / w < 80) 0.15f else 0.8f }
        for (y in 80 until 90) { l[y * w + 50] = 0.2f; l[y * w + 70] = 0.2f }
        // A line far from the hair (a twig, not a flyaway).
        for (y in 140 until 165) l[y * w + 100] = 0.2f
        return a to l
    }

    private fun hit(hole: ByteArray, x: Int, y: Int) = hole[y * w + x].toInt() != 0

    @Test fun flyawaysNextToTheHairAreInTheHole() {
        val (a, l) = scene()
        val hole = FlyawayMath.hole(a, l, w, w, emptyList())!!
        assertTrue(hit(hole, 50, 86))
        assertTrue(hit(hole, 70, 86))
    }

    @Test fun flatBackgroundFarLinesAndHairAreLeftAlone() {
        val (a, l) = scene()
        val hole = FlyawayMath.hole(a, l, w, w, emptyList())!!
        assertTrue(!hit(hole, 150, 86)) // flat background in the band
        assertTrue(!hit(hole, 100, 150)) // line far from the hair
        assertTrue(!hit(hole, 50, 70)) // hair itself
        assertTrue(!hit(hole, 150, 81)) // the plain hair edge is not a flyaway
    }

    @Test fun noFlyawaysGivesNull() {
        val a = ByteArray(w * w) { if (it / w < 80) 255.toByte() else 0 }
        val l = FloatArray(w * w) { if (it / w < 80) 0.15f else 0.8f }
        assertNull(FlyawayMath.hole(a, l, w, w, emptyList()))
        assertNull(FlyawayMath.hole(ByteArray(w * w), l, w, w, emptyList()))
    }

    @Test fun eyesAndBrowsAreExcluded() {
        val (a, l) = scene()
        // Face whose left eye sits in the band at (0.428, 0.422) = (85, 84) px; a dark lash line there.
        val face = SynthFaces.face(cx = 0.5f, cy = 0.47f, scale = 0.6f)
        for (x in 80 until 92) l[84 * w + x] = 0.1f
        val hole = FlyawayMath.hole(a, l, w, w, listOf(face))
        assertTrue(hole == null || !hit(hole, 85, 84))
    }

    @Test fun keepHoleClearsEverythingOutsideTheHole() {
        val hole = ByteArray(w * w)
        hole[12 * w + 11] = 255.toByte()
        val rect = intArrayOf(10, 10, 14, 14)
        val patch = IntArray(16) { 0xFF336699.toInt() }
        val out = FlyawayMath.keepHole(patch, rect, hole, w)
        assertEquals(0xFF336699.toInt(), out[2 * 4 + 1])
        assertEquals(0, out[0])
        assertEquals(1, out.count { it != 0 })
    }
}
