package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class MakeupCopyTest {
    private val w = 300
    private val face = SynthFaces.face()
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private val skin = argb(225, 190, 170)

    /** Reference photo of [face] (face-centre offsets as in SynthFaces) with optional paint per region. */
    private fun photo(lips: Int?, cheeks: Int?, lids: Int?, brows: Int?): IntArray {
        val px = IntArray(w * w) { skin }
        for (y in 0 until w) for (x in 0 until w) {
            val dx = (x + 0.5f) / w - 0.5f
            val dy = (y + 0.5f) / w - 0.5f
            val i = y * w + x
            if (lips != null && hypot(dx / 0.085f, (dy - 0.2f) / 0.035f) < 1f) px[i] = lips
            if (cheeks != null && (hypot(dx + 0.13f, dy - 0.06f) < 0.06f || hypot(dx - 0.13f, dy - 0.06f) < 0.06f)) px[i] = cheeks
            if (lids != null && (hypot((abs(dx) - 0.12f) / 0.05f, (dy + 0.125f) / 0.03f) < 1f)) px[i] = lids
            if (brows != null && abs(dx) in 0.07f..0.17f && dy in -0.19f..-0.16f) px[i] = brows
        }
        return px
    }

    private fun ch(c: Long, s: Int) = ((c shr s) and 255).toInt()

    @Test fun paintedReferenceIsCopied() {
        val px = photo(argb(190, 30, 50), argb(240, 140, 160), argb(140, 100, 170), argb(60, 40, 30))
        val s = MakeupCopy.measure(px, w, w, face)
        assertNotNull(s)
        val m = MakeupCopy.apply(Makeup(), s!!)
        assertEquals(190f, ch(m.lips.color, 16).toFloat(), 15f)
        assertEquals(30f, ch(m.lips.color, 8).toFloat(), 15f)
        assertTrue("lips ${m.lips.amount}", m.lips.amount > 0.5f)
        assertTrue("blush ${m.blush.amount}", m.blush.amount > 0.3f)
        // Blush colour is pinker than the skin.
        assertTrue(ch(m.blush.color, 8) < 170)
        assertTrue("shadow ${m.shadow.amount}", m.shadow.amount > 0.3f)
        assertTrue(ch(m.shadow.color, 0) > ch(m.shadow.color, 8)) // purple-ish
        assertTrue("brows ${m.brows.amount}", m.brows.amount > 0.3f)
        assertTrue(ch(m.brows.color, 16) < 100)
    }

    @Test fun bareFaceGivesLowAmounts() {
        val px = photo(argb(205, 150, 140), null, null, null)
        val m = MakeupCopy.apply(Makeup(), MakeupCopy.measure(px, w, w, face)!!)
        assertTrue("lips ${m.lips.amount}", m.lips.amount < 0.35f)
        assertEquals(0f, m.blush.amount, 0f)
        assertEquals(0f, m.shadow.amount, 0f)
    }

    @Test fun stylesAndOtherItemsAreKept() {
        val px = photo(argb(190, 30, 50), null, null, null)
        val before = Makeup(look = "daily", lookLevel = 0.8f, lips = MakeupItem(finish = "gloss"), liner = MakeupItem(style = "wing", amount = 0.7f))
        val m = MakeupCopy.apply(before, MakeupCopy.measure(px, w, w, face)!!)
        assertEquals("gloss", m.lips.finish)
        assertEquals(before.liner, m.liner)
        assertEquals("", m.look)
    }

    @Test fun tinyFaceIsRefused() {
        val small = Face(face.points, face.left, face.top, face.right, face.bottom, tooSmall = true)
        assertNull(MakeupCopy.measure(photo(null, null, null, null), w, w, small))
    }
}
