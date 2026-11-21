package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductShotTest {
    private val white = ProductShot.Background(0xFFFFFFFF, 0xFFFFFFFF)
    private val clear = ProductShot.Background(0, 0)

    /** 100×100 red photo; subject box x 40..60, y 20..80 (20 × 60). */
    private val photo = IntArray(100 * 100) { 0xFFFF0000.toInt() }
    private val mask = Mask(100, 100, ByteArray(100 * 100) { i -> if (i % 100 in 40 until 60 && i / 100 in 20 until 80) 255.toByte() else 0 })

    private fun alpha(c: Int) = c ushr 24
    private fun red(c: Int) = (c shr 16) and 255
    private fun green(c: Int) = (c shr 8) and 255

    @Test fun placementKeepsEightPercentAndCentres() {
        assertArrayEquals(floatArrayOf(80f, 290f, 920f, 710f), ProductShot.place(100, 50, 1000), 1e-3f)
        assertArrayEquals(floatArrayOf(290f, 80f, 710f, 920f), ProductShot.place(50, 100, 1000), 1e-3f)
    }

    @Test fun sideFollowsTheSubjectWithinLimits() {
        assertEquals(512, ProductShot.side(100, 50))
        assertEquals(1190, ProductShot.side(1000, 300))
        assertEquals(2048, ProductShot.side(3000, 3000))
    }

    @Test fun subjectInTheMiddleOnTheBackground() {
        val out = ProductShot.compose(photo, 100, 100, mask, 200, white, shadow = false)!!
        val c = out[100 * 200 + 100]
        assertEquals(255, red(c)); assertEquals(0, green(c)); assertEquals(255, alpha(c))
        assertEquals(0xFFFFFFFF.toInt(), out[2 * 200 + 2])
        // The placed box is 56 × 168 from (72, 16): nothing red left or right of it.
        assertEquals(0xFFFFFFFF.toInt(), out[100 * 200 + 68])
        assertEquals(0xFFFFFFFF.toInt(), out[100 * 200 + 131])
    }

    @Test fun transparentBackgroundStaysClear() {
        val out = ProductShot.compose(photo, 100, 100, mask, 200, clear, shadow = false)!!
        assertEquals(0, alpha(out[2 * 200 + 2]))
        assertEquals(255, alpha(out[100 * 200 + 100]))
    }

    @Test fun contactShadowSitsUnderTheSubjectOnly() {
        val lit = ProductShot.compose(photo, 100, 100, mask, 200, white, shadow = true)!!
        val under = lit[187 * 200 + 100]
        assertTrue(green(under) < 250)
        assertTrue(green(under) >= (255 * (1 - ProductShot.SHADOW_PEAK)).toInt() - 1)
        // Beyond the ellipse (half-width 0.42 × 56 ≈ 23.5 px) the background is untouched.
        assertEquals(0xFFFFFFFF.toInt(), lit[184 * 200 + 130])
        assertEquals(0xFFFFFFFF.toInt(), lit[150 * 200 + 20])
        // On a transparent background the shadow is a translucent dark patch.
        val onClear = ProductShot.compose(photo, 100, 100, mask, 200, clear, shadow = true)!!
        assertTrue(alpha(onClear[187 * 200 + 100]) in 1..(255 * ProductShot.SHADOW_PEAK).toInt() + 1)
    }

    @Test fun shadowFalloffEndsAtTheEllipse() {
        assertEquals(ProductShot.SHADOW_PEAK, ProductShot.shadowAlpha(0f), 1e-6f)
        assertEquals(0f, ProductShot.shadowAlpha(1f), 1e-6f)
        assertEquals(0f, ProductShot.shadowAlpha(2f), 1e-6f)
        assertTrue(ProductShot.shadowAlpha(0.5f) in 0f..ProductShot.SHADOW_PEAK)
    }

    @Test fun gradientRunsTopToBottom() {
        val g = ProductShot.Background(0xFFFFFFFF, 0xFF000000)
        val out = ProductShot.compose(photo, 100, 100, mask, 200, g, shadow = false)!!
        assertEquals(255, red(out[0]))
        assertTrue(red(out[199 * 200]) <= 2)
    }

    @Test fun emptyMaskGivesNothing() {
        assertNull(ProductShot.compose(photo, 100, 100, Mask(100, 100, ByteArray(100 * 100)), 200, white, shadow = true))
    }
}
