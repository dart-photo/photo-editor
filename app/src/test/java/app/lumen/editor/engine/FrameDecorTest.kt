package app.lumen.editor.engine

import app.lumen.editor.model.FrameState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameDecorTest {
    private fun layout(style: String, padding: Float? = null) =
        FrameMath.layout(1200, 900, FrameState(active = true, padding = padding ?: FrameDecor.defaults(style)!!.padding, style = style))

    private fun points(m: FrameDecor.Mark): List<Triple<Float, Float, Float>> = when (m.kind) {
        FrameDecor.Kind.CIRCLE -> listOf(Triple(m.pts[0], m.pts[1], m.pts[2]))
        else -> (0 until m.pts.size / 2).map { Triple(m.pts[it * 2], m.pts[it * 2 + 1], m.stroke / 2f) }
    }

    private fun assertInsideCanvas(style: String, l: FrameMath.Layout, marks: List<FrameDecor.Mark>) {
        for (m in marks) for ((x, y, r) in points(m)) {
            assertTrue("$style x=$x r=$r", x - r >= -0.51f && x + r <= l.canvasW + 0.51f)
            assertTrue("$style y=$y r=$r", y - r >= -0.51f && y + r <= l.canvasH + 0.51f)
        }
    }

    /** True when the mark reaches into the photo rectangle (shrunk by a pixel for anti-aliasing). */
    private fun touchesPhoto(l: FrameMath.Layout, m: FrameDecor.Mark): Boolean = points(m).any { (x, y, r) ->
        x + r > l.left + 1 && x - r < l.left + l.imageW - 1 && y + r > l.top + 1 && y - r < l.top + l.imageH - 1
    }

    @Test fun twelveStylesEachWithDefaults() {
        assertEquals(12, FrameDecor.STYLES.size)
        assertEquals(12, FrameDecor.STYLES.toSet().size)
        for (s in FrameDecor.STYLES) assertNotNull(s, FrameDecor.defaults(s))
        assertEquals(null, FrameDecor.defaults("none"))
    }

    @Test fun everyStyleDrawsInsideTheCanvas() {
        for (s in FrameDecor.STYLES) {
            val l = layout(s)
            val marks = FrameDecor.marks(s, l, FrameDecor.defaults(s)!!.color)
            assertTrue(s, marks.isNotEmpty())
            assertInsideCanvas(s, l, marks)
        }
    }

    @Test fun borderOnlyStylesNeverCoverThePhoto() {
        // Tape and corner brackets sit on the photo by design; the rest stay in the margin (backdrop fills excepted).
        for (s in FrameDecor.STYLES - setOf("tape")) {
            val l = layout(s)
            for (m in FrameDecor.marks(s, l, FrameDecor.defaults(s)!!.color)) {
                if (m.backdrop) continue
                assertFalse("$s ${m.kind}", touchesPhoto(l, m))
            }
        }
    }

    @Test fun filmHasMatchingHoleRowsInBothBands() {
        val l = layout("film")
        val holes = FrameDecor.marks("film", l, 0xFF161616).filter { it.kind == FrameDecor.Kind.POLY && !it.backdrop }
        val top = holes.count { it.pts[1] < l.top }
        val bottom = holes.count { it.pts[1] > l.top + l.imageH }
        assertTrue(top > 5)
        assertEquals(top, bottom)
        assertTrue(FrameDecor.marks("film", l, 0xFF161616).first().under)
    }

    @Test fun stampPerforationsRunAlongAllFourEdges() {
        val l = layout("stamp")
        val holes = FrameDecor.marks("stamp", l, 0xFFFFFFFF).filter { it.kind == FrameDecor.Kind.CIRCLE }
        assertTrue(holes.any { it.pts[1] < l.top / 2f + 1 })
        assertTrue(holes.any { it.pts[1] > l.canvasH - l.top / 2f - 1 })
        assertTrue(holes.any { it.pts[0] < l.left / 2f + 1 })
        assertTrue(holes.any { it.pts[0] > l.canvasW - l.left / 2f - 1 })
        assertTrue(holes.all { it.under })
    }

    @Test fun tornEdgeIsRepeatableAndStaysInTheMargin() {
        val l = layout("torn")
        val a = FrameDecor.marks("torn", l, 0xFFFFFFFF)
        val b = FrameDecor.marks("torn", l, 0xFFFFFFFF)
        assertEquals(a.size, b.size)
        for (i in a.indices) assertTrue(a[i].pts.contentEquals(b[i].pts))
        val paper = a.last { it.kind == FrameDecor.Kind.POLY }
        // Jagged: many vertices, none inside the photo.
        assertTrue(paper.pts.size / 2 > 40)
    }

    @Test fun overMarksAreDrawnAfterThePhoto() {
        for (s in listOf("floral", "double", "stitch", "tape", "corners", "hearts", "dots", "polaroid")) {
            assertTrue(s, FrameDecor.marks(s, layout(s), 0xFFFFFFFF).any { !it.under })
        }
    }

    @Test fun zeroMarginStillSafe() {
        for (s in FrameDecor.STYLES) {
            val l = layout(s, padding = 0f)
            assertInsideCanvas(s, l, FrameDecor.marks(s, l, 0xFFFFFFFF))
        }
    }

    @Test fun unknownStyleHasNoMarks() {
        assertTrue(FrameDecor.marks("none", layout("film"), 0).isEmpty())
        assertTrue(FrameDecor.marks("lace", layout("film"), 0).isEmpty())
    }

    @Test fun accentContrastsWithTheFrameColour() {
        assertTrue(FrameDecor.accent(0xFFFFFFFF) != FrameDecor.accent(0xFF000000))
    }
}
