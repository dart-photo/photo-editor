package app.lumen.editor.engine

import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MakeupEyesTest {
    private class Rig(angle: Float = 0f, scale: Float = 0.8f) {
        val face = SynthFaces.face(0.5f, 0.5f, scale, angle)
        val frame = FaceFrame(face, 1f)
        val canvas: MakeupCanvas

        init {
            val b = MakeupBake.box(listOf(face), emptyList(), 1000, 1000)!!
            canvas = MakeupCanvas(b[0], b[1], b[2], b[3], ((b[2] - b[0]) * 1000).roundToInt(), ((b[3] - b[1]) * 1000).roundToInt(), 1f)
        }

        fun run(m: Makeup) = MakeupEyes.paint(canvas, face, frame, m)

        /** Max alpha (0..255) of [layer] in a 3x3 neighbourhood of the grid pixel at frame point (fx, fy). */
        fun alpha(layer: ByteArray, fx: Float, fy: Float): Int {
            val (u, v) = frame.toUv(fx, fy)
            val cx = floor(canvas.gx(u)).toInt()
            val cy = floor(canvas.gy(v)).toInt()
            var best = 0
            for (y in cy - 1..cy + 1) for (x in cx - 1..cx + 1) {
                if (x < 0 || y < 0 || x >= canvas.width || y >= canvas.height) continue
                best = maxOf(best, layer[(y * canvas.width + x) * 4 + 3].toInt() and 255)
            }
            return best
        }

        fun px(layer: ByteArray, fx: Float, fy: Float, ch: Int): Int {
            val (u, v) = frame.toUv(fx, fy)
            val x = floor(canvas.gx(u)).toInt()
            val y = floor(canvas.gy(v)).toInt()
            return layer[(y * canvas.width + x) * 4 + ch].toInt() and 255
        }

        fun f(i: Int) = frame.of(face, i)
    }

    private fun item(style: String = "", amount: Float = 1f, finish: String = "", color: Long = 0L, color2: Long = 0L) =
        MakeupItem(style = style, amount = amount, finish = finish, color = color, color2 = color2)

    private val angles = listOf(0f, 30f, -30f)

    @Test
    fun shadowSitsAboveTheEyeNotInTheEyeNorOnTheCheek() {
        for (a in angles) {
            val r = Rig(a)
            r.run(Makeup(shadow = item()))
            for ((iris, top) in listOf(468 to 159, 473 to 386)) {
                val (ix, iy) = r.f(iris)
                val (_, ty) = r.f(top)
                assertTrue("above @$a", r.alpha(r.canvas.tint, ix, ty - 0.06f) > 30)
                assertEquals("eyeball @$a", 0, r.alpha(r.canvas.tint, ix, iy))
                assertEquals("cheek @$a", 0, r.alpha(r.canvas.tint, ix, iy + 0.5f))
            }
        }
    }

    @Test
    fun shadowStylesDiffer() {
        val r = Rig()
        r.run(Makeup(shadow = item("smoky")))
        val (cx, ty) = r.f(159)
        val outerX = r.f(33).first
        val innerX = r.f(133).first
        // Outer third carries the darkest colour (color3 = colour x 0.5), inner third the base colour.
        val y = ty - 0.05f
        val nearOuter = r.px(r.canvas.tint, outerX + (innerX - outerX) * 0.1f, y, 0)
        val nearInner = r.px(r.canvas.tint, outerX + (innerX - outerX) * 0.9f, y, 0)
        assertTrue("outer $nearOuter inner $nearInner", nearOuter > 0 && nearOuter < nearInner)
        // Smudge under the outer half of the lower lash line only for smoky.
        val (_, by) = r.f(145)
        assertTrue(r.alpha(r.canvas.tint, outerX + (innerX - outerX) * 0.25f, by + 0.03f) > 0)
        assertTrue(r.alpha(r.canvas.tint, outerX + (innerX - outerX) * 0.9f, by + 0.03f) < 10)
        // outer: nothing over the inner third.
        val o = Rig()
        o.run(Makeup(shadow = item("outer")))
        assertTrue(o.alpha(o.canvas.tint, o.f(33).first + (innerX - outerX) * 0.1f, y) > 0)
        assertEquals(0, o.alpha(o.canvas.tint, o.f(33).first + (innerX - outerX) * 0.85f, y))
        assertTrue(cx.isFinite())
    }

    @Test
    fun shimmerAddsGlitterOnlyWhenAsked() {
        val a = Rig(); a.run(Makeup(shadow = item("lid", finish = "shimmer")))
        val b = Rig(); b.run(Makeup(shadow = item("lid", finish = "matte")))
        assertTrue(a.canvas.over.any { it.toInt() != 0 })
        assertTrue(b.canvas.over.all { it.toInt() == 0 })
    }

    @Test
    fun wingLinerReachesBeyondTheOuterCornerThinDoesNot() {
        for (a in angles) {
            for ((ring, sgn) in listOf(FaceMath.EYE_L to -1f, FaceMath.EYE_R to 1f)) {
                val wing = Rig(a); wing.run(Makeup(liner = item("wing")))
                val thin = Rig(a); thin.run(Makeup(liner = item("thin")))
                val (ox, oy) = wing.f(ring[0])
                val (ix, _) = wing.f(ring[8])
                val w = hypot(ox - ix, 0f)
                val tx = ox + sgn * 0.14f * w
                val ty = oy - 0.05f * w
                assertTrue("wing @$a", wing.alpha(wing.canvas.over, tx, ty) > 100)
                assertEquals("thin @$a", 0, thin.alpha(thin.canvas.over, tx, ty))
            }
        }
    }

    @Test
    fun linerFollowsTheLidAndStaysOutOfTheEye() {
        val r = Rig()
        r.run(Makeup(liner = item("thin")))
        val (x, y) = r.f(159)
        assertTrue(r.alpha(r.canvas.over, x, y - 0.012f) > 100)
        assertEquals(0, r.alpha(r.canvas.over, x, y + 0.02f))
    }

    @Test
    fun naturalLashesGrowUpwardOnly() {
        for (a in angles) {
            val r = Rig(a)
            r.run(Makeup(lashes = item("natural")))
            val (ox, _) = r.f(33)
            val (ix, _) = r.f(133)
            val (_, top) = r.f(159)
            val (_, bottom) = r.f(145)
            var above = 0
            var below = 0
            for (k in 0..40) {
                val x = ox + (ix - ox) * k / 40f
                for (j in 0..16) {
                    // Strands are anti-aliased, so count clearly visible pixels rather than fully opaque ones.
                    if (r.alpha(r.canvas.over, x, top - 0.01f - 0.0125f * j) > 64) above++
                    if (r.alpha(r.canvas.over, x, bottom + 0.03f + 0.0125f * j) > 64) below++
                }
            }
            assertTrue("above @$a: $above", above > 10)
            assertEquals("below @$a", 0, below)
        }
    }

    @Test
    fun lashStylesDifferInCoverageAndDollGetsLowerLashes() {
        fun total(style: String): Int { val r = Rig(); r.run(Makeup(lashes = item(style))); return r.canvas.over.indices.count { it % 4 == 3 && r.canvas.over[it].toInt() != 0 } }
        assertTrue(total("dense") > total("natural"))
        assertTrue(total("long") > total("natural"))
        val d = Rig(); d.run(Makeup(lashes = item("doll")))
        val (x, y) = d.f(145)
        var low = 0
        for (k in 0..30) low += d.alpha(d.canvas.over, d.f(33).first + (d.f(133).first - d.f(33).first) * k / 30f, y + 0.015f)
        assertTrue(low > 0)
    }

    @Test
    fun lensTintsTheIrisButNotThePupilOrOutsideTheEye() {
        for (a in angles) {
            val r = Rig(a)
            r.run(Makeup(lens = item()))
            for (iris in listOf(468, 473)) {
                val (cx, cy) = r.f(iris)
                val rf = hypot(r.f(iris + 1).first - cx, r.f(iris + 1).second - cy)
                assertTrue("iris @$a", r.alpha(r.canvas.tint, cx + 0.6f * rf, cy) > 100)
                assertTrue("iris @$a", r.alpha(r.canvas.tint, cx, cy - 0.6f * rf) > 100)
                assertEquals("pupil @$a", 0, r.px(r.canvas.tint, cx, cy, 3))
                assertEquals("outside @$a", 0, r.alpha(r.canvas.tint, cx, cy + 0.2f))
                assertEquals("beside iris @$a", 0, r.alpha(r.canvas.tint, cx + 1.6f * rf, cy))
            }
        }
    }

    @Test
    fun lensIsClippedToTheEyeOpening() {
        val r = Rig()
        // Squash the eye opening to half the iris height: iris parts above and below it must stay clean.
        val p = r.face.points
        for (idx in FaceMath.EYE_L) p[idx * 2 + 1] = -0.08f * 0.8f + 0.5f + (p[idx * 2 + 1] - (-0.08f * 0.8f + 0.5f)) * 0.3f
        r.run(Makeup(lens = item("solid")))
        val (cx, cy) = r.f(468)
        val rf = hypot(r.f(469).first - cx, r.f(469).second - cy)
        assertTrue(r.alpha(r.canvas.tint, cx + 0.6f * rf, cy) > 100)
        assertEquals(0, r.alpha(r.canvas.tint, cx, cy - 0.85f * rf))
    }

    @Test
    fun lensStylesUseTheSecondColourOutside() {
        val ring = Rig(); ring.run(Makeup(lens = item("ring", color = 0xFFFF0000L, color2 = 0xFF0000FFL)))
        val (cx, cy) = ring.f(468)
        val rf = hypot(ring.f(469).first - cx, ring.f(469).second - cy)
        val inner = ring.px(ring.canvas.tint, cx + 0.55f * rf, cy, 0)
        val outer = ring.px(ring.canvas.tint, cx + 0.92f * rf, cy, 2)
        assertTrue("red inside $inner", inner > 100)
        assertTrue("blue at the rim $outer", outer > 100)
        val g = Rig(); g.run(Makeup(lens = item("gradient", color = 0xFFFF0000L, color2 = 0xFF0000FFL)))
        assertTrue(g.px(g.canvas.tint, cx + 0.4f * rf, cy, 0) > g.px(g.canvas.tint, cx + 0.9f * rf, cy, 0))
        val s = Rig(); s.run(Makeup(lens = item("sun", color = 0xFFFF0000L, color2 = 0xFF0000FFL)))
        var red = 0; var blue = 0
        for (k in 0 until 48) {
            val ang = k * Math.PI.toFloat() / 24f
            val x = cx + 0.7f * rf * kotlin.math.cos(ang)
            val y = cy + 0.7f * rf * kotlin.math.sin(ang)
            if (s.px(s.canvas.tint, x, y, 0) > s.px(s.canvas.tint, x, y, 2)) red++ else blue++
        }
        assertTrue("sun red $red blue $blue", red > 8 && blue > 8)
    }

    @Test
    fun catchlightSitsAtTheSameOffsetInBothEyes() {
        for (a in angles) for (style in listOf("dot", "star", "window", "heart")) {
            val r = Rig(a)
            r.run(Makeup(catchlight = item(style)))
            val offs = ArrayList<Pair<Float, Float>>()
            for (iris in listOf(468, 473)) {
                val (cx, cy) = r.f(iris)
                val rf = hypot(r.f(iris + 1).first - cx, r.f(iris + 1).second - cy)
                var sw = 0f; var sx = 0f; var sy = 0f
                for (i in 0 until 41) for (j in 0 until 41) {
                    val fx = cx + (i - 20) * rf / 12f
                    val fy = cy + (j - 20) * rf / 12f
                    val al = r.alpha(r.canvas.over, fx, fy).toFloat()
                    sw += al; sx += al * (fx - cx); sy += al * (fy - cy)
                }
                assertTrue("$style @$a has light", sw > 0f)
                offs += (sx / sw / rf) to (sy / sw / rf)
            }
            assertEquals("$style @$a x", offs[0].first, offs[1].first, 0.12f)
            assertEquals("$style @$a y", offs[0].second, offs[1].second, 0.12f)
            assertTrue("$style up-left ${offs[0]}", offs[0].first < -0.1f && offs[0].second < -0.1f)
        }
    }

    @Test
    fun doubleCatchlightHasTwoSpots() {
        val a = Rig(); a.run(Makeup(catchlight = item("dot")))
        val b = Rig(); b.run(Makeup(catchlight = item("double")))
        fun cover(r: Rig) = r.canvas.over.indices.count { it % 4 == 3 && r.canvas.over[it].toInt() != 0 }
        assertTrue(cover(b) > cover(a))
    }

    @Test
    fun lidLineIsAboveTheLidNotOnIt() {
        for (a in angles) for (style in listOf("narrow", "wide")) {
            val r = Rig(a)
            r.run(Makeup(lid = item(style)))
            val (x, top) = r.f(159)
            val h = hypot(r.f(159).first - r.f(145).first, r.f(159).second - r.f(145).second)
            val d = if (style == "wide") 0.6f else 0.35f
            assertTrue("line $style @$a", r.alpha(r.canvas.light, x, top - d * h) > 20)
            assertEquals("lid $style @$a", 0, r.alpha(r.canvas.light, x, top + 0.005f))
            // Fades out towards the corners.
            val ox = r.f(33).first
            assertTrue(r.alpha(r.canvas.light, ox, top) < r.alpha(r.canvas.light, x, top - d * h) + 1)
        }
        // wide sits higher than narrow.
        val n = Rig(); n.run(Makeup(lid = item("narrow")))
        val w = Rig(); w.run(Makeup(lid = item("wide")))
        val (x, top) = n.f(159)
        assertTrue(n.alpha(n.canvas.light, x, top - 0.35f * 0.125f) > w.alpha(w.canvas.light, x, top - 0.35f * 0.125f))
    }

    @Test
    fun aegyoBandIsBelowTheLowerLid() {
        for (a in angles) {
            val r = Rig(a)
            r.run(Makeup(aegyo = item("natural")))
            val (x, bottom) = r.f(145)
            val h = hypot(r.f(159).first - r.f(145).first, r.f(159).second - r.f(145).second)
            assertTrue("band @$a", r.alpha(r.canvas.light, x, bottom + 0.4f * h) > 30)
            assertEquals("eye @$a", 0, r.alpha(r.canvas.light, x, bottom - 0.5f * h))
            assertEquals("cheek @$a", 0, r.alpha(r.canvas.light, x, bottom + 0.6f))
        }
    }

    @Test
    fun smallFaceGetsTheMakeupInTheRightRelativePlace() {
        val r = Rig(0f, 0.09f)
        r.run(Makeup(shadow = item(), liner = item("wing"), lashes = item("natural"), lens = item(), catchlight = item("dot"), lid = item("narrow"), aegyo = item("natural")))
        val (cx, cy) = r.f(468)
        val (_, top) = r.f(159)
        assertTrue(r.alpha(r.canvas.tint, cx, top - 0.06f) > 0)
        assertTrue(r.canvas.over.any { it.toInt() != 0 })
        assertTrue(r.alpha(r.canvas.tint, cx + 0.4f * 0.05f, cy) > 0)
    }

    @Test
    fun noPaintInsideTheEyeOpeningExceptLensAndCatchlight() {
        for (a in angles) {
            val r = Rig(a)
            r.run(
                Makeup(
                    shadow = item("smoky", finish = "shimmer"), lid = item("wide"), aegyo = item("natural"), liner = item("cat"),
                    lashes = item("doll"),
                ),
            )
            val open = r.canvas.mask()
            r.canvas.fillLandmarks(open, r.face, FaceMath.EYE_L)
            r.canvas.fillLandmarks(open, r.face, FaceMath.EYE_R)
            for (i in 0 until r.canvas.n) if (open[i] > 0f) {
                for (layer in listOf(r.canvas.tint, r.canvas.light, r.canvas.over)) assertEquals("@$a px $i", 0, layer[i * 4 + 3].toInt() and 255)
            }
        }
    }

    @Test
    fun lensAndCatchlightStayInsideTheEyeOpening() {
        val r = Rig(30f)
        r.run(Makeup(lens = item("sun"), catchlight = item("star")))
        val open = r.canvas.mask()
        r.canvas.fillLandmarks(open, r.face, FaceMath.EYE_L)
        r.canvas.fillLandmarks(open, r.face, FaceMath.EYE_R)
        for (i in 0 until r.canvas.n) if (open[i] <= 0f) {
            assertEquals(0, r.canvas.tint[i * 4 + 3].toInt() and 255)
            assertEquals(0, r.canvas.over[i * 4 + 3].toInt() and 255)
        }
    }

    @Test
    fun zeroAndNanAmountPaintNothing() {
        for (amount in listOf(0f, Float.NaN, -1f)) {
            val r = Rig()
            r.run(
                Makeup(
                    shadow = item(amount = amount), lid = item(amount = amount), aegyo = item(amount = amount), liner = item("cat", amount),
                    lashes = item(amount = amount), lens = item(amount = amount), catchlight = item(amount = amount),
                ),
            )
            for (layer in listOf(r.canvas.tint, r.canvas.light, r.canvas.over)) assertTrue(layer.all { it.toInt() == 0 })
        }
    }

    @Test
    fun unknownStyleAndEmptyColourFallBackToTheDefaults() {
        val a = Rig(); a.run(Makeup(shadow = item("")))
        val b = Rig(); b.run(Makeup(shadow = item("nope")))
        val c = Rig(); c.run(Makeup(shadow = item("lid")))
        assertTrue(a.canvas.tint.contentEquals(c.canvas.tint))
        assertTrue(b.canvas.tint.contentEquals(c.canvas.tint))
        assertTrue(c.canvas.tint.any { it.toInt() != 0 })
    }
}
