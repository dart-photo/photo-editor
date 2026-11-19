package app.lumen.editor.engine.ai

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmenterMathTest {
    @Test fun subjectInputIsAlways320() {
        for ((w, h) in listOf(1 to 1, 1000 to 4000, 4000 to 1000, 320 to 320)) {
            assertEquals(320 to 320, SegmenterMath.inputSize(SegmenterMath.SUBJECT, w, h))
        }
    }

    @Test fun portraitInputKeepsAspectInMultiplesOf32() {
        assertEquals(512 to 2048, SegmenterMath.inputSize(SegmenterMath.PORTRAIT, 1000, 4000))
        assertEquals(32 to 32, SegmenterMath.inputSize(SegmenterMath.PORTRAIT, 10, 10))
        assertEquals(32 to 32, SegmenterMath.inputSize(SegmenterMath.PORTRAIT, 1, 1))
        for ((w, h) in listOf(1 to 1, 10 to 10, 1000 to 4000, 4000 to 1000, 1 to 9000, 777 to 1333, 2048 to 1536)) {
            val (iw, ih) = SegmenterMath.inputSize(SegmenterMath.PORTRAIT, w, h)
            assertTrue("$w x $h -> $iw x $ih", iw >= 32 && ih >= 32 && iw % 32 == 0 && ih % 32 == 0)
        }
    }

    @Test fun unknownModeFallsBackToSubject() {
        assertEquals(SegmenterMath.SUBJECT, SegmenterMath.specFor("nope"))
        assertEquals(SegmenterMath.PORTRAIT, SegmenterMath.specFor("portrait"))
    }

    @Test fun portraitTensorMapsToMinusOneOne() {
        // 2 px wide, 1 px high: white then black.
        val t = SegmenterMath.toTensor(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt()), 2, 1, SegmenterMath.PORTRAIT)
        assertEquals(6, t.size)
        // NCHW: each channel plane holds 2 values.
        for (c in 0 until 3) {
            assertEquals(1f, t[c * 2], 1e-5f)
            assertEquals(-1f, t[c * 2 + 1], 1e-5f)
        }
    }

    @Test fun subjectTensorPutsChannelsInOwnPlanes() {
        // One pixel (R=255, G=0, B=0): divided by max 255 -> (1, 0, 0), then ImageNet mean/std per channel.
        val t = SegmenterMath.toTensor(intArrayOf(0xFFFF0000.toInt()), 1, 1, SegmenterMath.SUBJECT)
        assertEquals((1f - 0.485f) / 0.229f, t[0], 1e-4f)
        assertEquals((0f - 0.456f) / 0.224f, t[1], 1e-4f)
        assertEquals((0f - 0.406f) / 0.225f, t[2], 1e-4f)
    }

    @Test fun allBlackSubjectImageDoesNotDivideByZero() {
        val t = SegmenterMath.toTensor(intArrayOf(0xFF000000.toInt()), 1, 1, SegmenterMath.SUBJECT)
        assertTrue(t.all { it.isFinite() })
    }

    @Test fun minMaxMaskStretchesToFullRange() {
        val m = SegmenterMath.toMask(floatArrayOf(0.2f, 0.4f, 0.6f, 0.2f), 2, 2, SegmenterMath.SUBJECT)
        assertEquals(0, m[0].toInt() and 255)
        assertEquals(127.0, (m[1].toInt() and 255).toDouble(), 1.0)
        assertEquals(255, m[2].toInt() and 255)
    }

    @Test fun constantOutputGivesEmptyMask() {
        val m = SegmenterMath.toMask(floatArrayOf(0.5f, 0.5f), 2, 1, SegmenterMath.SUBJECT)
        assertArrayEquals(byteArrayOf(0, 0), m)
    }

    @Test fun portraitMaskClampsAlpha() {
        val m = SegmenterMath.toMask(floatArrayOf(-0.5f, 0.5f, 1.5f, Float.NaN), 4, 1, SegmenterMath.PORTRAIT)
        assertEquals(0, m[0].toInt() and 255)
        assertEquals(128.0, (m[1].toInt() and 255).toDouble(), 1.0)
        assertEquals(255, m[2].toInt() and 255)
        assertEquals(0, m[3].toInt() and 255)
    }

    @Test fun coverageCountsPixelsAbove127() {
        assertEquals(0.5f, SegmenterMath.coverage(byteArrayOf(0, 127, 128.toByte(), 255.toByte())), 1e-6f)
        assertEquals(0f, SegmenterMath.coverage(ByteArray(0)), 0f)
    }

    @Test fun guidedUpsampleKeepsHardEdgeAndSize() {
        val mw = 8; val mh = 8; val gw = 64; val gh = 64
        val mask = ByteArray(mw * mh) { if (it % mw >= 4) 255.toByte() else 0 }
        val guide = FloatArray(gw * gh) { if (it % gw >= 32) 0.9f else 0.1f }
        val out = SegmenterMath.guidedUpsample(mask, mw, mh, guide, gw, gh)
        assertEquals(gw * gh, out.size)
        for (y in 0 until gh) {
            assertTrue("left", (out[y * gw + 8].toInt() and 255) < 30)
            assertTrue("right", (out[y * gw + 56].toInt() and 255) > 225)
            // The edge follows the guide: sharp at x=32, not a blurry ramp of the 8 px mask.
            assertTrue("edge L", (out[y * gw + 29].toInt() and 255) < 80)
            assertTrue("edge R", (out[y * gw + 34].toInt() and 255) > 175)
        }
    }

    @Test fun guidedUpsampleHandlesTinySizes() {
        val out = SegmenterMath.guidedUpsample(byteArrayOf(255.toByte()), 1, 1, floatArrayOf(0.5f), 1, 1)
        assertEquals(1, out.size)
        assertEquals(255.0, (out[0].toInt() and 255).toDouble(), 2.0)
    }
}
