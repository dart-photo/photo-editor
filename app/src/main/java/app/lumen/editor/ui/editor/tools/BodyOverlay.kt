package app.lumen.editor.ui.editor.tools

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ai.Pose
import app.lumen.editor.model.EditState
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.editor.previewBox
import androidx.compose.ui.res.stringResource
import app.lumen.editor.R

/** Bones drawn between landmarks (shoulders, arms, torso, legs). */
private val BONES = listOf(
    Pose.LEFT_SHOULDER to Pose.RIGHT_SHOULDER, Pose.LEFT_HIP to Pose.RIGHT_HIP,
    Pose.LEFT_SHOULDER to Pose.LEFT_HIP, Pose.RIGHT_SHOULDER to Pose.RIGHT_HIP,
    Pose.LEFT_SHOULDER to Pose.LEFT_ELBOW, Pose.LEFT_ELBOW to Pose.LEFT_WRIST,
    Pose.RIGHT_SHOULDER to Pose.RIGHT_ELBOW, Pose.RIGHT_ELBOW to Pose.RIGHT_WRIST,
    Pose.LEFT_HIP to Pose.LEFT_KNEE, Pose.LEFT_KNEE to Pose.LEFT_ANKLE,
    Pose.RIGHT_HIP to Pose.RIGHT_KNEE, Pose.RIGHT_KNEE to Pose.RIGHT_ANKLE,
)
private val JOINTS = BONES.flatMap { listOf(it.first, it.second) }.distinct()

/** Detected skeleton drawn faintly over the photo; holding the photo shows the original via [onCompare]. */
@Composable
fun BodyOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, onCompare: (Boolean) -> Unit, modifier: Modifier) {
    val current by rememberUpdatedState(state)
    val holdDesc = stringResource(R.string.ta_hold_to_compare)
    val srcW = preview.width
    val srcH = preview.height
    // Draw the skeleton from the stored pose; an uncomputed / broken one draws nothing.
    val pose = Pose.of(state.body.pose)

    Canvas(
        modifier = modifier
            .semantics { contentDescription = holdDesc }
            .pointerInput(srcW, srcH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val box = previewBox(size.width.toFloat(), size.height.toFloat(), srcW, srcH, current.crop, false)
                    if (box.width <= 0f || box.height <= 0f) return@awaitEachGesture
                    val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    held.consume()
                    onCompare(true)
                    try {
                        do {
                            val event = awaitPointerEvent()
                        } while (event.changes.any { it.pressed })
                    } finally {
                        onCompare(false)
                    }
                }
            },
    ) {
        if (pose == null) return@Canvas
        val box = previewBox(size.width, size.height, srcW, srcH, state.crop, false)
        fun at(i: Int): Offset {
            val (ox, oy) = Geometry.sourceToOutput(pose.x(i), pose.y(i), srcW, srcH, state.crop)
            return Offset(box.left + ox * box.width, box.top + oy * box.height)
        }
        fun seen(i: Int) = pose.visibility(i) >= 0.5f
        clipRect(box.left, box.top, box.left + box.width, box.top + box.height) {
            val line = Color.White.copy(alpha = 0.5f)
            BONES.forEach { (a, b) ->
                if (seen(a) && seen(b)) {
                    // Black under the colour so the bones read on light and dark photos.
                    drawLine(Color.Black.copy(alpha = 0.3f), at(a), at(b), strokeWidth = 5f)
                    drawLine(line, at(a), at(b), strokeWidth = 2.5f)
                }
            }
            JOINTS.filter(::seen).forEach { drawCircle(Color.White.copy(alpha = 0.8f), 6f, at(it)) }
        }
    }
}
