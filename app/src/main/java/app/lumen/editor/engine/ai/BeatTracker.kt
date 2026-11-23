package app.lumen.editor.engine.ai

import app.lumen.editor.engine.BeatMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Beats and downbeats of a song with Beat This! small0 (CPJKU, MIT; ModelPacks.BEAT). The maths lives in [BeatMath]. */
object BeatTracker {
    const val MODEL = "beat_this_small0_int8w.onnx"

    /** Beat and downbeat times (seconds) of mono [wave] at [sampleRate]; [onProgress] gets 0..1. */
    suspend fun track(runner: ModelRunner, wave: FloatArray, sampleRate: Int, onProgress: (Float) -> Unit = {}): Pair<FloatArray, FloatArray> {
        val (mel, frames) = withContext(Dispatchers.Default) {
            val w = BeatMath.resample(wave, sampleRate, BeatMath.SAMPLE_RATE)
            onProgress(0.15f)
            val m = BeatMath.logMel(w)
            m to m.size / BeatMath.N_MELS
        }
        onProgress(0.35f)
        val starts = BeatMath.chunkStarts(frames)
        val beat = ArrayList<FloatArray>()
        val down = ArrayList<FloatArray>()
        try {
            for ((i, s) in starts.withIndex()) {
                val (data, len) = BeatMath.chunk(mel, frames, s)
                val out = runner.runMany(MODEL, mapOf("spect" to (data to longArrayOf(1, len.toLong(), BeatMath.N_MELS.toLong()))), listOf("beat", "downbeat"))
                beat += out.getValue("beat")
                down += out.getValue("downbeat")
                onProgress(0.35f + 0.6f * (i + 1) / starts.size)
            }
        } finally {
            runner.unload(MODEL)
        }
        return withContext(Dispatchers.Default) {
            BeatMath.beats(BeatMath.aggregate(frames, starts, beat), BeatMath.aggregate(frames, starts, down))
        }
    }
}
