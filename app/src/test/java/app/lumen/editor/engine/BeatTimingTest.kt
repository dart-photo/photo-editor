package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BeatTimingTest {
    // 120 BPM: a beat every 0.5 s from 0.5 s, downbeat every 4 beats; 60 s of music.
    private val beats = FloatArray(119) { 0.5f + 0.5f * it }
    private val downs = beats.filterIndexed { i, _ -> i % 4 == 0 }.toFloatArray()

    private fun plan(count: Int, seconds: Float, style: BeatStyle = BeatStyle.Punch) =
        BeatTiming(count, beats, downs, musicSeconds = 60f, secondsPerPhoto = seconds, style = style, fps = 30)

    @Test fun cutsLandOnBeatsWithTheNearestBeatCount() {
        // 2.1 s per photo at 0.5 s per beat → 4 beats per photo (2 s).
        val p = plan(5, 2.1f)
        assertEquals(4, p.beatsPerPhoto)
        // The first photo starts at 0, the next ones on every 4th beat.
        assertEquals(listOf(0f, 2.5f, 4.5f, 6.5f, 8.5f), p.cuts.toList())
        // The show ends on the beat after the last photo's 4 beats.
        assertEquals(10.5f, p.seconds, 1e-4f)
        assertEquals((10.5f * 30).toInt(), p.frameCount)
    }

    @Test fun photoChangesExactlyOnTheCutFrame() {
        val p = plan(3, 1f)
        assertEquals(2, p.beatsPerPhoto)
        val cut = (p.cuts[1] * 30).toInt()
        assertEquals(0, p.frameAt(cut - 1).layer.index)
        assertEquals(1, p.frameAt(cut + 1).layer.index)
    }

    @Test fun punchZoomsOnTheBeatAndSettles() {
        val p = plan(3, 1f, BeatStyle.Punch)
        val onBeat = p.frameAt((p.cuts[1] * 30).toInt() + 1)
        val later = p.frameAt((p.cuts[1] * 30).toInt() + 12)
        assertTrue(onBeat.layer.scale > 1.04f)
        assertTrue(later.layer.scale < onBeat.layer.scale)
        assertEquals(0f, onBeat.fx.rgbSplit, 1e-6f)
    }

    @Test fun shakeAndGlitchAndFlashUseTheirOwnChannels() {
        val shake = plan(3, 1f, BeatStyle.Shake).frameAt(16)
        assertTrue(kotlin.math.abs(shake.layer.panX) + kotlin.math.abs(shake.layer.panY) > 0.003f)
        val glitch = plan(3, 1f, BeatStyle.Glitch).frameAt(16)
        assertTrue(glitch.fx.rgbSplit > 0.003f)
        val cut = (plan(3, 1f, BeatStyle.Flash).cuts[1] * 30).toInt()
        assertTrue(plan(3, 1f, BeatStyle.Flash).frameAt(cut + 1).fx.flash > 0.3f)
        // Plain cuts: nothing moves.
        val plain = plan(3, 1f, BeatStyle.Cuts).frameAt(16)
        assertEquals(1f, plain.layer.scale, 1e-6f); assertEquals(0f, plain.fx.flash, 1e-6f)
    }

    @Test fun theSameInputGivesTheSameFrames() {
        val a = plan(4, 1f, BeatStyle.Mix)
        val b = plan(4, 1f, BeatStyle.Mix)
        for (f in 0 until a.frameCount step 7) assertEquals(a.frameAt(f), b.frameAt(f))
    }

    @Test fun shortMusicFallsBackToOneBeatAndThenToTheBeatPeriod() {
        // 10 photos at 4 s need 80 beats; with only 12 beats it drops to 1 beat each (the first photo also holds the intro).
        val few = BeatTiming(10, FloatArray(12) { 0.5f + 0.5f * it }, FloatArray(0), 6.5f, 4f, BeatStyle.Punch, 30)
        assertEquals(1, few.beatsPerPhoto)
        assertEquals(10, few.cuts.size)
        for (i in 2 until few.cuts.size) assertEquals(0.5f, few.cuts[i] - few.cuts[i - 1], 1e-4f)
        // 20 photos need 20 beats: past the music's 12 beats the beat period continues.
        val longer = BeatTiming(20, FloatArray(12) { 0.5f + 0.5f * it }, FloatArray(0), 6.5f, 0.5f, BeatStyle.Punch, 30)
        assertEquals(20, longer.cuts.size)
        assertEquals(0.5f, longer.cuts[19] - longer.cuts[18], 1e-4f)
    }

    @Test fun noBeatsMeansEvenTiming() {
        val even = BeatTiming(4, FloatArray(0), FloatArray(0), 30f, 2f, BeatStyle.Punch, 30)
        assertEquals(listOf(0f, 2f, 4f, 6f), even.cuts.toList())
        assertEquals(8f, even.seconds, 1e-4f)
    }

    @Test fun aTargetLengthSpreadsThePhotosOverThatManyBeats() {
        // 15 s at 120 BPM: the show ends on the beat nearest 15 s (beat 29, at 15.0 s); 4 photos share those 29 beats,
        // cutting on beats 7, 15 and 22 (rounded).
        val p = BeatTiming(4, beats, downs, 60f, 0f, BeatStyle.Punch, 30, totalSeconds = 15f)
        assertEquals(listOf(0f, beats[7], beats[15], beats[22]), p.cuts.toList())
        assertEquals(15f, p.seconds, 1e-4f)
        // Every cut is on a beat.
        for (c in p.cuts.drop(1)) assertTrue(beats.any { kotlin.math.abs(it - c) < 1e-4f })
    }

    @Test fun moreTargetBeatsThanPhotosNeverGivesTwoPhotosOneBeat() {
        // 20 photos in 5 s at 120 BPM: only 10 beats, so each photo still gets one beat.
        val p = BeatTiming(20, beats, downs, 60f, 0f, BeatStyle.Cuts, 30, totalSeconds = 5f)
        for (i in 2 until p.cuts.size) assertEquals(0.5f, p.cuts[i] - p.cuts[i - 1], 1e-4f)
    }

    @Test fun targetLengthWithoutBeatsIsEven() {
        val even = BeatTiming(4, FloatArray(0), FloatArray(0), 30f, 0f, BeatStyle.Punch, 30, totalSeconds = 12f)
        assertEquals(listOf(0f, 3f, 6f, 9f), even.cuts.toList())
        assertEquals(12f, even.seconds, 1e-4f)
    }
}
