package app.lumen.editor.engine.ai

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrMathTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun detSizeIsMultipleOf32AndCapped() {
        assertEquals(960 to 544, OcrMath.detSize(4000, 2250))
        assertEquals(544 to 960, OcrMath.detSize(2250, 4000))
        val (w, h) = OcrMath.detSize(100, 37)
        assertEquals(0, w % 32)
        assertEquals(0, h % 32)
        assertTrue(w <= 960 && h <= 960 && h >= 32)
        assertEquals(960 to 32, OcrMath.detSize(5000, 10))
    }

    @Test fun detTensorIsBgrImageNetNchw() {
        val t = OcrMath.detTensor(intArrayOf(argb(255, 0, 0), argb(0, 0, 255)), 2, 1)
        assertEquals(6, t.size)
        // Channel 0 = blue: pixel 0 has no blue, pixel 1 full blue.
        assertEquals((0f - 0.485f) / 0.229f, t[0], 1e-4f)
        assertEquals((1f - 0.485f) / 0.229f, t[1], 1e-4f)
        // Channel 2 = red.
        assertEquals((1f - 0.406f) / 0.225f, t[4], 1e-4f)
        assertEquals((0f - 0.406f) / 0.225f, t[5], 1e-4f)
    }

    private fun probWith(w: Int, h: Int, vararg rects: IntArray, value: Float = 0.9f): FloatArray {
        val p = FloatArray(w * h)
        for (r in rects) for (y in r[1] until r[3]) for (x in r[0] until r[2]) p[y * w + x] = value
        return p
    }

    @Test fun boxesFindSeparateComponentsAndDropTinyOrWeakOnes() {
        val p = probWith(100, 60, intArrayOf(10, 10, 50, 18), intArrayOf(60, 40, 90, 46), intArrayOf(5, 50, 8, 53))
        val b = OcrMath.boxes(p, 100, 60)
        assertEquals(2, b.size)
        val first = b.first { it.left == 10 }
        assertEquals(listOf(10, 10, 50, 18), listOf(first.left, first.top, first.right, first.bottom))
        assertEquals(320, first.area)
        assertEquals(0.9f, first.score, 1e-5f)
        // Above the pixel threshold but a low mean score: not text.
        assertTrue(OcrMath.boxes(probWith(100, 60, intArrayOf(10, 10, 50, 18), value = 0.35f), 100, 60).isEmpty())
    }

    @Test fun linesAreUnclippedByComponentHeight() {
        val box = OcrMath.Box(10, 20, 50, 30, 0.9f, 400)
        val l = OcrMath.lines(listOf(box), 100, 100, pad = 0.6f).single()
        assertEquals((10 - 6) / 100f, l.left, 1e-5f)
        assertEquals((20 - 6) / 100f, l.top, 1e-5f)
        assertEquals((50 + 6) / 100f, l.right, 1e-5f)
        assertEquals((30 + 6) / 100f, l.bottom, 1e-5f)
        assertEquals(0.1f, l.core, 1e-5f)
        // Clamped to the picture.
        val edge = OcrMath.lines(listOf(OcrMath.Box(0, 0, 10, 10, 0.9f, 100)), 100, 100, pad = 0.6f).single()
        assertEquals(0f, edge.left)
        assertEquals(0f, edge.top)
    }

    @Test fun readingOrderIsRowsThenLeftToRight() {
        val a = OcrMath.TextLine(0.6f, 0.10f, 0.9f, 0.15f, 0.03f)
        val b = OcrMath.TextLine(0.1f, 0.11f, 0.4f, 0.16f, 0.03f)
        val c = OcrMath.TextLine(0.1f, 0.40f, 0.5f, 0.45f, 0.03f)
        assertEquals(listOf(b, a, c), OcrMath.readingOrder(listOf(c, a, b)))
    }

    @Test fun holeFillsLineRects() {
        val hole = OcrMath.hole(listOf(OcrMath.TextLine(0.1f, 0.1f, 0.3f, 0.2f, 0.05f)), 10, 10)
        assertEquals(255.toByte(), hole[1 * 10 + 1])
        assertEquals(255.toByte(), hole[1 * 10 + 2])
        assertEquals(0.toByte(), hole[5 * 10 + 5])
        assertEquals(0.toByte(), hole[1 * 10 + 3])
    }

    @Test fun recWidthKeepsAspectAtHeight48() {
        assertEquals(96, OcrMath.recWidth(200, 100))
        assertEquals(8, OcrMath.recWidth(1, 100))
    }

    @Test fun chunksCutAtGapsAndNeverExceedTheWidth() {
        val profile = FloatArray(700) { 1f }
        profile[250] = 0f
        profile[500] = 0f
        assertEquals(listOf(0 until 250, 250 until 500, 500 until 700), OcrMath.chunks(profile))
        val flat = FloatArray(1000) { 1f }
        val c = OcrMath.chunks(flat)
        assertTrue(c.all { it.last - it.first + 1 <= 320 })
        assertEquals(0, c.first().first)
        assertEquals(999, c.last().last)
        for (i in 1 until c.size) assertEquals(c[i - 1].last + 1, c[i].first)
        assertEquals(listOf(0 until 200), OcrMath.chunks(FloatArray(200)))
    }

    @Test fun inkProfileIsLowInGaps() {
        val w = 20
        val grey = FloatArray(48 * w) { 1f }
        for (y in 10 until 38) for (x in 2 until 8) if (y % 3 == 0) grey[y * w + x] = 0f
        val p = OcrMath.inkProfile(grey, w)
        assertTrue(p[4] > 0.5f)
        assertEquals(0f, p[15], 1e-6f)
    }

    @Test fun recTensorIsBgrHalfNormalisedAndRightPadded() {
        val t = OcrMath.recTensor(intArrayOf(argb(255, 128, 0)), 1, 1, padW = 3)
        assertEquals(9, t.size)
        assertEquals(-1f, t[0], 1e-5f) // blue
        assertEquals(0f, t[1], 1e-5f) // padding
        assertEquals((128f / 255f - 0.5f) / 0.5f, t[3], 1e-5f) // green
        assertEquals(1f, t[6], 1e-5f) // red
    }

    @Test fun ctcDecodeMergesRepeatsAndDropsBlanks() {
        val dict = listOf("", "a", "b", " ")
        // Steps: a a blank a b b blank space
        val idx = intArrayOf(1, 1, 0, 1, 2, 2, 0, 3)
        val c = dict.size
        val out = FloatArray(idx.size * c)
        for ((t, k) in idx.withIndex()) out[t * c + k] = 1f
        assertEquals("aab ", OcrMath.ctcDecode(out, idx.size, c, dict))
        assertEquals("", OcrMath.ctcDecode(FloatArray(0), 0, c, dict))
    }

    @Test fun joinChunksCollapsesSpaces() {
        assertEquals("Hello world again", OcrMath.joinChunks(listOf("Hello ", " world", "again ")))
    }

    @Test fun bundledDictionaryIsLatinOnly() {
        val raw = File("src/main/assets/models/latin_dict.txt").readLines()
        val dict = OcrMath.parseDict(raw)
        assertEquals("", dict.first())
        assertEquals(" ", dict.last())
        assertEquals(836 + 2, dict.size)
        assertTrue("é" in dict && "A" in dict && "'" in dict)
        // Tone-marked Vietnamese letters are missing (stated in the UI and README).
        for (c in listOf("ạ", "ả", "ế", "ộ", "ữ")) assertFalse(c, c in dict)
    }

    @Test fun inkColourIsTheTextNotTheGround() {
        val w = 30
        val h = 12
        val px = IntArray(w * h) { argb(240, 240, 230) }
        for (y in 3 until 9) for (x in 4 until 26) if (x % 3 != 0) px[y * w + x] = argb(200, 20, 30)
        val c = OcrMath.inkColor(px, w, h, intArrayOf(0, 0, w, h))
        assertEquals(200, (c shr 16) and 255)
        assertEquals(20, (c shr 8) and 255)
        assertEquals(30, c and 255)
        // A flat box has no ink: pick black or white for contrast with the ground.
        assertEquals(argb(0, 0, 0), OcrMath.inkColor(IntArray(w * h) { argb(250, 250, 250) }, w, h, intArrayOf(0, 0, w, h)))
    }

    @Test fun fontFitsHeightThenWidth() {
        // Width fits within the clamp: scale to the box width.
        assertEquals(24f, OcrMath.fitFont(core = 16f, boxW = 120f, measuredW = 100f), 1e-4f)
        // A wildly different width is clamped to ±40 %.
        assertEquals(20f * 1.4f, OcrMath.fitFont(core = 16f, boxW = 1000f, measuredW = 100f), 1e-4f)
    }

    @Test fun clustersGroupNearbyLinesSoEachInpaintStaysSharp() {
        val a = OcrMath.TextLine(0.1f, 0.10f, 0.4f, 0.14f, 0.02f)
        val b = OcrMath.TextLine(0.1f, 0.15f, 0.4f, 0.19f, 0.02f) // the next line of the same paragraph
        val c = OcrMath.TextLine(0.7f, 0.80f, 0.9f, 0.84f, 0.02f) // a watermark in the far corner
        val groups = OcrMath.clusters(listOf(a, c, b))
        assertEquals(2, groups.size)
        assertTrue(groups.any { it.toSet() == setOf(a, b) })
        assertTrue(groups.any { it == listOf(c) })
        assertTrue(OcrMath.clusters(emptyList()).isEmpty())
    }
}
