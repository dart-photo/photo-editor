package app.lumen.editor.engine

import app.lumen.editor.model.FilterLayer
import app.lumen.editor.model.FilterState
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LooksTest {
    private val n = Looks.N

    private fun texel(buf: ByteBuffer, r: Int, g: Int, b: Int, ch: Int): Int = buf.get(((g * n + b) * n + r) * 4 + ch).toInt() and 0xFF

    private fun same(a: ByteBuffer, b: ByteBuffer): Boolean {
        for (i in 0 until n * n * n * 4) if (a.get(i) != b.get(i)) return false
        return true
    }

    @Test fun noFilterAtAllIsNull() {
        assertNull(Looks.composite(FilterState()))
        assertNull(Looks.composite(FilterState(id = "none", stack = listOf(FilterLayer("none")))))
    }

    @Test fun oneFilterAtFullStrengthEqualsTexture() {
        for (id in listOf("warm", "film", "noir")) {
            assertTrue(id, same(Looks.composite(FilterState(id = id, intensity = 1f))!!, Looks.texture(id)))
        }
    }

    @Test fun stackOnlyFilterEqualsTexture() {
        val c = Looks.composite(FilterState(id = "none", stack = listOf(FilterLayer("vivid", 1f))))!!
        assertTrue(same(c, Looks.texture("vivid")))
    }

    @Test fun stackOfOneAtFullEqualsTheFilterAlone() {
        val c = Looks.composite(FilterState(id = "warm", intensity = 1f, stack = listOf(FilterLayer("none", 1f))))!!
        assertTrue(same(c, Looks.texture("warm")))
    }

    @Test fun twoFiltersComposeInOrder() {
        val ab = Looks.composite(FilterState(id = "warm", stack = listOf(FilterLayer("mono"))))!!
        val ba = Looks.composite(FilterState(id = "mono", stack = listOf(FilterLayer("warm"))))!!
        val warm = Looks.byId("warm")
        val mono = Looks.byId("mono")
        var differs = false
        for ((r, g, b) in listOf(Triple(4, 20, 30), Triple(16, 16, 16), Triple(30, 8, 2), Triple(0, 0, 0), Triple(32, 32, 32))) {
            val c = floatArrayOf(r / 32f, g / 32f, b / 32f)
            warm.transform(c)
            for (i in 0..2) c[i] = c[i].coerceIn(0f, 1f)
            mono.transform(c)
            for (ch in 0..2) {
                val want = c[ch].coerceIn(0f, 1f) * 255f
                // The second filter is looked up in a 33-point grid, so allow its interpolation error.
                assertTrue("rgb $r $g $b ch $ch", abs(texel(ab, r, g, b, ch) - want) <= 6f)
            }
            if (texel(ab, r, g, b, 0) != texel(ba, r, g, b, 0)) differs = true
        }
        assertTrue("order matters", differs)
    }

    @Test fun intensitiesBlend() {
        val half = Looks.composite(FilterState(id = "none", stack = listOf(FilterLayer("vivid", 0.5f))))!!
        val full = Looks.texture("vivid")
        val r = 5
        val g = 25
        val b = 12
        for (ch in 0..2) {
            val src = listOf(r, g, b)[ch] / 32f * 255f
            assertEquals((src + texel(full, r, g, b, ch)) / 2f, texel(half, r, g, b, ch).toFloat(), 1f)
        }
        val zero = Looks.composite(FilterState(id = "warm", intensity = 0f, stack = listOf(FilterLayer("vivid", 0f))))!!
        assertEquals(texel(Looks.texture("none"), 9, 3, 20, 1), texel(zero, 9, 3, 20, 1))
    }

    @Test fun customLooksJoinTheChain() {
        val id = "user:test-chain"
        Looks.registerCustom(id, Looks.texture("noir"))
        val c = Looks.composite(FilterState(id = id, stack = listOf(FilterLayer("none"))))!!
        assertTrue(same(c, Looks.texture("noir")))
    }

    @Test fun cachedPerChain() {
        val f = FilterState(id = "warm", stack = listOf(FilterLayer("film", 0.7f)))
        assertNotNull(Looks.composite(f))
        assertTrue(same(Looks.composite(f)!!, Looks.composite(f.copy())!!))
        assertTrue(Looks.hasStack(f))
        assertTrue(!Looks.hasStack(FilterState(id = "warm", stack = listOf(FilterLayer("none")))))
        assertEquals(Looks.lutKey(f), Looks.lutKey(f.copy()))
        assertTrue(Looks.lutKey(f) != Looks.lutKey(f.copy(stack = listOf(FilterLayer("film", 0.6f)))))
        assertEquals("warm", Looks.lutKey(FilterState(id = "warm", intensity = 0.4f)))
        assertNull(Looks.lutKey(FilterState()))
    }

    private val match = app.lumen.editor.model.ColorMatch(listOf(50f, -2f, -15f, 20f, 5f, 8f), listOf(60f, 8f, 25f, 18f, 7f, 10f), 1f)

    @Test fun colourMatchAloneIsBakedIntoTheLut() {
        val f = FilterState(match = match)
        assertTrue(Looks.needsComposite(f))
        assertNotNull(Looks.lutKey(f))
        assertTrue(same(Looks.composite(f)!!, ColorTransfer.bake(match)))
    }

    @Test fun colourMatchChangesTheKeyAndTheComposite() {
        val plain = FilterState(id = "warm", intensity = 0.7f)
        val matched = plain.copy(match = match)
        assertTrue(Looks.lutKey(plain) != Looks.lutKey(matched))
        assertTrue(Looks.lutKey(matched) != Looks.lutKey(matched.copy(match = match.copy(strength = 0.5f))))
        assertTrue(!same(Looks.composite(matched)!!, Looks.composite(plain.copy(stack = listOf(FilterLayer("none"))))!!))
        // An inactive match (strength 0) behaves exactly like no match.
        val off = plain.copy(match = match.copy(strength = 0f))
        assertEquals(Looks.lutKey(plain), Looks.lutKey(off))
        assertTrue(!Looks.needsComposite(off))
    }

    // Camera filters: 10 more looks, every one a real change from "none" and with its own name.
    @Test fun cameraLooksAreThereAndDifferent() {
        val ids = listOf("kodak", "fuji", "seoul", "cream", "ocean", "sakura", "forest", "sunset", "retro", "contrast_bw")
        assertTrue(Looks.all.map { it.id }.containsAll(ids))
        assertEquals(Looks.all.size, Looks.all.map { it.id }.toSet().size)
        val grey = floatArrayOf(0.5f, 0.45f, 0.4f)
        for (id in ids) {
            val c = grey.copyOf().also { Looks.byId(id).transform(it) }
            assertTrue(id, kotlin.math.abs(c[0] - grey[0]) + kotlin.math.abs(c[1] - grey[1]) + kotlin.math.abs(c[2] - grey[2]) > 0.02f)
            assertTrue(id, c.all { it in -0.05f..1.05f })
        }
    }
}
