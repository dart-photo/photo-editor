package app.lumen.editor.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionCoachTest {
    @Test fun autoClassifiesPortraitWhenFacePresent() {
        val signals = CompositionCoach.SceneSignals(
            faceBoxes = listOf(CompositionCoach.NormRect(0.35f, 0.22f, 0.65f, 0.48f)),
            skyFraction = 0.5f,
            horizonY = 0.4f,
        )
        assertEquals(CompositionCoach.Scene.Portrait, CompositionCoach.classifyScene(CompositionCoach.Mode.Auto, signals))
    }

    @Test fun autoClassifiesLandscapeWhenSkyAndHorizonPresent() {
        val signals = CompositionCoach.SceneSignals(skyFraction = 0.35f, horizonY = 0.34f)
        assertEquals(CompositionCoach.Scene.Landscape, CompositionCoach.classifyScene(CompositionCoach.Mode.Auto, signals))
    }

    @Test fun autoFallsBackToSubject() {
        val signals = CompositionCoach.SceneSignals(skyFraction = 0.05f, horizonY = null)
        assertEquals(CompositionCoach.Scene.Subject, CompositionCoach.classifyScene(CompositionCoach.Mode.Auto, signals))
    }

    @Test fun rollFromGravityReadsZeroWhenLevelInPortraitOrLandscape() {
        assertEquals(0f, CompositionCoach.rollFromGravity(0f, 9.8f), 0.1f)
        assertEquals(0f, CompositionCoach.rollFromGravity(9.8f, 0f), 0.1f)
        assertEquals(0f, CompositionCoach.rollFromGravity(-9.8f, 0f), 0.1f)
        assertTrue(CompositionCoach.rollFromGravity(2f, 9.6f) > 5f)
    }

    @Test fun landscapeReadyWhenHorizonAlignedAndLevel() {
        val signals = CompositionCoach.SceneSignals(
            skyFraction = 0.33f,
            horizonY = 1f / 3f,
            rollDeg = 0.4f,
        )
        val advice = CompositionCoach.analyze(CompositionCoach.Mode.Landscape, signals)
        assertTrue(advice.isLevel)
        assertTrue(advice.ready)
        assertTrue(advice.score >= CompositionCoach.READY_SCORE)
    }

    @Test fun portraitWarnsWhenTiltedOrNoPerson() {
        val empty = CompositionCoach.analyze(CompositionCoach.Mode.Portrait, CompositionCoach.SceneSignals())
        assertFalse(empty.ready)
        assertTrue(CompositionCoach.Tip.NoPerson in empty.tips)

        val tilted = CompositionCoach.analyze(
            CompositionCoach.Mode.Portrait,
            CompositionCoach.SceneSignals(
                faceBoxes = listOf(CompositionCoach.NormRect(0.35f, 0.20f, 0.65f, 0.46f)),
                eyeY = 0.33f,
                rollDeg = 9f,
            ),
        )
        assertFalse(tilted.isLevel)
        assertFalse(tilted.ready)
        assertTrue(CompositionCoach.Tip.LevelCamera in tilted.tips)
    }

    @Test fun gridAnchorScorerProducesBoundedTargetBox() {
        val w = 12
        val h = 12
        val grid = FloatArray(w * h)
        // Place a compact salient subject at upper-left rule-of-thirds power point (4, 4).
        for (y in 3..5) for (x in 3..5) grid[y * w + x] = 0.9f
        val res = CompositionCoach.GridAnchorScorer.evaluate(grid, w, h)
        assertNotNull(res.subjectBox)
        assertNotNull(res.recommendedBox)
        val r = res.recommendedBox!!
        assertTrue(r.left in 0f..1f && r.right in 0f..1f && r.top in 0f..1f && r.bottom in 0f..1f)
        assertTrue(res.score in 50..100)
    }

    @Test fun targetDotAlignsWhenHorizonHitsThird() {
        val aligned = CompositionCoach.analyze(
            CompositionCoach.Mode.Landscape,
            CompositionCoach.SceneSignals(skyFraction = 0.35f, horizonY = 1f / 3f, rollDeg = 0f),
        )
        assertNotNull(aligned.targetDot)
        assertTrue(aligned.targetDot!!.aligned)

        val off = CompositionCoach.analyze(
            CompositionCoach.Mode.Landscape,
            CompositionCoach.SceneSignals(skyFraction = 0.55f, horizonY = 0.55f, rollDeg = 0f),
        )
        assertNotNull(off.targetDot)
        assertFalse(off.targetDot!!.aligned)
    }

    @Test fun masterAiSuggestsMatchingLookForEachScene() {
        assertEquals(
            CompositionCoach.MasterTag.Night,
            CompositionCoach.suggestLook(CompositionCoach.Scene.Subject, CompositionCoach.SceneSignals(avgLuma = 0.15f))?.tag,
        )
        assertEquals(
            CompositionCoach.MasterTag.Portrait,
            CompositionCoach.suggestLook(CompositionCoach.Scene.Portrait, CompositionCoach.SceneSignals(avgLuma = 0.5f))?.tag,
        )
        assertEquals(
            CompositionCoach.MasterTag.Sunset,
            CompositionCoach.suggestLook(CompositionCoach.Scene.Landscape, CompositionCoach.SceneSignals(warmSkyRatio = 0.25f))?.tag,
        )
        assertEquals(
            CompositionCoach.MasterTag.BlueSky,
            CompositionCoach.suggestLook(CompositionCoach.Scene.Landscape, CompositionCoach.SceneSignals(skyFraction = 0.35f))?.tag,
        )
        assertEquals(
            CompositionCoach.MasterTag.Greenery,
            CompositionCoach.suggestLook(CompositionCoach.Scene.Subject, CompositionCoach.SceneSignals(greenRatio = 0.35f))?.tag,
        )
        assertEquals(
            CompositionCoach.MasterTag.Food,
            CompositionCoach.suggestLook(CompositionCoach.Scene.Subject, CompositionCoach.SceneSignals(warmSubjectRatio = 0.4f))?.tag,
        )
    }
}
