package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.lumen.editor.engine.ai.Mask

class RemovalMathTest {
    private fun hole(w: Int, h: Int, vararg xy: Pair<Int, Int>): ByteArray =
        ByteArray(w * h).also { for ((x, y) in xy) it[y * w + x] = 255.toByte() }

    @Test fun dilateGrowsByRadiusInEveryDirection() {
        val out = RemovalMath.dilate(hole(9, 9, 4 to 4), 9, 9, 2)
        for (y in 0 until 9) for (x in 0 until 9) {
            val inside = x in 2..6 && y in 2..6
            assertEquals("($x,$y)", if (inside) 255 else 0, out[y * 9 + x].toInt() and 255)
        }
    }

    @Test fun dilateClampsAtBordersAndZeroRadiusIsCopy() {
        val h = hole(5, 5, 0 to 0)
        val out = RemovalMath.dilate(h, 5, 5, 1)
        assertEquals(255, out[1 * 5 + 1].toInt() and 255)
        assertEquals(0, out[2 * 5 + 2].toInt() and 255)
        assertArrayEquals(h, RemovalMath.dilate(h, 5, 5, 0))
    }

    @Test fun radiiAreAboutOneAndTwoPercentOfShortSide() {
        assertEquals(10, RemovalMath.dilationRadius(1000, 4000))
        assertEquals(1, RemovalMath.dilationRadius(20, 20))
        assertEquals(20, RemovalMath.marginRadius(1000, 4000))
        assertEquals(1, RemovalMath.marginRadius(10, 10))
    }

    @Test fun boundsAddMarginAndClamp() {
        val h = hole(20, 10, 5 to 4, 8 to 6)
        assertArrayEquals(intArrayOf(3, 2, 11, 9), RemovalMath.bounds(h, 20, 10, 2))
        assertArrayEquals(intArrayOf(0, 0, 20, 10), RemovalMath.bounds(h, 20, 10, 50))
    }

    @Test fun emptyHoleHasNoBounds() {
        assertNull(RemovalMath.bounds(ByteArray(12), 4, 3, 2))
    }

    @Test fun maskBytesInvertsHole() {
        val m = RemovalMath.maskBytes(hole(2, 2, 1 to 0))
        assertArrayEquals(byteArrayOf(255.toByte(), 0, 255.toByte(), 255.toByte()), m)
    }

    @Test fun nchwLayoutIsRgbPlanes() {
        val argb = intArrayOf(0xFF010203.toInt(), 0xFF040506.toInt())
        assertArrayEquals(byteArrayOf(1, 4, 2, 5, 3, 6), RemovalMath.toNchw(argb, 2, 1))
    }

    @Test fun nchwRoundTrip() {
        val argb = intArrayOf(0xFF102030.toInt(), 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF80FF01.toInt(), 0xFF7F7F7F.toInt(), 0xFFABCDEF.toInt())
        assertArrayEquals(argb, RemovalMath.fromNchw(RemovalMath.toNchw(argb, 3, 2), 3, 2))
    }

    @Test fun cropTakesTheRectFromThePlanes() {
        val w = 4
        val h = 3
        val argb = IntArray(w * h) { 0xFF000000.toInt() or (it shl 16) or (it shl 8) or it }
        val crop = RemovalMath.fromNchwCrop(RemovalMath.toNchw(argb, w, h), w, h, intArrayOf(1, 1, 3, 3))
        assertArrayEquals(intArrayOf(argb[5], argb[6], argb[9], argb[10]), crop)
    }

    @Test fun holeFromMaskScalesToPhoto() {
        // 4×2 mask, right half selected; photo 8×4 → right half of every row is 255
        val m = Mask(4, 2, byteArrayOf(0, 0, -1, -1, 0, 0, -1, -1))
        val hole = RemovalMath.holeFromMask(m, 8, 4)
        assertEquals(32, hole.size)
        for (y in 0 until 4) for (x in 0 until 8) assertEquals("($x,$y)", if (x >= 4) -1 else 0, hole[y * 8 + x].toInt())
    }

