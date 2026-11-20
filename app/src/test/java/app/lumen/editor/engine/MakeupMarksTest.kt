package app.lumen.editor.engine

import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupMole
import app.lumen.editor.model.MakeupStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MakeupMarksTest {
    private val size = 400

    private fun canvas() = MakeupCanvas(0f, 0f, 1f, 1f, size, size, 1f)

    private fun alpha(layer: ByteArray, u: Float, v: Float): Int {
        val x = (u * size).toInt().coerceIn(0, size - 1)
        val y = (v * size).toInt().coerceIn(0, size - 1)
        return layer[(y * size + x) * 4 + 3].toInt() and 255
    }

    private fun total(layer: ByteArray): Long {
        var s = 0L
        for (i in 0 until size * size) s += layer[i * 4 + 3].toInt() and 255
        return s
    }

    private fun molesAt(angle: Float, mole: MakeupMole): Triple<MakeupCanvas, FaceFrame, Pair<Float, Float>> {
        val face = SynthFaces.face(angleDeg = angle)
        val frame = FaceFrame(face, 1f)
        val c = canvas()
        MakeupMarks.paintMoles(c, face, frame, Makeup(moles = listOf(mole)))
        return Triple(c, frame, frame.toUv(mole.x, mole.y))
    }

    @Test
    fun moleLandsAtItsFramePositionUprightAndTilted() {
        val mole = MakeupMole(0.35f, 0.75f, 0.08f, "mole", 1f)
        for (angle in listOf(0f, 30f)) {
            val (c, _, uv) = molesAt(angle, mole)
            assertTrue("angle $angle", alpha(c.over, uv.first, uv.second) > 180)
            assertEquals(0, alpha(c.over, uv.first + 0.15f, uv.second))
            assertEquals(0, total(c.tint))
            assertEquals(0, total(c.light))
        }
        val a = molesAt(0f, mole).third
        val b = molesAt(30f, mole).third
        assertTrue(abs(a.first - b.first) + abs(a.second - b.second) > 0.05f)
    }

    @Test
    fun moleWithZeroOrNaNAmountPaintsNothing() {
        for (a in listOf(0f, Float.NaN)) {
            val (c, _, _) = molesAt(0f, MakeupMole(0f, 0.5f, 0.1f, "mole", a))
            assertEquals(0, total(c.over))
        }
    }

    @Test
    fun frecklesAreDeterministicAndInsideTheirEllipse() {
        val mole = MakeupMole(0f, 0.45f, 0.9f, "freckles", 1f)
        val (c1, frame, _) = molesAt(30f, mole)
        val (c2, _, _) = molesAt(30f, mole)
        assertTrue(c1.over.contentEquals(c2.over))
        assertTrue(total(c1.over) > 0)
        var outside = 0
        for (y in 0 until size) for (x in 0 until size) {
            if ((c1.over[(y * size + x) * 4 + 3].toInt() and 255) == 0) continue
            val (fx, fy) = frame.fromUv((x + 0.5f) / size, (y + 0.5f) / size)
            val ex = (fx - mole.x) / (mole.size / 2f)
            val ey = (fy - mole.y) / (mole.size / 1.5f / 2f)
            if (ex * ex + ey * ey > 1.05f) outside++
        }
        assertEquals(0, outside)
    }

    @Test
    fun frecklesDifferByListIndex() {
        val face = SynthFaces.face()
        val frame = FaceFrame(face, 1f)
        val m = MakeupMole(0f, 0.45f, 0.9f, "freckles", 1f)
        val two = canvas()
        MakeupMarks.paintMoles(two, face, frame, Makeup(moles = listOf(m, m)))
        val one = canvas()
        MakeupMarks.paintMoles(one, face, frame, Makeup(moles = listOf(m)))
        assertTrue(total(two.over) > total(one.over))
    }

    private fun stroke(pen: String = "color", points: List<Float>, grain: Float = 0f, opacity: Float = 1f, softness: Float = 0.2f, width: Float = 0.05f) =
        MakeupStroke(pen, 0xFFD9606AL, width, opacity, softness, grain, points)

    @Test
    fun colourStrokePaintsAlongPathOnly() {
        val c = canvas()
        MakeupMarks.paintStrokes(c, listOf(stroke(points = listOf(0.2f, 0.5f, 0.8f, 0.5f))), size, size)
        assertTrue(alpha(c.tint, 0.5f, 0.5f) > 200)
        assertTrue(alpha(c.tint, 0.3f, 0.5f) > 200)
        assertEquals(0, alpha(c.tint, 0.5f, 0.7f))
        assertEquals(0, alpha(c.tint, 0.05f, 0.5f))
        assertEquals(0, total(c.light))
        assertEquals(0, total(c.over))
    }

    @Test
    fun singlePointDrawsADisc() {
        val c = canvas()
        MakeupMarks.paintStrokes(c, listOf(stroke(points = listOf(0.5f, 0.5f), width = 0.1f)), size, size)
        assertTrue(alpha(c.tint, 0.5f, 0.5f) > 200)
        // radius = 0.1 * 400 / 2 = 20 px = 0.05 uv
        assertTrue(alpha(c.tint, 0.5f + 0.03f, 0.5f) > 100)
        assertEquals(0, alpha(c.tint, 0.5f + 0.09f, 0.5f))
    }

    @Test
    fun radiusFollowsTheSourceShortSideNotTheGrid() {
        val c = MakeupCanvas(0f, 0f, 1f, 1f, 400, 200, 2f)
        MakeupMarks.paintStrokes(c, listOf(stroke(points = listOf(0.5f, 0.5f), width = 0.15f, softness = 0f)), 800, 400)
        // radius = 0.15 * 400 / 2 * 400 / 800 = 15 grid px both ways (square pixels)
        fun a(x: Int, y: Int) = c.tint[(y * 400 + x) * 4 + 3].toInt() and 255
        assertTrue(a(200 + 13, 100) > 0)
        assertEquals(0, a(200 + 18, 100))
        assertTrue(a(200, 100 + 13) > 0)
        assertEquals(0, a(200, 100 + 18))
    }

    @Test
    fun eraserRemovesStrokeButNotEarlierCanvasPaint() {
        val c = canvas()
        val m = c.mask()
        c.fillEllipse(m, 0.5f, 0.5f, 40f, 40f)
        c.paint(c.tint, m, 0xFF3070C0L, 1f)
        val strokes = listOf(
            stroke(points = listOf(0.2f, 0.2f, 0.8f, 0.2f)),
            stroke(pen = "eraser", points = listOf(0.1f, 0.2f, 0.9f, 0.2f), width = 0.1f, softness = 0f),
            stroke(pen = "eraser", points = listOf(0.4f, 0.5f, 0.6f, 0.5f), width = 0.1f, softness = 0f),
        )
        MakeupMarks.paintStrokes(c, strokes, size, size)
        assertEquals(0, alpha(c.tint, 0.5f, 0.2f))
        assertEquals(255, alpha(c.tint, 0.5f, 0.5f))
    }

    @Test
    fun eraserOnlyHitsEarlierStrokesNotLaterOnes() {
        val c = canvas()
        val strokes = listOf(
            stroke(pen = "eraser", points = listOf(0.5f, 0.5f), width = 0.2f),
            stroke(points = listOf(0.5f, 0.5f), width = 0.1f),
        )
        MakeupMarks.paintStrokes(c, strokes, size, size)
        assertTrue(alpha(c.tint, 0.5f, 0.5f) > 200)
    }

    @Test
    fun grainAddsOverAlphaAndZeroGrainNone() {
        val pts = listOf(0.2f, 0.5f, 0.8f, 0.5f)
        val plain = canvas()
        MakeupMarks.paintStrokes(plain, listOf(stroke(points = pts, grain = 0f)), size, size)
        assertEquals(0, total(plain.over))
        val glit = canvas()
        MakeupMarks.paintStrokes(glit, listOf(stroke(points = pts, grain = 0.5f, width = 0.08f)), size, size)
        assertTrue(total(glit.over) > 0)
        assertEquals(0, alpha(glit.over, 0.5f, 0.8f))
    }

    @Test
    fun highlightAndContourPensUseTheLightLayerOnly() {
        for (pen in listOf("highlight", "contour")) {
            val c = canvas()
            MakeupMarks.paintStrokes(c, listOf(stroke(pen = pen, points = listOf(0.3f, 0.5f, 0.7f, 0.5f))), size, size)
            assertTrue(pen, alpha(c.light, 0.5f, 0.5f) > 200)
            assertEquals(pen, 0, total(c.tint))
            assertEquals(pen, 0, total(c.over))
        }
    }

    @Test
    fun softnessFeathersTheEdgeAndOpacityScales() {
        val hard = canvas()
        MakeupMarks.paintStrokes(hard, listOf(stroke(points = listOf(0.5f, 0.5f), width = 0.1f, softness = 0f)), size, size)
        val soft = canvas()
        MakeupMarks.paintStrokes(soft, listOf(stroke(points = listOf(0.5f, 0.5f), width = 0.1f, softness = 1f)), size, size)
        assertTrue(alpha(soft.tint, 0.5f + 0.045f, 0.5f) < alpha(hard.tint, 0.5f + 0.045f, 0.5f))
        val half = canvas()
        MakeupMarks.paintStrokes(half, listOf(stroke(points = listOf(0.5f, 0.5f), opacity = 0.5f)), size, size)
        assertEquals(128f, alpha(half.tint, 0.5f, 0.5f).toFloat(), 2f)
    }

    @Test
    fun badInputIsSafe() {
        val c = canvas()
        val s = MakeupStroke("color", 0xFFFF0000L, Float.NaN, Float.NaN, Float.NaN, Float.NaN, listOf(Float.NaN, 0.5f, 0.5f, 0.5f, 0.4f))
        MakeupMarks.paintStrokes(c, listOf(s, stroke(points = emptyList())), size, size)
        // NaN opacity falls back to 0.6.
        assertEquals(153f, alpha(c.tint, 0.5f, 0.5f).toFloat(), 4f)
    }
}
