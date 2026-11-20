package app.lumen.editor.engine.ai

/**
 * One detected face. [points] holds the 478 MediaPipe Face Landmarker points as (x, y) pairs in SOURCE uv (0..1);
 * the bounds are in source uv too. [tooSmall]: the face is under 64 px on its short side (03 §3.8), so edits are refused.
 */
class Face(
    val points: FloatArray,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val tooSmall: Boolean = false,
) {
    init {
        require(points.size == COUNT * 2) { "a face needs $COUNT points" }
    }

    fun x(i: Int) = points[i * 2]
    fun y(i: Int) = points[i * 2 + 1]

    companion object {
        const val COUNT = 478
    }
}
