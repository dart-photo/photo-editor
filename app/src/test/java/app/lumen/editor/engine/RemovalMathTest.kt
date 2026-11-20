package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
}
