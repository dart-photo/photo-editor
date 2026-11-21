package app.lumen.editor.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class GifEncoderTest {
    private fun roundTrip(indices: ByteArray, minCode: Int) {
        val decoded = GifTestDecoder.lzwDecode(GifLzw.encode(indices, minCode), minCode, indices.size)
        assertArrayEquals(IntArray(indices.size) { indices[it].toInt() and 255 }, decoded)
    }

    @Test fun lzwRoundTripRandom() {
        val r = Random(1)
        roundTrip(ByteArray(20_000) { r.nextInt(256).toByte() }, 8)
    }

    @Test fun lzwRoundTripLongRunsResetTable() {
        // 4-colour data with structure: the dictionary fills past 4096 codes and must restart with a clear code.
        val r = Random(2)
        val data = ByteArray(200_000) { i -> (if (i % 997 < 500) (i / 7) % 4 else r.nextInt(4)).toByte() }
        roundTrip(data, 2)
    }

    @Test fun lzwRoundTripTwoColoursAndEdgeCases() {
        roundTrip(ByteArray(5000) { (it % 2).toByte() }, 2)
        roundTrip(ByteArray(1) { 1 }, 2)
        roundTrip(ByteArray(3000) { 0 }, 2)
        roundTrip(ByteArray(0), 2)
    }

    @Test fun paletteAtMost256() {
        val r = Random(3)
        val pixels = IntArray(10_000) { 0xFF000000.toInt() or r.nextInt(0xFFFFFF) }
        val pal = GifPalette.medianCut(pixels, 256)
        assertTrue(pal.size in 2..256)
    }

    @Test fun paletteExactForFewColours() {
        val colours = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFF123456.toInt(), 0xFFFFFFFF.toInt())
        val pixels = IntArray(500) { colours[it % 5] }
        val pal = GifPalette.medianCut(pixels, 256)
        colours.forEach { c -> assertTrue(pal.contains(c)) }
        val idx = GifPalette.map(pixels, 50, 10, pal, dither = false)
        for (i in pixels.indices) assertEquals(pixels[i], pal[idx[i].toInt() and 255])
    }

    @Test fun medianCutReducesManyColours() {
        // A smooth gradient with far more than 16 colours keeps its end points roughly.
        val pixels = IntArray(256) { 0xFF000000.toInt() or (it shl 16) or (it shl 8) or it }
        val pal = GifPalette.medianCut(pixels, 16)
        assertEquals(16, pal.size)
        val greys = pal.map { it and 255 }.sorted()
        assertTrue(greys.first() < 16 && greys.last() > 239)
    }

    @Test fun ditherKeepsMeanColour() {
        val w = 64
        val h = 64
        val grey = IntArray(w * h) { 0xFF808080.toInt() }
        val pal = intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        val idx = GifPalette.map(grey, w, h, pal, dither = true)
        val whites = idx.count { it.toInt() == 1 }
        assertEquals(0.5, whites.toDouble() / idx.size, 0.03)
        // Without dithering the whole picture snaps to one colour.
        assertEquals(1, GifPalette.map(grey, w, h, pal, dither = false).toSet().size)
    }

    private fun frame(w: Int, h: Int, f: (Int, Int) -> Int) = IntArray(w * h) { f(it % w, it / w) }

    @Test fun encoderOutputDecodes() {
        val out = ByteArrayOutputStream()
        val enc = GifEncoder(out, 16, 8)
        val a = frame(16, 8) { x, _ -> if (x < 8) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }
        val b = frame(16, 8) { _, y -> if (y < 4) 0xFF00FF00.toInt() else 0xFFFFFFFF.toInt() }
        enc.addFrame(a, 10)
        enc.addFrame(b, 25)
        enc.finish()
        val gif = GifTestDecoder.decode(out.toByteArray())
        assertEquals("GIF89a", gif.signature)
        assertEquals(16, gif.width)
        assertEquals(8, gif.height)
        assertEquals(0, gif.loop)
        assertEquals(2, gif.frames.size)
        assertEquals(listOf(10, 25), gif.frames.map { it.delayCs })
        assertArrayEquals(a, gif.frames[0].argb)
        assertArrayEquals(b, gif.frames[1].argb)
        assertEquals(0x3B, out.toByteArray().last().toInt())
    }

    @Test fun photoLikeFrameDecodesClose() {
        val r = Random(5)
        val w = 40
        val h = 30
        val img = frame(w, h) { x, y -> 0xFF000000.toInt() or ((x * 6) shl 16) or ((y * 8) shl 8) or r.nextInt(256) }
        val out = ByteArrayOutputStream()
        GifEncoder(out, w, h).apply { addFrame(img, 5, dither = true); finish() }
        val got = GifTestDecoder.decode(out.toByteArray()).frames.single().argb
        var err = 0L
        for (i in img.indices) for (s in intArrayOf(16, 8, 0)) err += kotlin.math.abs(((img[i] shr s) and 255) - ((got[i] shr s) and 255))
        assertTrue("mean error ${err / (img.size * 3.0)}", err / (img.size * 3.0) < 24)
    }

    @Test fun identicalFramesMerge() {
        val out = ByteArrayOutputStream()
        val enc = GifEncoder(out, 4, 4)
        val a = IntArray(16) { 0xFF336699.toInt() }
        val b = IntArray(16) { 0xFF996633.toInt() }
        repeat(3) { enc.addFrame(a.copyOf(), 10) }
        enc.addFrame(b, 7)
        enc.finish()
        val gif = GifTestDecoder.decode(out.toByteArray())
        assertEquals(listOf(30, 7), gif.frames.map { it.delayCs })
    }

    @Test fun loopCountWritten() {
        val out = ByteArrayOutputStream()
        GifEncoder(out, 2, 2, loop = 3).apply { addFrame(IntArray(4) { -1 }, 10); finish() }
        assertEquals(3, GifTestDecoder.decode(out.toByteArray()).loop)
    }
}
