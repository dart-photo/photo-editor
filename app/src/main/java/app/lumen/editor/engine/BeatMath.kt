package app.lumen.editor.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Beat tracking around the Beat This! model (CPJKU, MIT; small0, ONNX): the same log-mel front end as its
 * torchaudio preprocessing, the same chunking (1500 frames, 6-frame borders, earlier chunks win), and its "minimal"
 * postprocessing (local maxima within ±70 ms with logit > 0, adjacent peaks merged, downbeats moved onto beats).
 * Pure maths so it is checked against the reference Python output.
 */
object BeatMath {
    const val SAMPLE_RATE = 22050
    const val N_FFT = 1024
    const val HOP = 441
    const val N_MELS = 128
    const val FPS = 50
    const val CHUNK = 1500
    const val BORDER = 6
    private const val F_MIN = 30.0
    private const val F_MAX = 11000.0
    private const val LOG_MULT = 1000f

    /** In-place radix-2 FFT; [re].size must be a power of two. */
    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = (re[a] - xr).toFloat(); im[b] = (im[a] - xi).toFloat()
                    re[a] = (re[a] + xr).toFloat(); im[a] = (im[a] + xi).toFloat()
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    private fun hzToMel(f: Double): Double {
        val fsp = 200.0 / 3.0
        return if (f < 1000.0) f / fsp else 15.0 + ln(f / 1000.0) / (ln(6.4) / 27.0)
    }

    private fun melToHz(m: Double): Double {
        val fsp = 200.0 / 3.0
        return if (m < 15.0) m * fsp else 1000.0 * exp((ln(6.4) / 27.0) * (m - 15.0))
    }

    /** Slaney mel filterbank as torchaudio builds it (no area normalisation): [bin][mel]. */
    private val filters: Array<FloatArray> by lazy {
        val nFreqs = N_FFT / 2 + 1
        val allFreqs = DoubleArray(nFreqs) { it * (SAMPLE_RATE / 2).toDouble() / (nFreqs - 1) }
        val mMin = hzToMel(F_MIN); val mMax = hzToMel(F_MAX)
        val fPts = DoubleArray(N_MELS + 2) { melToHz(mMin + (mMax - mMin) * it / (N_MELS + 1)) }
        Array(nFreqs) { b ->
            FloatArray(N_MELS) { m ->
                val down = (allFreqs[b] - fPts[m]) / (fPts[m + 1] - fPts[m])
                val up = (fPts[m + 2] - allFreqs[b]) / (fPts[m + 2] - fPts[m + 1])
                max(0.0, min(down, up)).toFloat()
            }
        }
    }

    private val window: FloatArray by lazy { FloatArray(N_FFT) { (0.5 - 0.5 * cos(2.0 * PI * it / N_FFT)).toFloat() } }

    /** Log-mel spectrogram of mono [wave] at 22.05 kHz: frames × 128, row-major (frame, mel). */
    fun logMel(wave: FloatArray): FloatArray {
        val pad = N_FFT / 2
        val n = wave.size
        val frames = 1 + n / HOP
        val out = FloatArray(frames * N_MELS)
        val re = FloatArray(N_FFT); val im = FloatArray(N_FFT)
        val mag = FloatArray(N_FFT / 2 + 1)
        val scale = 1f / sqrt(N_FFT.toFloat())
        val fb = filters
        // Reflect padding as torch.stft(center = true).
        fun sample(i: Int): Float {
            var k = i - pad
            if (n == 1) return wave[0]
            while (k < 0 || k >= n) { k = if (k < 0) -k else 2 * (n - 1) - k }
            return wave[k]
        }
        for (f in 0 until frames) {
            val s = f * HOP
            for (i in 0 until N_FFT) { re[i] = sample(s + i) * window[i]; im[i] = 0f }
            fft(re, im)
            for (b in mag.indices) mag[b] = sqrt(re[b] * re[b] + im[b] * im[b]) * scale
            val row = f * N_MELS
            for (b in mag.indices) {
                val v = mag[b]
                if (v == 0f) continue
                val w = fb[b]
                for (m in 0 until N_MELS) if (w[m] != 0f) out[row + m] += w[m] * v
            }
            for (m in 0 until N_MELS) out[row + m] = ln(1f + LOG_MULT * out[row + m])
        }
        return out
    }

