package app.lumen.editor.engine.ai

/**
 * One detected body: 33 MediaPipe pose landmarks as (u, v, visibility) triples, u/v in SOURCE uv, visibility 0..1.
 * Landmark ids follow MediaPipe Pose: "left"/"right" are the PERSON's sides.
 */
class Pose(val points: FloatArray) {
    init {
        require(points.size == COUNT * 3) { "a pose needs $COUNT points" }
    }

    fun x(i: Int) = points[i * 3]
    fun y(i: Int) = points[i * 3 + 1]
    fun visibility(i: Int) = points[i * 3 + 2]

    companion object {
        const val COUNT = 33
        const val NOSE = 0
        const val LEFT_EAR = 7
        const val RIGHT_EAR = 8
        const val MOUTH_LEFT = 9
        const val MOUTH_RIGHT = 10
        const val LEFT_SHOULDER = 11
        const val RIGHT_SHOULDER = 12
        const val LEFT_ELBOW = 13
        const val RIGHT_ELBOW = 14
        const val LEFT_WRIST = 15
        const val RIGHT_WRIST = 16
        const val LEFT_HIP = 23
        const val RIGHT_HIP = 24
        const val LEFT_KNEE = 25
        const val RIGHT_KNEE = 26
        const val LEFT_ANKLE = 27
        const val RIGHT_ANKLE = 28

        /** From the state's flat list; null when it is not exactly 33 triples or holds a non-finite value. */
        fun of(list: List<Float>): Pose? =
            if (list.size == COUNT * 3 && list.all { it.isFinite() }) Pose(list.toFloatArray()) else null
    }
}
