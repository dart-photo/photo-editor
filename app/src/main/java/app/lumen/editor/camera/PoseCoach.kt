package app.lumen.editor.camera

import app.lumen.editor.engine.ai.Pose
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Framing tips from the live body pose (camera "Gợi ý dáng"): the 33 MediaPipe points in OUTPUT uv (after the ratio
 * crop) give where the person is, how big, where the frame cuts them and how the camera is held. Classic photo rules:
 * headroom, never cut at a joint (knees, ankles, waist), camera level, shoot full bodies from waist height, eyes near
 * the upper third, a three-quarter turn. Pure; the camera shows the first [MAX_SHOWN] tips.
 */
object PoseCoach {
    const val MAX_SHOWN = 2

    /** In priority order; [blocking] tips keep the frame from being "ready", the others are hints. */
    enum class Tip(val blocking: Boolean = true) {
        NoPerson, TooSmall, NoHeadroom, CutAtKnees, FeetCut, CutAtWaist, TooMuchHeadroom, LowerCamera, Tilted(false),
        EyesLow(false), OffCentre(false), TurnBody(false),
    }

    enum class Shot { Full, Half, Close }

    class Advice(val all: List<Tip>, val shot: Shot?) {
        val tips: List<Tip> get() = all.take(MAX_SHOWN)
        val ready: Boolean get() = all.none { it.blocking }
    }

    private const val SEEN = 0.5f

    fun advise(p: Pose?): Advice {
        if (p == null) return Advice(listOf(Tip.NoPerson), null)
        fun seen(i: Int) = p.visibility(i) >= SEEN
        fun inFrame(i: Int) = seen(i) && p.y(i) in -0.02f..1.0f && p.x(i) in -0.02f..1.02f
        val shY = (p.y(Pose.LEFT_SHOULDER) + p.y(Pose.RIGHT_SHOULDER)) / 2f
        val shX = (p.x(Pose.LEFT_SHOULDER) + p.x(Pose.RIGHT_SHOULDER)) / 2f
        val hipY = (p.y(Pose.LEFT_HIP) + p.y(Pose.RIGHT_HIP)) / 2f
        val hipX = (p.x(Pose.LEFT_HIP) + p.x(Pose.RIGHT_HIP)) / 2f
        val torso = hypot(hipX - shX, hipY - shY).coerceAtLeast(1e-3f)
        // The top of the head sits about half a torso above the nose.
        val headTop = p.y(Pose.NOSE) - 0.45f * torso
        val anklesIn = inFrame(Pose.LEFT_ANKLE) && inFrame(Pose.RIGHT_ANKLE)
        val hipsIn = inFrame(Pose.LEFT_HIP) || inFrame(Pose.RIGHT_HIP)
        val shot = when { anklesIn -> Shot.Full; hipsIn -> Shot.Half; else -> Shot.Close }
        val feet = (29..32).filter { seen(it) }.maxOfOrNull { p.y(it) } ?: maxOf(p.y(Pose.LEFT_ANKLE), p.y(Pose.RIGHT_ANKLE))
        val bottom = if (anklesIn) feet else (listOf(Pose.LEFT_KNEE, Pose.RIGHT_KNEE, Pose.LEFT_HIP, Pose.RIGHT_HIP).filter { seen(it) }.maxOfOrNull { p.y(it) } ?: hipY).coerceAtMost(1f)
        val out = ArrayList<Tip>()

        if (bottom - headTop < 0.35f) out += Tip.TooSmall
        if (headTop < 0.03f) out += Tip.NoHeadroom
        val kneeY = listOf(Pose.LEFT_KNEE, Pose.RIGHT_KNEE).filter { seen(it) }.maxOfOrNull { p.y(it) }
        if (!anklesIn && kneeY != null && kneeY in 0.82f..1.02f) out += Tip.CutAtKnees
        if (anklesIn && feet > 0.96f) out += Tip.FeetCut
        if (!anklesIn && kneeY == null && hipY in 0.9f..1.03f) out += Tip.CutAtWaist
        if (shot == Shot.Full && headTop > 0.25f) out += Tip.TooMuchHeadroom
        val sx = p.x(Pose.LEFT_SHOULDER) - p.x(Pose.RIGHT_SHOULDER)
        val sy = p.y(Pose.LEFT_SHOULDER) - p.y(Pose.RIGHT_SHOULDER)
        val tilt = Math.toDegrees(atan2(abs(sy).toDouble(), abs(sx).toDouble()))
        if (abs(sx) > 0.02f && tilt > 9.0) out += Tip.Tilted
        if (shot == Shot.Full) {
            val ankY = (p.y(Pose.LEFT_ANKLE) + p.y(Pose.RIGHT_ANKLE)) / 2f
            // Legs look short next to the torso when the camera looks down on a standing person.
            if ((ankY - hipY) / torso < 1.3f) out += Tip.LowerCamera
        }
        if (shot != Shot.Full) {
            val eyes = minOf(p.y(2), p.y(5))
            if (eyes > 0.45f) out += Tip.EyesLow
        }
        val cx = (shX + hipX) / 2f
        if (cx < 0.15f || cx > 0.85f) out += Tip.OffCentre
        if (hypot(sx, sy) / torso > 0.95f) out += Tip.TurnBody
        return Advice(out.sortedBy { it.ordinal }, shot)
    }
}
