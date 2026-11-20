package app.lumen.editor.engine.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PoseMathTest {
    private fun arrays(n: Int = 33, vis: (Int) -> Float = { 0.9f }) =
        Triple(FloatArray(n) { it / 100f }, FloatArray(n) { 1f - it / 100f }, FloatArray(n) { vis(it) })

    @Test fun keepsOrderAndValues() {
        val (xs, ys, vs) = arrays { it / 40f }
        val pose = PoseMath.fromLandmarks(xs, ys, vs)!!
        for (i in 0 until 33) {
            assertEquals(xs[i], pose.x(i), 0f)
            assertEquals(ys[i], pose.y(i), 0f)
            assertEquals(vs[i], pose.visibility(i), 0f)
        }
    }

    @Test fun rejectsWrongSizes() {
        val (xs, ys, vs) = arrays(32)
        assertNull(PoseMath.fromLandmarks(xs, ys, vs))
        val (x2, y2, v2) = arrays()
        assertNull(PoseMath.fromLandmarks(x2, y2.copyOf(30), v2))
        assertNull(PoseMath.fromLandmarks(x2, y2, v2.copyOf(32)))
    }

    @Test fun rejectsInvisibleTorso() {
        val torso = setOf(Pose.LEFT_SHOULDER, Pose.RIGHT_SHOULDER, Pose.LEFT_HIP, Pose.RIGHT_HIP)
        val (xs, ys, vs) = arrays { if (it in torso) 0.1f else 1f }
        assertNull(PoseMath.fromLandmarks(xs, ys, vs))
        val (x2, y2, v2) = arrays { if (it == Pose.LEFT_HIP) 0.5f else if (it in torso) 0.1f else 1f }
        assertNotNull(PoseMath.fromLandmarks(x2, y2, v2))
    }

    @Test fun rejectsNonFinitePoints() {
        val (xs, ys, vs) = arrays()
        xs[5] = Float.NaN
        assertNull(PoseMath.fromLandmarks(xs, ys, vs))
    }

    @Test fun maskAveragesAreasAndNeverUpscales() {
        // 4x2 -> long side 2 -> 2x1, each cell averages a 2x2 block
        val conf = floatArrayOf(1f, 0f, 0.5f, 0.5f, 1f, 0f, 0.5f, 0.5f)
        val m = PoseMath.maskFrom(conf, 4, 2, 2)
        assertEquals(2, m.width)
        assertEquals(1, m.height)
        assertEquals(128, m.alpha[0].toInt() and 255)
        assertEquals(128, m.alpha[1].toInt() and 255)
        val same = PoseMath.maskFrom(conf, 4, 2, 1024)
        assertEquals(4, same.width)
        assertEquals(2, same.height)
    }

    @Test fun maskMapsOneTo255AndNanToZero() {
        val m = PoseMath.maskFrom(floatArrayOf(1f, Float.NaN, 2f, -1f), 2, 2, 8)
        assertEquals(255, m.alpha[0].toInt() and 255)
        assertEquals(0, m.alpha[1].toInt() and 255)
        assertEquals(255, m.alpha[2].toInt() and 255)
        assertEquals(0, m.alpha[3].toInt() and 255)
    }

    @Test fun nanDoesNotPoisonDownscaledCell() {
        val m = PoseMath.maskFrom(floatArrayOf(1f, Float.NaN, 1f, 1f), 2, 2, 1)
        assertEquals(1, m.width)
        assertEquals(191, m.alpha[0].toInt() and 255)
    }
}
