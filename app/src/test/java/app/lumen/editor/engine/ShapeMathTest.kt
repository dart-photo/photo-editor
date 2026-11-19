package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShapeMathTest {
    @Test fun unknownBlendFallsBackToNormal() {          // Review Focus 2
        assertEquals("normal", ShapeMath.blendOrNormal("bogus"))
        for (b in ShapeMath.BLENDS) assertEquals(b, ShapeMath.blendOrNormal(b))
    }

    @Test fun outlinesAreEvenSizedAndInsideUnitBox() {
        for (s in ShapeMath.SHAPES) {
            val o = ShapeMath.outline(s)
            assertTrue(s, o.size % 2 == 0 && o.size >= 8)
            for (v in o) assertTrue("$s $v", v in -0.5f..0.5f)
        }
    }

    @Test fun unknownShapeUsesRect() {
        assertEquals(ShapeMath.outline("rect").toList(), ShapeMath.outline("nope").toList())
    }

    @Test fun stickerIdsResolveThroughOutline() {
        for (st in StickerPack.all) assertEquals(st.id, st.outline.toList(), ShapeMath.outline("sticker:${st.id}").toList())
    }

    @Test fun starHasTenVertices() = assertEquals(20, ShapeMath.outline("star").size)

    @Test fun tilesCoverAndStagger() {
        val t = ShapeMath.tileCentres(0.15f, 1f)
        assertTrue(t.isNotEmpty())
        for ((x, y) in t) assertTrue(x in -0.1f..1.1f && y in -0.1f..1.1f)
        val ys = t.map { it.second }.distinct().sorted()
        val firstX = { y: Float -> t.filter { it.second == y }.minOf { it.first } }
        val step = ys[1] - ys[0]
        assertEquals(0f, firstX(ys[0]), 1e-6f)
        assertEquals(step / 2f, firstX(ys[1]), 1e-5f)
    }

    @Test fun degenerateGapStillBounded() {              // Review Focus 1
        for (g in listOf(Float.NaN, 0f, -1f, 1e-6f, Float.POSITIVE_INFINITY)) {
            for (a in listOf(1f, 0f, Float.NaN, 0.3f, 4f)) {
                val n = ShapeMath.tileCentres(g, a).size
                assertTrue("gap=$g aspect=$a n=$n", n in 1..400)
            }
        }
    }
}
