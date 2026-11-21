package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepairMathTest {
    @Test fun keepSoftFeathersInwardOnly() {
        val w = 20
        val h = 20
        val hole = ByteArray(w * h)
        for (y in 5 until 15) for (x in 5 until 15) hole[y * w + x] = 255.toByte()
        val rect = intArrayOf(2, 2, 18, 18)
        val patch = IntArray(16 * 16) { 0xFF336699.toInt() }
        val out = RepairMath.keepSoft(patch, rect, hole, w, h, feather = 3)
        fun a(x: Int, y: Int) = (out[(y - 2) * 16 + (x - 2)] ushr 24)
        // Outside the hole: never drawn (no halo).
        assertEquals(0, a(4, 10))
        assertEquals(0, a(15, 10))
        assertEquals(0, a(2, 2))
        // Deep inside: fully drawn; the rim ramps up.
        assertEquals(255, a(10, 10))
        assertEquals(85, a(5, 10))
        assertEquals(170, a(6, 10))
        assertEquals(255, a(7, 10))
        // Colour kept.
        assertEquals(0x336699, out[(10 - 2) * 16 + 8] and 0xFFFFFF)
    }

    @Test fun keepSoftDoesNotFadeAtThePhotoEdge() {
        val w = 10
        val h = 10
        val hole = ByteArray(w * h)
        for (y in 0 until 4) for (x in 0 until 4) hole[y * w + x] = 255.toByte()
        val out = RepairMath.keepSoft(IntArray(36) { -1 }, intArrayOf(0, 0, 6, 6), hole, w, h, feather = 2)
        assertEquals(255, out[0] ushr 24)
        assertTrue((out[3] ushr 24) < 255)
    }

    @Test fun featherOneIsBinary() {
        val hole = byteArrayOf(0, -1, -1, 0)
        val out = RepairMath.keepSoft(IntArray(4) { -1 }, intArrayOf(0, 0, 4, 1), hole, 4, 1, feather = 1)
        assertEquals(listOf(0, 255, 255, 0), out.map { it ushr 24 })
    }
}
