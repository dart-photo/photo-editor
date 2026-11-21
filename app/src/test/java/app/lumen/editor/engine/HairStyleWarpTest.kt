package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.HairState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

class HairStyleWarpTest {
    private val n = 128
    private val size = HairStyleWarp.SIZE
    private val face = SynthFaces.face(cx = 0.5f, cy = 0.57f, scale = 0.5f)

    /** Hair: ellipse (0.5, 0.55; 0.27 × 0.36) minus the face ellipse (0.5, 0.57; 0.16 × 0.21). */
    private fun head(): Mask {
        val a = ByteArray(n * n)
        for (y in 0 until n) for (x in 0 until n) {
            val u = (x + 0.5f) / n
            val v = (y + 0.5f) / n
            val inHair = hypot((u - 0.5f) / 0.27f, (v - 0.55f) / 0.36f) < 1f
            val inFace = hypot((u - 0.5f) / 0.16f, (v - 0.57f) / 0.21f) < 1f
            if (inHair && !inFace) a[y * n + x] = 255.toByte()
        }
        return Mask(n, n, a)
    }

    private fun state(style: String, amount: Float = 1f) = HairState(maskId = "m", style = style, styleAmount = amount)
    private fun build(style: String, amount: Float = 1f, m: Mask = head()) = HairStyleWarp.build(m, state(style, amount), listOf(face), 1f)
    private fun ox(f: FloatArray, u: Float, v: Float) = f[((v * size).toInt() * size + (u * size).toInt()) * 2]
    private fun oy(f: FloatArray, u: Float, v: Float) = f[((v * size).toInt() * size + (u * size).toInt()) * 2 + 1]

    @Test fun offWhenNoStyleOrZeroAmount() {
        assertNull(build("none"))
        assertNull(build("curls", 0f))
        assertNull(build("bogus"))
        assertTrue(HairStyleWarp.isActive(state("curls")))
        assertTrue(!HairStyleWarp.isActive(state("curls", 0f)))
        assertTrue(!HairStyleWarp.isActive(state("none")))
        assertTrue(!HairStyleWarp.isActive(state("curls").copy(maskId = null)))
    }

    @Test fun curlsWaveAcrossTheAxis() {
        val f = build("curls")!!
        // Left side of the hair, from the temple down: the sideways shift changes sign along the hair.
        var pos = 0
        var neg = 0
        var v = 0.45f
        while (v < 0.85f) {
            val d = ox(f, 0.29f, v)
            if (d > 0.002f) pos++
            if (d < -0.002f) neg++
            v += 0.01f
        }
        assertTrue("pos $pos neg $neg", pos >= 3 && neg >= 3)
    }

    @Test fun fluffyExpandsOutward() {
        val f = build("fluffy")!!
        // Outer edge of the hair: left side samples further right (towards the head), the top samples further down.
        assertTrue(ox(f, 0.25f, 0.55f) > 0.004f)
        assertTrue(oy(f, 0.5f, 0.2f) > 0.004f)
        assertTrue(ox(f, 0.75f, 0.55f) < -0.004f)
    }

    @Test fun straightFlattensWavyEdge() {
        // Hair block whose right edge waves 4 times: x < 0.6 + 0.04 sin(...), no face.
        val a = ByteArray(n * n)
        fun edge(v: Float) = 0.6f + 0.04f * sin((v - 0.1f) / 0.8f * 4f * 2f * Math.PI.toFloat())
        for (y in 0 until n) for (x in 0 until n) {
            val u = (x + 0.5f) / n
            val v = (y + 0.5f) / n
            if (v in 0.1f..0.9f && u > 0.3f && u < edge(v)) a[y * n + x] = 255.toByte()
        }
        val f = HairStyleWarp.build(Mask(n, n, a), state("straight"), emptyList(), 1f)!!
        // Bulge rows (edge 0.64): a pixel at 0.62 now samples past the hair edge; dip rows (edge 0.56): 0.58 samples hair.
        val bulge = 0.1f + 0.8f * (1f / 16f + 0.25f)
        val dip = 0.1f + 0.8f * (3f / 16f + 0.25f)
        assertTrue("bulge ${ox(f, 0.62f, bulge)}", 0.62f + ox(f, 0.62f, bulge) > edge(bulge) - 0.005f)
        assertTrue("dip ${ox(f, 0.58f, dip)}", 0.58f + ox(f, 0.58f, dip) < edge(dip))
        // Deep inside the hair nothing moves.
        assertEquals(0f, ox(f, 0.33f, 0.5f), 1e-3f)
    }

    @Test fun neverFolds() {
        for (style in listOf("curls", "fluffy", "straight")) {
            val f = build(style)!!
            val r = HairStyleWarp.jacobianRange(f, 1f)
            assertTrue("$style ${r[0]}..${r[1]}", r[0] >= 0.74f && r[1] <= 1.34f)
        }
        // Wide source too.
        val f = HairStyleWarp.build(head(), state("fluffy"), emptyList(), 1.6f)!!
        val r = HairStyleWarp.jacobianRange(f, 1.6f)
        assertTrue("${r[0]}..${r[1]}", r[0] >= 0.74f && r[1] <= 1.34f)
    }

    @Test fun faceStaysStill() {
        for (style in listOf("curls", "fluffy", "straight")) {
            val f = build(style)!!
            for ((u, v) in listOf(0.5f to 0.57f, 0.45f to 0.62f, 0.55f to 0.5f)) {
                assertTrue("$style $u,$v", hypot(ox(f, u, v), oy(f, u, v)) < 1e-3f)
            }
        }
    }

    @Test fun farBackgroundStill() {
        for (style in listOf("curls", "fluffy", "straight")) {
            val f = build(style)!!
            for ((u, v) in listOf(0.03f to 0.03f, 0.97f to 0.97f, 0.03f to 0.97f)) {
                assertEquals(0f, hypot(ox(f, u, v), oy(f, u, v)), 1e-6f)
            }
        }
    }

    @Test fun capFoldBringsAFoldingFieldIntoRange() {
        val f = FloatArray(size * size * 2)
        for (y in 0 until size) for (x in 0 until size) {
            val u = (x + 0.5f) / size - 0.5f
            val v = (y + 0.5f) / size - 0.5f
            val q = hypot(u, v) / 0.3f
            if (q < 1f) {
                val k = 1.5f * (1 - q * q) * (1 - q * q)
                f[(y * size + x) * 2] = -u * k
                f[(y * size + x) * 2 + 1] = -v * k
            }
        }
        assertTrue(HairStyleWarp.jacobianRange(f, 1f)[0] < 0.5f)
        val capped = HairStyleWarp.capFold(f, 1f)
        val r = HairStyleWarp.jacobianRange(capped, 1f)
        assertTrue("${r[0]}..${r[1]}", r[0] >= 0.74f && r[1] <= 1.34f)
        assertTrue(abs(capped[(128 * size + 140) * 2]) > 0f)
    }
}
