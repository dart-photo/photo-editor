package app.lumen.editor.engine.ai

import kotlin.math.roundToInt

/** Pure helpers behind [PoseDetector]: landmark arrays to a [Pose], model confidence to a [Mask]. */
object PoseMath {
    private const val MIN_TORSO_VISIBILITY = 0.3f
    private val TORSO = intArrayOf(Pose.LEFT_SHOULDER, Pose.RIGHT_SHOULDER, Pose.LEFT_HIP, Pose.RIGHT_HIP)

    /** A pose from parallel x / y / visibility arrays; null when short, non-finite, or no torso point is visible. */
    fun fromLandmarks(xs: FloatArray, ys: FloatArray, vis: FloatArray): Pose? {
        if (xs.size < Pose.COUNT || ys.size < Pose.COUNT || vis.size < Pose.COUNT) return null
        // Shoulders and hips anchor every body term; without one the skeleton frame is a guess.
        if (TORSO.none { vis[it] >= MIN_TORSO_VISIBILITY }) return null
        val pts = FloatArray(Pose.COUNT * 3)
        for (i in 0 until Pose.COUNT) {
            if (!xs[i].isFinite() || !ys[i].isFinite()) return null
            pts[i * 3] = xs[i]
            pts[i * 3 + 1] = ys[i]
            pts[i * 3 + 2] = if (vis[i].isFinite()) vis[i].coerceIn(0f, 1f) else 0f
        }
        return Pose(pts)
    }

    /** Person confidence (0..1, row-major [w] × [h]) as a mask, area-averaged to a long side ≤ [maxSide]; NaN counts as 0. */
    fun maskFrom(conf: FloatArray, w: Int, h: Int, maxSide: Int): Mask {
        // Clean first: one NaN would otherwise poison the whole averaged cell.
        val clean = FloatArray(w * h) { val v = conf[it]; if (v.isNaN()) 0f else v.coerceIn(0f, 1f) }
        val (small, gw, gh) = HairMath.downscale(clean, w, h, maxSide)
        return Mask(gw, gh, ByteArray(gw * gh) { (small[it].coerceIn(0f, 1f) * 255f).roundToInt().toByte() })
    }
}
