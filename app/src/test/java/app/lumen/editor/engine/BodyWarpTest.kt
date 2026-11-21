package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.model.BodyState
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyWarpTest {
    private val n = BodyWarp.SIZE
    private val pose = SynthPoses.pose() // square photo; shoulders y .28, hips y .55, head ~ (.5, .15)

    private fun at(f: FloatArray?, x: Float, y: Float, c: Int): Float {
        if (f == null) return 0f
        return f[((y * n).toInt().coerceIn(0, n - 1) * n + (x * n).toInt().coerceIn(0, n - 1)) * 2 + c]
    }
    private fun ox(f: FloatArray?, x: Float, y: Float) = at(f, x, y, 0)
    private fun oy(f: FloatArray?, x: Float, y: Float) = at(f, x, y, 1)
    private fun build(s: BodyState, p: Pose = pose, mask: Mask? = null, aspect: Float = 1f) = BodyWarp.build(p, mask, s, aspect)
    private fun withVisibility(p: Pose, id: Int, v: Float) = Pose(p.points.copyOf().also { it[id * 3 + 2] = v })

    // A bar of "person" 0.1 either side of the torso axis, full height: the sloppy mask of a person seen from afar.
    private fun bar(): Mask {
        val w = 200
        val a = ByteArray(w * w)
        for (y in 0 until w) for (x in 0 until w) if (abs((x + 0.5f) / w - 0.5f) <= 0.1f) a[y * w + x] = 255.toByte()
        return Mask(w, w, a)
    }

    @Test fun allZeroIsNull() {
        assertNull(build(BodyState()))
        assertNull(build(BodyState(slim = Float.NaN)))
        assertTrue(!BodyWarp.isActive(BodyState(legsLong = 1f, height = 1f)))
    }

    @Test fun fieldHasTheWarpFieldLayout() {
        assertEquals(n * n * 2, build(BodyState(slim = 1f))!!.size)
    }

    @Test fun slimContractsAcrossTheTorso() {
        val f = build(BodyState(slim = 1f, protect = false))
        assertTrue(ox(f, 0.6f, 0.42f) > 0.003f) // right of the axis samples further right
        assertTrue(ox(f, 0.4f, 0.42f) < -0.003f)
        assertEquals(0f, ox(f, 0.5f, 0.42f), 1e-3f) // the axis itself stays
        assertEquals(0f, oy(f, 0.6f, 0.42f), 1e-3f)
        assertEquals(0f, ox(f, 0.95f, 0.42f), 0f) // far background is out of reach
    }

    @Test fun negativeSlimBulges() {
        assertTrue(ox(build(BodyState(slim = -1f, protect = false)), 0.6f, 0.42f) < -0.003f)
    }

    @Test fun protectionKeepsAFarLineStill() {
        val s = BodyState(slim = 1f, waist = 1f)
        // x = 0.66 is inside the slim reach (1.2 W = 0.19 from the axis) but 0.06 outside the person.
        val x = 0.66f
        val off = build(s.copy(protect = false), mask = bar())
        val on = build(s, mask = bar())
        assertTrue(abs(ox(off, x, 0.42f)) > 1e-3f)
        for (y in listOf(0.3f, 0.36f, 0.42f, 0.5f)) assertEquals(0f, ox(on, x, y), 0f)
        // Skin near the body edge still moves with protection on.
        assertTrue(ox(on, 0.58f, 0.42f) > 0.002f)
    }

    @Test fun protectWeightFadesOutwards() {
        val w = BodyWarp.protectWeight(bar(), 1f)
        fun at(x: Float) = w[(0.5f * n).toInt() * n + (x * n).toInt()]
        assertEquals(1f, at(0.5f), 1e-4f)
        assertEquals(1f, at(0.6f), 1e-3f) // the mask edge itself is untouched
        assertTrue(at(0.64f) in 0.05f..0.95f) // soft edge, 3 % beyond the mask
        assertEquals(0f, at(0.8f), 1e-5f)
    }

    @Test fun maskIsStretchedToTheSourceNotTheSquare() {
        // On a 2:1 photo the 3 % growth is 3 % of the short side, so a column 0.05 (0.1 short sides) outside stays at 0.
        val w = BodyWarp.protectWeight(bar(), 2f)
        assertEquals(0f, w[(0.5f * n).toInt() * n + (0.7f * n).toInt()], 0f)
    }

    @Test fun waistActsAroundSixtyPercent() {
        val f = build(BodyState(waist = 1f, protect = false))
        val y = 0.28f + 0.6f * 0.27f
        assertTrue(ox(f, 0.6f, y) > 0.003f)
        assertEquals(0f, ox(f, 0.6f, 0.2f), 0f) // above the shoulders
        assertEquals(0f, ox(f, 0.6f, 0.7f), 0f) // below the hips
    }

    @Test fun hipsWiden() {
        val f = build(BodyState(hips = 1f, protect = false))
        assertTrue(ox(f, 0.58f, 0.55f) < -0.002f) // wider = sampled from nearer the axis
        assertEquals(0f, ox(f, 0.58f, 0.3f), 0f)
    }

    @Test fun legsOnlyActNearTheirSegments() {
        val f = build(BodyState(legs = 1f, protect = false))
        assertTrue(ox(f, 0.575f, 0.65f) > 0.001f) // outside the person's left thigh
        assertTrue(ox(f, 0.425f, 0.65f) < -0.001f)
        assertEquals(0f, ox(f, 0.58f, 0.3f), 0f) // torso
        assertEquals(0f, ox(f, 0.75f, 0.65f), 0f) // far from the legs
        assertEquals(0f, oy(f, 0.5f, 0.2f), 0f)
    }

    @Test fun armsOnlyActNearTheirSegments() {
        val f = build(BodyState(arms = 1f, protect = false))
        assertTrue(ox(f, 0.625f, 0.35f) > 0.0008f) // outside the person's left upper arm
        assertEquals(0f, ox(f, 0.58f, 0.65f), 0f) // legs
        assertEquals(0f, ox(f, 0.5f, 0.2f), 0f) // head
    }

    @Test fun hiddenArmGivesNoArmWarp() {
        val hidden = withVisibility(pose, Pose.LEFT_ELBOW, 0f)
        val f = build(BodyState(arms = 1f, protect = false), hidden)
        assertEquals(0f, ox(f, 0.625f, 0.35f), 0f)
        assertTrue(ox(f, 0.375f, 0.35f) < -0.0008f) // the other arm still slims
        val none = withVisibility(withVisibility(hidden, Pose.RIGHT_WRIST, 0.2f), Pose.RIGHT_ELBOW, 0.2f)
        assertNull(build(BodyState(arms = 1f, protect = false), none))
    }

    @Test fun croppedLegsAreSkippedButTheTorsoStillWorks() {
        val cropped = withVisibility(withVisibility(pose, Pose.LEFT_ANKLE, 0f), Pose.RIGHT_ANKLE, 0.1f)
        assertNull(build(BodyState(legs = 1f, protect = false), cropped))
        assertTrue(ox(build(BodyState(slim = 1f, protect = false), cropped), 0.6f, 0.42f) > 0.003f)
    }

    @Test fun unseenShouldersSkipTheBodyTerms() {
        assertNull(build(BodyState(slim = 1f, head = 1f), withVisibility(pose, Pose.LEFT_SHOULDER, 0.3f)))
    }

    @Test fun hiddenHipsStillReshapeAHalfLengthPortrait() {
        // Hips below the frame: the model's estimate is plausible (L = 1.69 W), so slim still acts on the torso edge.
        val f = build(BodyState(slim = 1f, protect = false), withVisibility(withVisibility(pose, Pose.LEFT_HIP, 0.1f), Pose.RIGHT_HIP, 0.1f))
        assertNotNull(f)
        assertTrue(ox(f, 0.58f, 0.4f) > 0.001f)
    }

    @Test fun chestBulgesAtTwoPoints() {
        val f = build(BodyState(chest = 1f, protect = false))
        // Chest centres: 25 % down the torso (y .3475), x = .5 +- .22 * W (W = .16).
        assertTrue(ox(f, 0.5352f + 0.02f, 0.3475f) < -0.0015f) // right of the right-hand centre: sampled from nearer it
        assertTrue(ox(f, 0.4648f - 0.02f, 0.3475f) > 0.0015f)
        assertEquals(0f, ox(f, 0.5f, 0.55f), 0f)
        assertTrue(ox(build(BodyState(chest = -1f, protect = false)), 0.5552f, 0.3475f) > 0.0015f) // smaller
    }

    @Test fun shouldersWiden() {
        val f = build(BodyState(shoulders = 1f, protect = false))
        assertTrue(ox(f, 0.58f, 0.28f) < -0.003f) // left shoulder content moves out: read from the inside
        assertTrue(ox(f, 0.42f, 0.28f) > 0.003f)
        assertEquals(0f, ox(f, 0.5f, 0.55f), 0f)
    }

    @Test fun neckLiftsTheHeadAndLeavesTheShouldersAlone() {
        val f = build(BodyState(neck = 1f, protect = false))
        assertTrue(oy(f, 0.5f, 0.15f) > 0.01f) // head content moves up: sampled from below
        assertEquals(0f, ox(f, 0.5f, 0.15f), 1e-3f)
        assertEquals(0f, oy(f, 0.58f, 0.28f), 0f) // at the shoulders
        assertEquals(0f, oy(f, 0.42f, 0.28f), 0f)
        assertTrue(oy(build(BodyState(neck = -1f, protect = false)), 0.5f, 0.15f) < -0.01f)
    }

    @Test fun smallerHeadSamplesFromFurtherOut() {
        val f = build(BodyState(head = 1f, protect = false))
        val cx = (0.5f * 3) / 3 // nose and ears sit at x .5
        assertTrue(ox(f, cx + 0.04f, 0.15f) > 0.002f)
        assertTrue(ox(f, cx - 0.04f, 0.15f) < -0.002f)
        assertTrue(oy(f, 0.5f, 0.15f - 0.04f) < -0.002f)
        assertEquals(0f, oy(f, 0.58f, 0.28f), 0f)
        assertEquals(0f, ox(f, 0.8f, 0.15f), 0f)
    }

    @Test fun tiltedBodyContractsAcrossItsOwnAxis() {
        val p = SynthPoses.pose(angleDeg = 20f)
        val sx = (p.x(Pose.LEFT_SHOULDER) + p.x(Pose.RIGHT_SHOULDER)) / 2f
        val sy = (p.y(Pose.LEFT_SHOULDER) + p.y(Pose.RIGHT_SHOULDER)) / 2f
        val hx = (p.x(Pose.LEFT_HIP) + p.x(Pose.RIGHT_HIP)) / 2f
        val hy = (p.y(Pose.LEFT_HIP) + p.y(Pose.RIGHT_HIP)) / 2f
        val l = hypot(hx - sx, hy - sy)
        val ax = (hx - sx) / l
        val ay = (hy - sy) / l
        val px = -ay
        val py = ax
        val f = build(BodyState(slim = 1f, protect = false), p)
        val qx = sx + ax * 0.5f * l + px * 0.09f
        val qy = sy + ay * 0.5f * l + py * 0.09f
        val across = ox(f, qx, qy) * px + oy(f, qx, qy) * py
        val along = ox(f, qx, qy) * ax + oy(f, qx, qy) * ay
        assertTrue(across > 0.003f)
        assertTrue(abs(along) < 0.02f * across)
        // The mirror point contracts the other way.
        val mx = sx + ax * 0.5f * l - px * 0.09f
        val my = sy + ay * 0.5f * l - py * 0.09f
        assertTrue(ox(f, mx, my) * px + oy(f, mx, my) * py < -0.003f)
    }

    @Test fun aspectKeepsCirclesRound() {
        // Same pose in uv on a 2:1 photo: the head term radius is isotropic, so the offset is not stretched with the aspect.
        val f = build(BodyState(head = 1f, protect = false), aspect = 2f)!!
        assertEquals(n * n * 2, f.size)
        assertTrue(f.all { it.isFinite() })
        assertTrue(ox(f, 0.54f, 0.15f) > 0f)
    }

    @Test fun noOffsetExceedsTheLimit() {
        val all = BodyState(
            slim = 1f, waist = 1f, legs = 1f, arms = 1f, chest = 1f, hips = 1f, shoulders = 1f, neck = 1f, head = 1f, protect = false,
        )
        for (aspect in listOf(1f, 0.6f, 2.2f)) {
            for (sign in listOf(1f, -1f)) {
                val s = all.copy(
                    slim = sign, waist = sign, legs = sign, arms = sign, chest = sign, hips = sign,
                    shoulders = sign, neck = sign, head = sign,
                )
                val f = build(s, SynthPoses.pose(scale = 1.4f), aspect = aspect)!!
                assertTrue(f.all { it.isFinite() && abs(it) <= WarpField.MAX_OFFSET })
            }
        }
        // Out-of-range sliders count as 1.
        val loud = build(BodyState(slim = 50f, protect = false))!!
        val one = build(BodyState(slim = 1f, protect = false))!!
        assertEquals(one[(0.42f * n).toInt() * n * 2 + (0.6f * n).toInt() * 2], loud[(0.42f * n).toInt() * n * 2 + (0.6f * n).toInt() * 2], 0f)
    }

    // Each term alone at slider 1 (and every sign), then all together: the backward map x + ox(x), y + oy(y) must keep
    // increasing along a row / column through the term's centre, and its Jacobian must keep a positive determinant.
    private val terms: List<Triple<String, BodyState, Pair<Float, Float>>> = listOf(
        Triple("slim", BodyState(slim = 1f), 0.5f to 0.415f),
        Triple("waist", BodyState(waist = 1f), 0.5f to 0.44f),
        Triple("legs", BodyState(legs = 1f), 0.55f to 0.75f),
        Triple("arms", BodyState(arms = 1f), 0.62f to 0.3f),
        Triple("chest", BodyState(chest = 1f), 0.535f to 0.3475f),
        Triple("hips", BodyState(hips = 1f), 0.5f to 0.55f),
        Triple("shoulders", BodyState(shoulders = 1f), 0.58f to 0.28f),
        Triple("neck", BodyState(neck = 1f), 0.5f to 0.15f),
        Triple("head", BodyState(head = 1f), 0.5f to 0.15f),
    )

    private fun checkNoFold(name: String, f: FloatArray, row: Float, col: Float, floor: Float = 0.7f) {
        // Differences are per grid step; scale 1 + d/dx(offset) in uv per uv, so a step is 1/n.
        fun dx(gx: Int, gy: Int) = 1f + (f[(gy * n + gx + 1) * 2] - f[(gy * n + gx) * 2]) * n
        fun dy(gx: Int, gy: Int) = 1f + (f[((gy + 1) * n + gx) * 2 + 1] - f[(gy * n + gx) * 2 + 1]) * n
        val gy0 = (row * n).toInt().coerceIn(0, n - 2)
        val gx0 = (col * n).toInt().coerceIn(0, n - 2)
        for (gx in 0 until n - 1) assertTrue("$name row dx ${dx(gx, gy0)}", dx(gx, gy0) > floor)
        for (gy in 0 until n - 1) assertTrue("$name col dy ${dy(gx0, gy)}", dy(gx0, gy) > floor)
        var minDet = Float.MAX_VALUE
        for (gy in 0 until n - 1) for (gx in 0 until n - 1) {
            val a = dx(gx, gy)
            val d = dy(gx, gy)
            val b = (f[(gy * n + gx + 1) * 2 + 1] - f[(gy * n + gx) * 2 + 1]) * n
            val c = (f[((gy + 1) * n + gx) * 2] - f[(gy * n + gx) * 2]) * n
            minDet = minOf(minDet, a * d - b * c)
        }
        assertTrue("$name det $minDet", minDet > 0.5f)
    }

    @Test fun everyTermKeepsTheMapMonotonic() {
        for (sign in listOf(1f, -1f)) for ((name, s, c) in terms) {
            val signed = s.copy(
                slim = s.slim * sign, waist = s.waist * sign, legs = s.legs * sign, arms = s.arms * sign, chest = s.chest * sign,
                hips = s.hips * sign, shoulders = s.shoulders * sign, neck = s.neck * sign, head = s.head * sign, protect = false,
            )
            checkNoFold("$name $sign", build(signed)!!, c.second, c.first)
        }
    }

    @Test fun allTermsTogetherKeepTheMapMonotonic() {
        for (sign in listOf(1f, -1f)) {
            val s = BodyState(
                slim = sign, waist = sign, legs = sign, arms = sign, chest = sign, hips = sign, shoulders = sign, neck = sign,
                head = sign, protect = false,
            )
            checkNoFold("all $sign", build(s)!!, 0.415f, 0.5f, 0.5f)
            checkNoFold("all tilted $sign", build(s, SynthPoses.pose(angleDeg = 20f))!!, 0.415f, 0.5f, 0.5f)
            // With the soft protection weight on top as well.
            checkNoFold("all masked $sign", build(s.copy(protect = true), mask = SynthPoses.mask(pose, 200, 200))!!, 0.415f, 0.5f, 0.5f)
        }
    }

    @Test fun buildIsFast() {
        val s = BodyState(slim = 1f, waist = 1f, legs = 1f, arms = 1f, chest = 1f, hips = 1f, shoulders = 1f, neck = 1f, head = 1f)
        val mask = SynthPoses.mask(pose, 1024, 1024)
        build(s, mask = mask)
        val t0 = System.nanoTime()
        val f = build(s, mask = mask)
        assertNotNull(f)
        assertTrue("build took ${(System.nanoTime() - t0) / 1_000_000} ms", (System.nanoTime() - t0) < 1_500_000_000L)
    }

    // Bow-legged: both knees 0.04 outward of the hip–ankle line (left knee at image x 0.59, right at 0.41, y 0.75).
    private fun bowed(): Pose = Pose(pose.points.copyOf().also {
        it[Pose.LEFT_KNEE * 3] += 0.04f
        it[Pose.RIGHT_KNEE * 3] -= 0.04f
    })

    @Test fun straightLegsInactiveAtZeroAndOnStraightLegs() {
        assertTrue(!BodyWarp.isActive(BodyState(legsStraight = 0f)))
        assertTrue(BodyWarp.isActive(BodyState(legsStraight = 1f)))
        assertNull(build(BodyState(legsStraight = 0f), bowed()))
        // Knees already on the line: nothing to straighten.
        assertNull(build(BodyState(legsStraight = 1f, protect = false)))
    }

    @Test fun straightLegsPullKneesTowardTheLine() {
        val f = build(BodyState(legsStraight = 1f, protect = false), bowed())!!
        // Each knee samples from further out, so the leg appears moved in; the other leg mirrors it.
        assertTrue(ox(f, 0.58f, 0.75f) > 0f)
        assertTrue(ox(f, 0.42f, 0.75f) < 0f)
        // Hips, ankles and the far background stay put.
        assertEquals(0f, ox(f, 0.55f, 0.55f), 2e-4f)
        assertEquals(0f, ox(f, 0.55f, 0.95f), 2e-4f)
        assertEquals(0f, ox(f, 0.1f, 0.75f), 0f)
        // Weaker at a lower slider.
        assertTrue(ox(build(BodyState(legsStraight = 0.5f, protect = false), bowed()), 0.58f, 0.75f) < ox(f, 0.58f, 0.75f))
    }

    @Test fun straightLegsKeepTheMapMonotonic() {
        checkNoFold("straight", build(BodyState(legsStraight = 1f, protect = false), bowed())!!, 0.75f, 0.58f)
        // A strongly bent leg (knee far out) is capped, not folded.
        val bent = Pose(pose.points.copyOf().also { it[Pose.LEFT_KNEE * 3] += 0.2f })
        val f = build(BodyState(legsStraight = 1f, protect = false), bent)!!
        checkNoFold("bent", f, 0.75f, 0.7f)
        assertTrue(f.all { it.isFinite() && abs(it) <= WarpField.MAX_OFFSET })
    }
}
