package app.lumen.editor.engine

import java.util.Random
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DenoiseMathTest {
    private fun pack(r: Int, g: Int, b: Int, a: Int = 255) =
        (a shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

    private fun luma(p: Int) = 0.299 * ((p shr 16) and 255) + 0.587 * ((p shr 8) and 255) + 0.114 * (p and 255)

    private fun std(v: DoubleArray): Double {
        val m = v.average()
        return sqrt(v.sumOf { (it - m) * (it - m) } / v.size)
    }

    // Grey 128 with independent noise per channel (luma + chroma noise), sd ~ [sd].
    private fun noisyGrey(w: Int, h: Int, sd: Double, seed: Long = 1): IntArray {
        val rnd = Random(seed)
        return IntArray(w * h) {
            pack((128 + rnd.nextGaussian() * sd).toInt(), (128 + rnd.nextGaussian() * sd).toInt(), (128 + rnd.nextGaussian() * sd).toInt())
        }
    }

    private fun chromaStd(px: IntArray): Double = std(DoubleArray(px.size) { val p = px[it]; ((p shr 16) and 255) - (p and 255).toDouble() })
    private fun lumaStd(px: IntArray): Double = std(DoubleArray(px.size) { luma(px[it]) })

    @Test fun levelZeroIsOffAndReturnsInput() {
        assertNull(DenoiseMath.level(0))
        assertNull(DenoiseMath.level(4))
        val px = noisyGrey(16, 16, 10.0)
        assertSame(px, DenoiseMath.filter(px, 16, 16, 0))
    }

    @Test fun noiseDropsMoreAtHigherLevels() {
        val w = 300; val h = 200
        val px = noisyGrey(w, h, 6.0)
        val before = lumaStd(px)
        val s = (1..3).map { lumaStd(DenoiseMath.filter(px, w, h, it)) }
        assertTrue("$before $s", s[0] < before * 0.85)
        assertTrue("$s", s[1] < s[0])
        assertTrue("$s", s[2] < s[1])
    }

    @Test fun chromaNoiseDropsMoreThanLumaNoise() {
        val w = 300; val h = 200
        val px = noisyGrey(w, h, 6.0)
        val out = DenoiseMath.filter(px, w, h, 2)
        val lumaKept = lumaStd(out) / lumaStd(px)
        val chromaKept = chromaStd(out) / chromaStd(px)
        assertTrue("luma $lumaKept chroma $chromaKept", chromaKept < lumaKept)
        assertTrue("chroma $chromaKept", chromaKept < 0.4)
    }

    @Test fun stepEdgeStaysSharp() {
        val w = 200; val h = 100
        val rnd = Random(3)
        val px = IntArray(w * h) { i ->
            val v = (if (i % w < w / 2) 50 else 200) + (rnd.nextGaussian() * 6).toInt()
            pack(v, v, v)
        }
        val out = DenoiseMath.filter(px, w, h, 3)
        // Mean contrast between the columns right next to the edge.
        var a = 0.0; var b = 0.0
        for (y in 0 until h) { a += luma(out[y * w + w / 2 - 1]); b += luma(out[y * w + w / 2]) }
        assertTrue("${(b - a) / h}", (b - a) / h > 0.9 * 150)
    }

    @Test fun alphaIsKept() {
        val px = IntArray(64 * 64) { pack(100, 120, 140, if (it % 2 == 0) 255 else 128) }
        val out = DenoiseMath.filter(px, 64, 64, 2)
        for (i in px.indices) assertEquals(px[i] ushr 24, out[i] ushr 24)
    }

    @Test fun tiledEqualsUntiled() {
        val w = 301; val h = 187
        val px = noisyGrey(w, h, 15.0, seed = 9)
        for (level in 1..3) {
            val whole = DenoiseMath.filter(px, w, h, level)
            assertArrayEquals("level $level", whole, DenoiseMath.filterTiled(px, w, h, level, tile = 64))
        }
    }

    @Test fun tilesCoverThePhotoOnceWithMargins() {
        val tiles = DenoiseMath.tiles(130, 70, 64, 5)
        val seen = IntArray(130 * 70)
        for (t in tiles) {
            for (y in t.y0 until t.y1) for (x in t.x0 until t.x1) seen[y * 130 + x]++
            assertEquals(maxOf(0, t.x0 - 5), t.ex0)
            assertEquals(minOf(130, t.x1 + 5), t.ex1)
        }
        assertTrue(seen.all { it == 1 })
    }

    @Test fun radiusScalesWithResolution() {
        val l = DenoiseMath.level(3)!!
        val small = DenoiseMath.radii(l, 1500)
        val big = DenoiseMath.radii(l, 3000)
        assertTrue(small.first >= 1)
        assertEquals(2.0, big.second.toDouble() / small.second, 0.2)
        assertTrue(big.first > small.first)
        assertEquals(2 * maxOf(big.first, big.second) + 1, DenoiseMath.margin(l, 3000))
    }
}
