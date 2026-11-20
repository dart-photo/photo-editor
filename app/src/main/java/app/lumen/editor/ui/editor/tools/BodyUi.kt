package app.lumen.editor.ui.editor.tools

import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import kotlin.math.max
import kotlin.math.min

private const val MIN_BAND = 0.05f

/**
 * Crop with the stretch band set for "legs" (mid-hip down to the ankles) or "height" (mid-shoulder down to the ankles).
 * The band is in OUTPUT space, so the landmarks go through sourceToOutput with the stretch off (the band is defined on
 * the unstretched output); it is clamped to 0..1 and at least [MIN_BAND] tall. stretchAmount = 0.5 × [amount].
 */
fun bodyStretch(crop: CropState, pose: Pose, kind: String, amount: Float, srcW: Int, srcH: Int): CropState {
    val a = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
    val flat = crop.copy(stretchAmount = 0f)
    fun outY(i: Int) = Geometry.sourceToOutput(pose.x(i), pose.y(i), srcW, srcH, flat).second
    val top = if (kind == "legs") (outY(Pose.LEFT_HIP) + outY(Pose.RIGHT_HIP)) / 2f
    else (outY(Pose.LEFT_SHOULDER) + outY(Pose.RIGHT_SHOULDER)) / 2f
    // A guessed (low-visibility) ankle must not set the band end; fall back to both when neither is trusted.
    val ankles = listOf(Pose.LEFT_ANKLE, Pose.RIGHT_ANKLE)
    val seen = ankles.filter { pose.visibility(it) >= 0.5f }.ifEmpty { ankles }
    val bottom = seen.maxOf { outY(it) }
    var t = top.coerceIn(0f, 1f)
    var b = bottom.coerceIn(0f, 1f)
    b = min(1f, max(b, t + MIN_BAND))
    t = min(t, b - MIN_BAND)
    return crop.copy(stretchTop = t, stretchBottom = b, stretchAmount = 0.5f * a)
}

/** Sets Chân dài ("legs") or Cao lên ("height") and the crop band together; the other slider goes to 0 (one band). */
fun setBodyStretch(s: EditState, kind: String, amount: Float, srcW: Int, srcH: Int): EditState {
    val pose = Pose.of(s.body.pose) ?: return s
    val v = if (amount.isNaN()) 0f else amount.coerceIn(0f, 1f)
    val body = if (kind == "legs") s.body.copy(legsLong = v, height = 0f) else s.body.copy(legsLong = 0f, height = v)
    return s.copy(body = body, crop = bodyStretch(s.crop, pose, kind, v, srcW, srcH))
}
