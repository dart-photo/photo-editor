package app.lumen.editor.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CubeLutTest {
    private fun identity(n: Int) = buildString {
        append("TITLE \"id\"\n# comment\nLUT_3D_SIZE $n\n")
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n)
            append("${r / (n - 1f)} ${g / (n - 1f)} ${b / (n - 1f)}\n")
    }

    @Test fun parsesIdentityAndSamplesExactly() {
        val lut = CubeLut.parse(identity(17)).getOrThrow()
        assertEquals(17, lut.size)
        assertArrayEquals(floatArrayOf(0.25f, 0.5f, 0.75f), lut.sample(0.25f, 0.5f, 0.75f), 1e-4f)
    }

    @Test fun sampleClampsInputs() {
        val lut = CubeLut.parse(identity(2)).getOrThrow()
        assertArrayEquals(floatArrayOf(1f, 0f, 1f), lut.sample(5f, -1f, 2f), 1e-6f)
    }

    @Test fun rejectsMalformedFiles() {                        // Review Focus 2
        assertTrue(CubeLut.parse("").isFailure)
        assertTrue(CubeLut.parse("LUT_3D_SIZE 2\n0 0 0\n").isFailure)             // too few rows
        assertTrue(CubeLut.parse("LUT_3D_SIZE 2\n" + "0 0 x\n".repeat(8)).isFailure)
        assertTrue(CubeLut.parse("LUT_3D_SIZE 66\n").isFailure)                   // above MAX_SIZE
        assertTrue(CubeLut.parse("LUT_1D_SIZE 4\n0 0 0\n").isFailure)
    }

    @Test fun looksTextureHasExpectedSizeAndCorners() {
        val buf = CubeLut.parse(identity(9)).getOrThrow().toLooksTexture()
        assertEquals(33 * 33 * 33 * 4, buf.remaining())
        assertEquals(0, buf.get(0).toInt() and 0xFF)                              // r at (r=0,g=0,b=0)
        val last = ((32 * 33 + 32) + 32 * 33 * 33) * 4                             // (r=32,b=32) on row g=32
        assertEquals(255, buf.get(last).toInt() and 0xFF)
    }
}