    /**
     * Mono [src] at [from] Hz resampled to [to] Hz (Hann-windowed sinc, low-passed when going down). The kernel is read
     * from a table (it depends only on the distance to the output point), so a 3-minute song takes well under a second.
     */
    fun resample(src: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || src.isEmpty()) return src.copyOf()
        val ratio = to.toDouble() / from
        val outN = (src.size * ratio).toInt()
        val cutoff = min(1.0, ratio)
        val radius = KERNEL_HALF / cutoff
        val res = KERNEL_RES
        val table = FloatArray((radius * res).toInt() + 2) { i ->
            val d = i.toDouble() / res
            val x = d * cutoff
            val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
            (sinc * (0.5 + 0.5 * cos(PI * d / radius))).toFloat()
        }
        val last = table.size - 1
        return FloatArray(outN) { i ->
            val t = i / ratio
            var acc = 0f; var wsum = 0f
            val lo = max(0, kotlin.math.ceil(t - radius).toInt()); val hi = min(src.size - 1, (t + radius).toInt())
            for (k in lo..hi) {
                val idx = (kotlin.math.abs(k - t) * res).toInt()
                if (idx > last) continue
                val w = table[idx]
                acc += src[k] * w; wsum += w
            }
            if (wsum > 0f) acc / wsum else 0f
        }
    }

    private const val KERNEL_HALF = 16
    private const val KERNEL_RES = 512

    /** Start frames of the model chunks for a piece of [frames] frames (may be negative: zero-padded at the start). */
    fun chunkStarts(frames: Int): List<Int> {
        val step = CHUNK - 2 * BORDER
        val starts = ArrayList<Int>()
        var s = -BORDER
        while (s < frames - BORDER) { starts += s; s += step }
        if (frames > step && starts.isNotEmpty()) starts[starts.lastIndex] = frames - (CHUNK - BORDER)
        return starts
    }

    /** The chunk at [start] of [mel] (frames × 128) with the reference zero padding; returns (data, frame count). */
    fun chunk(mel: FloatArray, frames: Int, start: Int): Pair<FloatArray, Int> {
        val from = max(start, 0)
        val to = min(start + CHUNK, frames)
        val left = max(0, -start)
        val right = max(0, min(BORDER, start + CHUNK - frames))
        val len = left + (to - from) + right
        val out = FloatArray(len * N_MELS)
        System.arraycopy(mel, from * N_MELS, out, left * N_MELS, (to - from) * N_MELS)
        return out to len
    }

    /** Chunk predictions put back over the piece, borders dropped, earlier chunks winning where they overlap. */
    fun aggregate(frames: Int, starts: List<Int>, preds: List<FloatArray>): FloatArray {
        val out = FloatArray(frames) { -1000f }
        for (c in starts.indices.reversed()) {
            val start = starts[c]
            val p = preds[c]
            val dst0 = start + BORDER
            val dst1 = min(start + CHUNK - BORDER, frames)
            for (d in max(dst0, 0) until dst1) {
                val s = BORDER + (d - dst0)
                if (s in 0 until p.size - BORDER) out[d] = p[s]
            }
        }
        return out
    }

    /** Groups of peak frames not more than one frame apart become their mean (deduplicate_peaks, width 1). */
    fun dedupe(peaks: List<Int>): List<Float> {
        if (peaks.isEmpty()) return emptyList()
        val out = ArrayList<Float>()
        var p = peaks[0].toDouble(); var c = 1
        for (i in 1 until peaks.size) {
            val p2 = peaks[i]
            if (p2 - p <= 1.0) { c++; p += (p2 - p) / c } else { out += p.toFloat(); p = p2.toDouble(); c = 1 }
        }
        out += p.toFloat()
        return out
    }

    private fun peaks(logits: FloatArray): List<Int> = logits.indices.filter { i ->
        val v = logits[i]
        if (v <= 0f) return@filter false
        var m = v
        for (k in max(0, i - 3)..min(logits.size - 1, i + 3)) m = max(m, logits[k])
        v == m
    }

    /** Beat and downbeat times in seconds from the per-frame logits (minimal postprocessing). */
    fun beats(beatLogits: FloatArray, downbeatLogits: FloatArray): Pair<FloatArray, FloatArray> {
        val beats = dedupe(peaks(beatLogits)).map { it / FPS }.toFloatArray()
        val downs = dedupe(peaks(downbeatLogits)).map { it / FPS }
        if (beats.isEmpty()) return beats to downs.toFloatArray()
        val moved = downs.map { d -> beats.minBy { kotlin.math.abs(it - d) } }.toSortedSet().toFloatArray()
        return beats to moved
    }
}
