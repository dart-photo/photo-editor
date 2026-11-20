package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.CloneStroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.hypot

class BlemishMathTest {
    private val n = 600
    private val face: Face = SynthFaces.face()
    private val skinColor = rgb(200, 150, 130)

    private fun rgb(r: Int, g: Int, b: Int) = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or b
    private fun lum(c: Int) = 0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)

    /** Flat skin with a little noise; the face oval is 180 × 240 px (half axes) around (300, 300). */
    private fun skinImage(): IntArray {
        val rnd = Random(7)
        return IntArray(n * n) {
            val d = rnd.nextInt(7) - 3
            rgb(200 + d, 150 + d, 130 + d)
        }
    }

    private fun dot(px: IntArray, cx: Int, cy: Int, r: Double, color: Int) {
        for (y in 0 until n) for (x in 0 until n) if (hypot(x + 0.5 - cx, y + 0.5 - cy) <= r) px[y * n + x] = color
    }

    private fun near(s: List<CloneStroke>, x: Int, y: Int, tol: Double = 5.0) =
        s.any { hypot(it.points[0] * n - x, it.points[1] * n - y) <= tol }

    private fun detect(px: IntArray, kind: String = "acne", existing: List<CloneStroke> = emptyList()) =
        BlemishMath.detect(px, n, n, listOf(face), kind, existing)

    @Test fun findsDarkDotOnCheek() {
        val px = skinImage()
        dot(px, 222, 340, 3.0, rgb(120, 80, 70))
        val s = detect(px)
        assertEquals(1, s.size)
        assertTrue(near(s, 222, 340))
        assertEquals("heal", s[0].mode)
        assertEquals(0.35f, s[0].hardness, 0f)
        assertEquals(2, s[0].points.size)
    }

    @Test fun findsRedDotOnCheek() {
        val px = skinImage()
        dot(px, 380, 345, 3.0, rgb(225, 100, 100))
        val s = detect(px)
        assertEquals(1, s.size)
        assertTrue(near(s, 380, 345))
    }

    @Test fun ignoresDotsInEyeAndOnLips() {
        val px = skinImage()
        dot(px, 228, 252, 3.0, rgb(30, 20, 20))
        dot(px, 300, 420, 3.0, rgb(200, 60, 70))
        assertTrue(detect(px).isEmpty())
    }

    @Test fun ignoresNostrilBrowAndEdgeShadow() {
        val px = skinImage()
        dot(px, 276, 324, 3.0, rgb(40, 30, 30)) // nostril
        dot(px, 228, 198, 3.0, rgb(40, 30, 30)) // brow
        // Dark band along the jaw / hairline: a shadow, not a spot.
        for (y in 0 until n) for (x in 0 until n) {
            val e = hypot((x - 300) / 180.0, (y - 300) / 240.0)
            if (e in 0.9..1.0) px[y * n + x] = rgb(120, 90, 80)
        }
        assertTrue(detect(px).isEmpty())
    }

    @Test fun cleanSkinGivesNothing() {
        assertTrue(detect(skinImage()).isEmpty())
        assertTrue(detect(skinImage(), "mole").isEmpty())
    }

    @Test fun moleModeFindsDarkTwelvePixelDotButNotFaintRedOne() {
        val px = skinImage()
        dot(px, 222, 340, 6.0, rgb(90, 60, 50))
        val faint = skinImage()
        dot(faint, 380, 345, 6.0, rgb(215, 125, 115))
        val s = detect(px, "mole")
        assertEquals(1, s.size)
        assertTrue(near(s, 222, 340, 6.0))
        assertTrue(detect(faint, "mole").isEmpty())
        assertEquals("acne mode sees the red one", 1, detect(faint, "acne").size)
    }

    @Test fun healSourceLiesOnSkinAndAwayFromOtherSpots() {
        val px = skinImage()
        dot(px, 222, 340, 3.0, rgb(120, 80, 70))
        dot(px, 252, 340, 3.0, rgb(120, 80, 70))
        val s = detect(px)
        assertEquals(2, s.size)
        for (st in s) {
            val sx = st.points[0] * n + st.dx * n
            val sy = st.points[1] * n + st.dy * n
            assertTrue("inside the oval", hypot((sx - 300) / 180.0, (sy - 300) / 240.0) < 0.85)
            for (o in s) if (o !== st) assertTrue("clear of the other spot", hypot(sx - o.points[0] * n, sy - o.points[1] * n) > 6.0)
            assertTrue("close by", hypot(st.dx * n, st.dy * n) < 20.0)
            assertEquals(2f * 3f * 1.6f / n, st.width, 0.01f)
        }
    }

    @Test fun healSourceAvoidsAnEyeNextToTheSpot() {
        val px = skinImage()
        // Just under the left eye hole: downward directions are skin, the eye is not.
        dot(px, 228, 285, 3.0, rgb(120, 80, 70))
        val s = detect(px)
        assertEquals(1, s.size)
        val sy = s[0].points[1] * n + s[0].dy * n
        assertTrue("source not up in the eye: $sy", sy > 270)
    }

    @Test fun secondRunWithFirstResultAsExistingFindsNothing() {
        val px = skinImage()
        dot(px, 222, 340, 3.0, rgb(120, 80, 70))
        dot(px, 380, 345, 3.0, rgb(225, 100, 100))
        val first = detect(px)
        assertEquals(2, first.size)
        assertTrue(detect(px, "acne", first).isEmpty())
    }

    @Test fun healingTheFoundStrokeRemovesTheSpot() {
        val px = skinImage()
        dot(px, 222, 340, 3.0, rgb(120, 80, 70))
        val s = detect(px)
        CloneMath.apply(px, n, n, s)
        val l = lum(px[340 * n + 222])
        assertTrue("spot healed to skin level: $l", l > lum(skinColor) - 8)
    }

    @Test fun smallOrMissingFacesAndBadInputGiveNothing() {
        val px = skinImage()
        dot(px, 222, 340, 3.0, rgb(120, 80, 70))
        assertTrue(BlemishMath.detect(px, n, n, emptyList(), "acne").isEmpty())
        val small = Face(face.points, face.left, face.top, face.right, face.bottom, tooSmall = true)
        assertTrue(BlemishMath.detect(px, n, n, listOf(small), "acne").isEmpty())
        assertTrue(BlemishMath.detect(IntArray(4), n, n, listOf(face), "acne").isEmpty())
    }

    @Test fun atMostFortySpotsPerFace() {
        val px = skinImage()
        for (j in 0 until 7) for (i in 0 until 8) dot(px, 170 + i * 36, 330 + j * 20, 2.5, rgb(120, 80, 70))
        assertTrue(detect(px).size <= 40)
    }
}