    @Test fun holeFromMaskThreshold() {
        val m = Mask(1, 1, byteArrayOf(100))
        assertEquals(0, RemovalMath.holeFromMask(m, 2, 2)[0].toInt())
        assertEquals(-1, RemovalMath.holeFromMask(m, 2, 2, threshold = 100)[0].toInt())
    }

    @Test fun unionMasksTakesMax() {
        val u = RemovalMath.unionMasks(Mask(2, 1, byteArrayOf(-1, 0)), Mask(2, 1, byteArrayOf(0, 50)))
        assertArrayEquals(byteArrayOf(-1, 50), u.alpha)
    }

    @Test(expected = IllegalArgumentException::class) fun unionMasksRejectsSizeMismatch() {
        RemovalMath.unionMasks(Mask(2, 1, ByteArray(2)), Mask(1, 2, ByteArray(2)))
    }

    @Test fun bystandersNeedASmallerFace() {
        assertTrue(RemovalMath.bystanderPrompts(emptyList()).isEmpty())
        assertTrue(RemovalMath.bystanderPrompts(listOf(SynthFaces.face())).isEmpty())
        // two equal faces: nobody is a bystander
        assertTrue(RemovalMath.bystanderPrompts(listOf(SynthFaces.face(0.3f), SynthFaces.face(0.7f))).isEmpty())
    }

    @Test fun bystanderPromptsPointAtFaceAndBody() {
        val main = SynthFaces.face(0.3f, 0.4f, scale = 1f)
        val small = SynthFaces.face(0.8f, 0.3f, scale = 0.4f)
        val p = RemovalMath.bystanderPrompts(listOf(main, small))
        assertEquals(1, p.size)
        val q = p[0]
        assertEquals(6, q.size)
        assertEquals((small.left + small.right) / 2, q[0], 1e-4f)
        assertEquals((small.top + small.bottom) / 2, q[1], 1e-4f)
        assertEquals(1f, q[2], 0f)
        // body point: same x, 1.5 face heights below the chin, kept inside the photo
        assertEquals(q[0], q[3], 1e-4f)
        assertEquals(minOf(small.bottom + 1.5f * (small.bottom - small.top), 0.99f), q[4], 1e-4f)
        assertEquals(1f, q[5], 0f)
    }

    @Test fun subtractMaskRemovesOverlap() {
        val a = Mask(3, 1, byteArrayOf(-1, -1, -1))
        val b = Mask(3, 1, byteArrayOf(0, -1, 0))
        assertArrayEquals(byteArrayOf(-1, 0, -1), RemovalMath.subtractMask(a, b)!!.alpha)
        assertNull(RemovalMath.subtractMask(a, a)) // nothing left
    }

    @Test fun maskHitReadsUv() {
        val m = Mask(2, 2, byteArrayOf(0, -1, 0, 0))
        assertTrue(RemovalMath.maskHit(m, 0.75f, 0.25f))
        assertTrue(!RemovalMath.maskHit(m, 0.25f, 0.75f))
        assertTrue(!RemovalMath.maskHit(m, 1.5f, 0.25f)) // outside the photo
    }

    @Test fun keepPointNeededForSam() {
        assertTrue(!RemovalMath.hasKeepPoint(listOf(0.5f, 0.5f, 0f)))
        assertTrue(RemovalMath.hasKeepPoint(listOf(0.5f, 0.5f, 0f, 0.2f, 0.2f, 1f)))
    }

    @Test fun bystanderBodyPointStaysInsidePhoto() {
        val main = SynthFaces.face(0.3f, 0.5f)
        val low = SynthFaces.face(0.8f, 0.8f, scale = 0.3f)
        assertEquals(0.99f, RemovalMath.bystanderPrompts(listOf(main, low))[0][4], 0f)
    }
}
