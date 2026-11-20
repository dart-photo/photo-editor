package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MakeupFaceTest {
    private val src = 1000

    private fun canvasFor(face: Face): MakeupCanvas {
        val b = MakeupBake.box(listOf(face), emptyList(), src, src)!!
        val bw = (b[2] - b[0]) * src
        val bh = (b[3] - b[1]) * src
        val k = min(1f, MakeupBake.MAX_SIDE / max(bw, bh))
        return MakeupCanvas(b[0], b[1], b[2], b[3], max(1, (bw * k).roundToInt()), max(1, (bh * k).roundToInt()), 1f)
    }

    private fun paint(face: Face, m: Makeup): MakeupCanvas {
        val c = canvasFor(face)
        MakeupFace.paint(c, face, FaceFrame(face, 1f), m)
        return c
    }

    private fun a(layer: ByteArray, c: MakeupCanvas, u: Float, v: Float): Int {
        val x = c.gx(u).toInt().coerceIn(0, c.width - 1)
        val y = c.gy(v).toInt().coerceIn(0, c.height - 1)
        return layer[(y * c.width + x) * 4 + 3].toInt() and 255
    }

    private fun item(style: String = "", finish: String = "", amount: Float = 1f, color: Long = 0L) =
        MakeupItem(style = style, finish = finish, amount = amount, color = color)

    private val face = SynthFaces.face()

    @Test fun lipsTintTheRingButNotTheInnerMouth() {
        val c = paint(face, Makeup(lips = item()))
        assertTrue(a(c.tint, c, 0.5f, 0.68f) > 150)
        assertEquals(0, a(c.tint, c, 0.5f, 0.7f))
    }

    @Test fun glossPutsOverAlphaOnlyInsideTheLips() {
        val c = paint(face, Makeup(lips = item(finish = "gloss")))
        // Lower-lip centre (between inner 0.705 and outer 0.73).
        assertTrue(a(c.over, c, 0.5f, 0.718f) > 20)
        assertEquals(0, a(c.over, c, 0.5f, 0.7f))
        assertEquals(0, a(c.over, c, 0.35f, 0.6f))
        assertEquals(0, a(c.over, c, 0.5f, 0.9f))
        val peak = (0 until c.n).maxOf { c.over[it * 4 + 3].toInt() and 255 }
        assertTrue(peak <= (0.4f * 255f).roundToInt() + 1)
    }

    @Test fun ombreIsStrongestNextToTheInnerMouth() {
        val c = paint(face, Makeup(lips = item(finish = "ombre")))
        val inner = a(c.tint, c, 0.5f, 0.688f)
        val outer = a(c.tint, c, 0.5f, 0.672f)
        assertTrue("inner $inner outer $outer", outer > 0 && inner > 2 * outer)
    }

    @Test fun shimmerAddsOverSparkleInsideTheLips() {
        val c = paint(face, Makeup(lips = item(finish = "shimmer")))
        var lit = 0
        for (i in 0 until c.n) if ((c.over[i * 4 + 3].toInt() and 255) > 0) lit++
        assertTrue(lit > 0)
        assertEquals(0, a(c.over, c, 0.5f, 0.7f))
    }

    @Test fun blushSitsOnTheApplesFollowsTiltAndStaysOffTheNose() {
        for (angle in listOf(0f, 30f)) {
            val f = SynthFaces.face(angleDeg = angle)
            val c = paint(f, Makeup(blush = item()))
            assertTrue("angle $angle", a(c.light, c, f.x(50), f.y(50)) > 80)
            assertTrue(a(c.light, c, f.x(280), f.y(280)) > 80)
            assertEquals(0, a(c.light, c, f.x(1), f.y(1)))
            assertEquals(0, a(c.light, c, c.left, c.top))
        }
    }

    @Test fun blushStylesDiffer() {
        val wide = paint(face, Makeup(blush = item(style = "wide")))
        val apple = paint(face, Makeup(blush = item(style = "apple")))
        // Wide reaches further towards the ear than the apple ellipse.
        val u = 0.5f - 0.22f
        assertTrue(a(wide.light, wide, u, 0.53f) > a(apple.light, apple, u, 0.53f))
    }

    @Test fun smallFaceKeepsRelativeSize() {
        val f = SynthFaces.face(scale = 0.08f)
        val c = paint(f, Makeup(blush = item(), lips = item()))
        assertTrue("apple ${a(c.light, c, f.x(50), f.y(50))}", a(c.light, c, f.x(50), f.y(50)) > 80)
        assertEquals(0, a(c.light, c, f.x(1), f.y(1)))
        val lipV = (f.y(17) + f.y(14)) / 2f
        assertTrue("lip ${a(c.tint, c, f.x(17), lipV)}", a(c.tint, c, f.x(17), lipV) > 30)
    }

    @Test fun contourNoseAndCheekAreSeparate() {
        val fr = FaceFrame(face, 1f)
        val (bu, bv) = fr.toUv(0.12f, 0.2f)
        val (cu, cv) = fr.toUv(-0.88f, 0.67f)
        val nose = paint(face, Makeup(contour = item(style = "nose")))
        val cheek = paint(face, Makeup(contour = item(style = "cheek")))
        assertTrue(a(nose.light, nose, bu, bv) > 20)
        assertEquals(0, a(nose.light, nose, cu, cv))
        assertTrue(a(cheek.light, cheek, cu, cv) > 20)
        assertEquals(0, a(cheek.light, cheek, bu, bv))
    }

    @Test fun contourJawHugsTheLowerOval() {
        val c = paint(face, Makeup(contour = item(style = "jaw")))
        assertTrue(a(c.light, c, 0.5f, 0.88f) > 20)
        assertEquals(0, a(c.light, c, 0.5f, 0.6f))
    }

    @Test fun highlightPutsLightAboveTheCheekAndOnTheChin() {
        val fr = FaceFrame(face, 1f)
        val (au, av) = fr.of(face, 50).let { fr.toUv(it.first, it.second) }
        val cheek = paint(face, Makeup(highlight = item(style = "cheek")))
        val upper = fr.toUv(-0.58f, 0.38f)
        assertTrue("cheek ${a(cheek.light, cheek, upper.first, upper.second)}", a(cheek.light, cheek, upper.first, upper.second) > 30)
        val chin = paint(face, Makeup(highlight = item(style = "chin")))
        assertTrue("chin ${a(chin.light, chin, 0.5f, 0.85f)}", a(chin.light, chin, 0.5f, 0.85f) > 30)
        assertEquals(0, a(chin.light, chin, au, av))
        val nose = paint(face, Makeup(highlight = item(style = "nose")))
        assertTrue("nose ${a(nose.light, nose, 0.5f, 0.45f)}", a(nose.light, nose, 0.5f, 0.45f) > 30)
    }

    @Test fun archedBrowReachesHigherThanStraight() {
        val fr = FaceFrame(face, 1f)
        val (fx, fy) = fr.fromUv(0.5f - 0.133f, 0.5f - 0.175f)
        val (u, v) = fr.toUv(fx, fy - 0.07f)
        val arched = paint(face, Makeup(brows = item(style = "arched")))
        val straight = paint(face, Makeup(brows = item(style = "straight")))
        val aa = a(arched.tint, arched, u, v)
        val sa = a(straight.tint, straight, u, v)
        assertTrue("arched $aa straight $sa", aa > sa + 30)
        // The detected brow itself is always coloured.
        for (s in listOf("natural", "straight", "arched", "soft")) {
            val c = paint(face, Makeup(brows = item(style = s)))
            assertTrue(s, a(c.tint, c, 0.5f - 0.12f, 0.5f - 0.175f) > 100)
        }
    }

    @Test fun foundationTintsCheeksButNotEyesOrLips() {
        val c = paint(face, Makeup(foundation = item()))
        assertTrue(a(c.tint, c, 0.35f, 0.6f) > 20)
        assertEquals(0, a(c.tint, c, 0.38f, 0.42f))
        assertEquals(0, a(c.tint, c, 0.5f, 0.7f))
        assertEquals(0, a(c.tint, c, 0.5f, 0.69f))
    }

    @Test fun zeroAndNanAmountsPaintNothing() {
        for (amount in listOf(0f, Float.NaN, -1f)) {
            val i = item(amount = amount)
            val c = paint(face, Makeup(foundation = i, lips = i, blush = i, contour = i, highlight = i, brows = i))
            assertTrue(c.tint.all { it == 0.toByte() })
            assertTrue(c.light.all { it == 0.toByte() })
            assertTrue(c.over.all { it == 0.toByte() })
        }
    }

    @Test fun nothingLandsInTheEyeOpeningOrInnerMouth() {
        val i = item()
        val c = paint(face, Makeup(foundation = i, lips = item(finish = "gloss"), blush = i, contour = item(style = "full"), highlight = item(style = "full"), brows = i))
        for (layer in listOf(c.tint, c.light, c.over)) {
            assertEquals(0, a(layer, c, 0.38f, 0.42f))
            assertEquals(0, a(layer, c, 0.62f, 0.42f))
            assertEquals(0, a(layer, c, 0.5f, 0.7f))
        }
    }

    @Test fun unknownStyleFallsBackToDefault() {
        val d = paint(face, Makeup(blush = item(style = "")))
        val x = paint(face, Makeup(blush = item(style = "zzz")))
        assertTrue(d.light.contentEquals(x.light))
    }
}
