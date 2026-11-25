package app.lumen.editor.camera

import app.lumen.editor.engine.ai.Pose
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseCoachTest {
    /** A standing person in output uv: [top] = nose height, [scale] = nose-to-ankle height share, [cx] = centre. */
    private fun person(cx: Float = 0.5f, nose: Float = 0.18f, scale: Float = 0.72f, shoulderTilt: Float = 0f, width: Float = 0.12f, legs: Float = 1.6f, feetVisible: Boolean = true): Pose {
        val p = FloatArray(Pose.COUNT * 3)
        fun put(i: Int, x: Float, y: Float, v: Float = 0.99f) { p[i * 3] = x; p[i * 3 + 1] = y; p[i * 3 + 2] = v }
        // Proportions along the body: nose 0, shoulders 0.16, hips 0.16 + torso, ankles = hips + legs × torso.
        val torso = scale / (0.16f + 1f + legs) // normalised so nose→ankle = scale
        val shoulders = nose + 0.16f * scale / (1.16f + legs) * 1f
        val hips = shoulders + torso
        val knees = hips + legs * torso * 0.5f
        val ankles = hips + legs * torso
        for (i in 0..10) put(i, cx, nose)
        put(Pose.LEFT_EAR, cx + 0.03f, nose); put(Pose.RIGHT_EAR, cx - 0.03f, nose)
        put(Pose.LEFT_SHOULDER, cx + width, shoulders - shoulderTilt); put(Pose.RIGHT_SHOULDER, cx - width, shoulders + shoulderTilt)
        put(Pose.LEFT_ELBOW, cx + width + 0.05f, shoulders + torso * 0.5f); put(Pose.RIGHT_ELBOW, cx - width - 0.05f, shoulders + torso * 0.5f)
        put(Pose.LEFT_WRIST, cx + width + 0.07f, hips); put(Pose.RIGHT_WRIST, cx - width - 0.07f, hips)
        put(Pose.LEFT_HIP, cx + width * 0.7f, hips); put(Pose.RIGHT_HIP, cx - width * 0.7f, hips)
        put(Pose.LEFT_KNEE, cx + width * 0.6f, knees); put(Pose.RIGHT_KNEE, cx - width * 0.6f, knees)
        val fv = if (feetVisible) 0.99f else 0.1f
        put(Pose.LEFT_ANKLE, cx + width * 0.5f, ankles, fv); put(Pose.RIGHT_ANKLE, cx - width * 0.5f, ankles, fv)
        for (i in 29..32) put(i, cx, ankles + 0.01f, fv)
        return Pose(p)
    }

    private fun tips(p: Pose?) = PoseCoach.advise(p).tips

    @Test fun nobodyAsksForAPerson() {
        assertEquals(listOf(PoseCoach.Tip.NoPerson), tips(null))
    }

    @Test fun aWellFramedFullBodyIsReady() {
        val a = PoseCoach.advise(person(cx = 0.5f, nose = 0.16f, scale = 0.74f, width = 0.07f, legs = 1.6f))
        assertTrue(a.tips.toString(), a.ready)
        assertEquals(PoseCoach.Shot.Full, a.shot)
    }

    @Test fun cutAtTheKneesIsFlagged() {
        // Feet out of frame and knees right at the bottom edge.
        val p = person(nose = 0.25f, scale = 0.94f, width = 0.07f, feetVisible = false)
        assertTrue(PoseCoach.Tip.CutAtKnees in tips(p))
    }

    @Test fun feetCutOffAndNoHeadroom() {
        assertTrue(PoseCoach.Tip.FeetCut in tips(person(nose = 0.2f, scale = 0.79f, width = 0.07f)))
        assertTrue(PoseCoach.Tip.NoHeadroom in tips(person(nose = 0.035f, scale = 0.7f, width = 0.07f)))
    }

    @Test fun tooSmallTooMuchHeadroomTiltAndFromAbove() {
        assertTrue(PoseCoach.Tip.TooSmall in tips(person(nose = 0.5f, scale = 0.25f, width = 0.03f)))
        assertTrue(PoseCoach.Tip.TooMuchHeadroom in tips(person(nose = 0.4f, scale = 0.56f, width = 0.07f)))
        assertTrue(PoseCoach.Tip.Tilted in tips(person(shoulderTilt = 0.03f, width = 0.07f)))
        // Short legs for the torso: the camera is too high.
        assertTrue(PoseCoach.Tip.LowerCamera in tips(person(nose = 0.16f, scale = 0.74f, width = 0.07f, legs = 1.05f)))
    }

    @Test fun offCentreAndSquareOnAreLowPriorityHints() {
        assertTrue(PoseCoach.Tip.OffCentre in tips(person(cx = 0.08f, width = 0.05f)))
        val square = PoseCoach.advise(person(width = 0.16f))
        assertTrue(PoseCoach.Tip.TurnBody in square.all)
        // At most two tips are shown, most important first.
        assertTrue(PoseCoach.advise(person(cx = 0.1f, nose = 0.02f, scale = 0.8f, shoulderTilt = 0.04f, width = 0.16f)).tips.size <= 2)
    }
}
