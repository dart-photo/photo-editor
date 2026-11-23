package app.lumen.editor.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/**
 * The app's beat tracking must give what the reference Beat This! code gives (CPJKU, MIT): the log-mel front end
 * against torchaudio, and chunking + peak picking against the Python postprocessor, on data saved by convert.py.
 */
class BeatMathTest {
    private val ref = Json.parseToJsonElement(javaClass.classLoader!!.getResource("beat_reference.json")!!.readText()).jsonObject
    private fun floats(key: String) = ref.getValue(key).jsonArray.map { it.jsonPrimitive.float }.toFloatArray()

    @Test fun fftMatchesADirectDft() {
        val n = 16
        val re = FloatArray(n) { sin(2.0 * Math.PI * 3 * it / n).toFloat() + 0.5f * (it % 3) }
        val im = FloatArray(n)
        val r2 = re.copyOf(); val i2 = im.copyOf()
        BeatMath.fft(r2, i2)
        for (k in 0 until n) {
            var sr = 0.0; var si = 0.0
            for (t in 0 until n) { val a = -2.0 * Math.PI * k * t / n; sr += re[t] * Math.cos(a); si += re[t] * Math.sin(a) }
            assertEquals(sr.toFloat(), r2[k], 1e-3f); assertEquals(si.toFloat(), i2[k], 1e-3f)
        }
    }

    @Test fun logMelMatchesTorchaudio() {
        val wave = floats("wave")
        val mel = BeatMath.logMel(wave)
        val frames = ref.getValue("mel_frames").jsonPrimitive.int
        assertEquals(frames, mel.size / BeatMath.N_MELS)
        for ((row, values) in ref.getValue("mel_rows").jsonObject) {
            val r = row.toInt()
            values.jsonArray.forEachIndexed { b, v ->
                val want = v.jsonPrimitive.float
                val got = mel[r * BeatMath.N_MELS + b]
                assertTrue("frame $r bin $b: $got vs $want", abs(got - want) <= 2e-3f + 1e-3f * abs(want))
            }
        }
    }

    @Test fun chunksFollowTheReferenceSplit() {
        // 4000 frames, chunks of 1500 with 6-frame borders: starts -6, 1482, 2970 → last moved to end - (1500 - 6) = 2506.
        assertEquals(listOf(-6, 1482, 2506), BeatMath.chunkStarts(4000))
        assertEquals(listOf(-6), BeatMath.chunkStarts(1001))
    }

    @Test fun peaksGiveTheReferenceBeats() {
        val (beats, downs) = BeatMath.beats(floats("logits_beat"), floats("logits_downbeat"))
        val wantBeats = floats("beats")
        val wantDowns = floats("downbeats")
        assertEquals(wantBeats.size, beats.size)
        wantBeats.forEachIndexed { i, t -> assertEquals(t, beats[i], 1e-3f) }
        assertEquals(wantDowns.size, downs.size)
        wantDowns.forEachIndexed { i, t -> assertEquals(t, downs[i], 1e-3f) }
    }

    @Test fun adjacentPeaksMergeToTheirMean() {
        assertEquals(listOf(10f, 20.5f, 40f), BeatMath.dedupe(listOf(10, 20, 21, 40)))
        // Compared with the running mean, as the reference does: 4 and 5 merge (4.5), 6 is then 1.5 away.
        assertEquals(listOf(4.5f, 6f), BeatMath.dedupe(listOf(4, 5, 6)))
        assertTrue(BeatMath.dedupe(emptyList()).isEmpty())
    }

    @Test fun resamplingKeepsAToneAndTheLength() {
        val sr = 44100
        val src = FloatArray(sr) { sin(2.0 * Math.PI * 440 * it / sr).toFloat() }
        val out = BeatMath.resample(src, sr, BeatMath.SAMPLE_RATE)
        assertEquals(BeatMath.SAMPLE_RATE.toDouble(), out.size.toDouble(), 2.0)
        // Still a 440 Hz sine: zero crossings ≈ 880 per second.
        var zc = 0
        for (i in 1 until out.size) if ((out[i - 1] < 0f) != (out[i] < 0f)) zc++
        assertEquals(880.0, zc.toDouble(), 4.0)
        assertTrue(out.drop(100).dropLast(100).all { abs(it) <= 1.02f })
    }
}
