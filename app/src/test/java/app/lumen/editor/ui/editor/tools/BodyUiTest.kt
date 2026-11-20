package app.lumen.editor.ui.editor.tools

import app.lumen.editor.engine.SynthPoses
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BodyUiTest {
    // Upright pose on a square photo: shoulders y 0.28, hips 0.55, ankles 0.95.
    private val pose = SynthPoses.pose()
    private val crop = CropState()

    @Test fun legsBandIsMidHipToAnkle() {
        val c = bodyStretch(crop, pose, "legs", 1f, 1000, 1000)
        assertEquals(0.55f, c.stretchTop, 1e-3f)
        assertEquals(0.95f, c.stretchBottom, 1e-3f)
        assertEquals(0.5f, c.stretchAmount, 1e-6f)
    }

    @Test fun amountZeroTurnsStretchOff() {
        assertEquals(0f, bodyStretch(crop, pose, "legs", 0f, 1000, 1000).stretchAmount, 0f)
    }

    @Test fun heightBandStartsAtTheShoulders() {
        val c = bodyStretch(crop, pose, "height", 0.4f, 1000, 1000)
        assertEquals(0.28f, c.stretchTop, 1e-3f)
        assertEquals(0.95f, c.stretchBottom, 1e-3f)
        assertEquals(0.2f, c.stretchAmount, 1e-6f)
    }

    @Test fun ankleOffImageClampsToBottom() {
        val low = SynthPoses.pose(cy = 0.9f)
        val c = bodyStretch(crop, low, "legs", 1f, 1000, 1000)
        assertEquals(1f, c.stretchBottom, 0f)
        assertTrue(c.stretchTop in 0f..0.95f)
        assertTrue(c.stretchBottom - c.stretchTop >= 0.05f - 1e-6f)
    }

    @Test fun bandKeepsMinimumGapWhenEverythingIsOffImage() {
        val gone = SynthPoses.pose(cy = 2f)
        val c = bodyStretch(crop, gone, "legs", 1f, 1000, 1000)
        assertEquals(1f, c.stretchBottom, 0f)
        assertEquals(0.95f, c.stretchTop, 1e-6f)
    }

    @Test fun existingStretchDoesNotShiftTheBand() {
        val c = bodyStretch(crop.copy(stretchTop = 0.1f, stretchBottom = 0.3f, stretchAmount = 1f), pose, "legs", 1f, 1000, 1000)
        assertEquals(0.55f, c.stretchTop, 1e-3f)
        assertEquals(0.95f, c.stretchBottom, 1e-3f)
    }

    @Test fun invisibleAnkleIsIgnored() {
        val p = pose.points.copyOf()
        p[Pose.LEFT_ANKLE * 3 + 1] = 0.7f
        p[Pose.LEFT_ANKLE * 3 + 2] = 0.1f
        // The guessed ankle is higher (0.7) here, so use it as the lower one to prove it is skipped.
        p[Pose.LEFT_ANKLE * 3 + 1] = 0.99f
        val c = bodyStretch(crop, Pose(p), "legs", 1f, 1000, 1000)
        assertEquals(0.95f, c.stretchBottom, 1e-3f)
    }

    @Test fun legsThenHeightLeavesLegsLongZero() {
        val s0 = EditState().copy(body = EditState().body.copy(pose = pose.points.toList()))
        val s1 = setBodyStretch(s0, "legs", 0.8f, 1000, 1000)
        assertEquals(0.8f, s1.body.legsLong, 0f)
        assertEquals(0f, s1.body.height, 0f)
        val s2 = setBodyStretch(s1, "height", 0.5f, 1000, 1000)
        assertEquals(0f, s2.body.legsLong, 0f)
        assertEquals(0.5f, s2.body.height, 0f)
        assertEquals(0.28f, s2.crop.stretchTop, 1e-3f)
        assertEquals(0.25f, s2.crop.stretchAmount, 1e-6f)
    }

    @Test fun zeroingTheActiveSliderTurnsTheStretchOff() {
        val s0 = EditState().copy(body = EditState().body.copy(pose = pose.points.toList()))
        val s1 = setBodyStretch(setBodyStretch(s0, "legs", 0.8f, 1000, 1000), "legs", 0f, 1000, 1000)
        assertEquals(0f, s1.crop.stretchAmount, 0f)
        assertEquals(0f, s1.body.legsLong, 0f)
    }

    @Test fun resetKeepsPoseAndTurnsStretchOff() {
        val s0 = EditState().copy(body = EditState().body.copy(pose = pose.points.toList(), slim = 0.5f, protect = false))
        val s1 = resetBody(setBodyStretch(s0, "legs", 1f, 1000, 1000))
        assertEquals(0f, s1.body.slim, 0f)
        assertEquals(0f, s1.body.legsLong, 0f)
        assertEquals(0f, s1.crop.stretchAmount, 0f)
        assertEquals(pose.points.toList(), s1.body.pose)
        assertEquals(false, s1.body.protect)
    }

    @Test fun noPoseLeavesStateUnchanged() {
        val s = EditState()
        assertSame(s, setBodyStretch(s, "legs", 1f, 1000, 1000))
        assertNull(Pose.of(s.body.pose))
    }
}
