package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.model.FlashState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashMathTest {
    private fun lum(c: FloatArray) = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2]

    @Test fun zeroFlashAndAmbientIsIdentity() {
        for (p in listOf(0f, 0.5f, 1f)) for (b in listOf(0f, 1f)) {
            val c = floatArrayOf(0.2f, 0.5f, 0.9f)
            val out = FlashMath.shade(c.copyOf(), p, b, 0f, 0f)
            for (i in 0..2) assertEquals(c[i], out[i], 1e-6f)
        }
    }

    @Test fun personBrightensWithFlashAndStaysInRange() {
        val c = floatArrayOf(0.15f, 0.12f, 0.1f)
        val weak = FlashMath.shade(c.copyOf(), 1f, 0f, 0.3f, 0f)
        val strong = FlashMath.shade(c.copyOf(), 1f, 0f, 1f, 0f)
        assertTrue(lum(weak) > lum(c))
        assertTrue(lum(strong) > lum(weak))
        // Slightly warm: red gains more than blue.
        assertTrue(strong[0] / c[0] > strong[2] / c[2])
        val bright = FlashMath.shade(floatArrayOf(0.95f, 0.98f, 1f), 1f, 0f, 1f, 0f)
        assertTrue(bright.all { it <= 1f })
        // Background pixels are not lit by the flash.
        val bg = FlashMath.shade(c.copyOf(), 0f, 0.5f, 1f, 0f)
        for (i in 0..2) assertEquals(c[i], bg[i], 1e-6f)
    }

    @Test fun negativeAmbientDarkensFarBackgroundMoreThanNear() {
        val c = floatArrayOf(0.5f, 0.5f, 0.5f)
        val near = FlashMath.shade(c.copyOf(), 0f, 0f, 0.6f, -0.5f)
        val far = FlashMath.shade(c.copyOf(), 0f, 1f, 0.6f, -0.5f)
        assertTrue(lum(near) < lum(c))
        assertTrue(lum(far) < lum(near))
        val lifted = FlashMath.shade(c.copyOf(), 0f, 1f, 0f, 0.5f)
        assertTrue(lum(lifted) > lum(c) && lifted.all { it <= 1f })
        // The person itself is untouched by the ambient slider.
        val person = FlashMath.shade(c.copyOf(), 1f, 1f, 0f, -1f)
        assertEquals(0.5f, person[0], 1e-6f)
    }

    @Test fun composePutsPersonOnTheDepthGridAndMeasuresBehind() {
        // Depth 4x2: left column near (200), right far (0); person in the left half of a 8x4 mask.
        val depth = Mask(4, 2, ByteArray(8) { i -> if (i % 4 < 2) 200.toByte() else (if (i % 4 == 2) 100 else 0).toByte() })
        val person = Mask(8, 4, ByteArray(32) { i -> if (i % 8 < 4) 255.toByte() else 0 })
        val f = FlashMath.compose(person, depth)
        assertEquals(4, f.width)
        assertEquals(2, f.height)
        fun r(x: Int, y: Int) = f.rgba[(y * 4 + x) * 4].toInt() and 255
        fun g(x: Int, y: Int) = f.rgba[(y * 4 + x) * 4 + 1].toInt() and 255
        assertTrue(r(0, 0) > r(3, 0))
        // At the person's depth: not behind. Farther: more behind; the farthest is fully behind.
        assertEquals(0, g(0, 0))
        assertTrue(g(2, 0) in 1..254)
        assertEquals(255, g(3, 0))
    }

    @Test fun featherStaysInsideThePersonSoNoHaloOnTheBackground() {
        // 200x200, person = left half. Background next to the edge must get no flash weight (else a bright rim).
        val w = 200
        val person = Mask(w, w, ByteArray(w * w) { i -> if (i % w < 100) 255.toByte() else 0 })
        val f = FlashMath.compose(person, null)
        fun r(x: Int) = f.rgba[(100 * w + x) * 4].toInt() and 255
        assertEquals(0, r(100)) // first background pixel
        assertEquals(0, r(101))
        assertEquals(255, r(20)) // deep inside
        assertTrue(r(99) in 1..254) // the soft edge lies inside the person
    }

    @Test fun composeWithoutDepthTreatsEverythingAsBehind() {
        val person = Mask(4, 4, ByteArray(16) { if (it < 8) 255.toByte() else 0 })
        val f = FlashMath.compose(person, null)
        assertEquals(4, f.width)
        for (i in 0 until 16) assertEquals(255, f.rgba[i * 4 + 1].toInt() and 255)
    }

    @Test fun activeOnlyWithAMaskAndAnEffect() {
        assertFalse(FlashMath.isActive(FlashState()))
        assertTrue(FlashMath.isActive(FlashState(personId = "p")))
        assertFalse(FlashMath.isActive(FlashState(personId = "p", flash = 0f, ambient = 0f)))
        val c = FlashMath.clamp(FlashState(flash = Float.NaN, ambient = 3f))
        assertEquals(0f, c.flash)
        assertEquals(1f, c.ambient)
    }
}
