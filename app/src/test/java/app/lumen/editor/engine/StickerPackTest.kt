package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerPackTest {
    @Test fun twelveUniqueStickers() {
        assertEquals(12, StickerPack.all.size)
        assertEquals(12, StickerPack.all.map { it.id }.toSet().size)
    }

    @Test fun outlinesAreValid() {
        for (s in StickerPack.all) {
            assertTrue(s.id, s.outline.size % 2 == 0 && s.outline.size >= 8)
            for (v in s.outline) assertTrue("${s.id} $v", !v.isNaN() && v in -0.5f..0.5f)
        }
    }

    @Test fun outlineResolvesStickerIds() {
        assertEquals(StickerPack.byId("crown")!!.outline.toList(), ShapeMath.outline("sticker:crown").toList())
    }

    @Test fun unknownStickerFallsBackToRect() {          // Review Focus 4
        assertEquals(ShapeMath.outline("rect").toList(), ShapeMath.outline("sticker:bogus").toList())
        assertNull(StickerPack.byId("bogus"))
    }
}
