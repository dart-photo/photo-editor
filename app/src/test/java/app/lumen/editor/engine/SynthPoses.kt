package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.Pose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A synthetic standing person facing the camera on a square source (uv), for body tests. The person's LEFT side is on the
 * image RIGHT. At scale 1, centred at (0.5, 0.55): nose (0, −0.40), ears ±0.03 at −0.40, mouth ±0.012 at −0.37,
 * shoulders ±0.08 at −0.27, elbows ±0.12 at −0.13, wrists ±0.13 at 0, hips ±0.05 at 0, knees ±0.05 at 0.2, ankles ±0.05
 * at 0.4 (x offsets: person-left positive). Every other landmark sits at the nose. All visibilities 1.
 * [angleDeg] turns the person about the centre (image coordinates, y down).
 */
object SynthPoses {
    private val SPOTS: Map<Int, Pair<Float, Float>> = mapOf(
        Pose.NOSE to (0f to -0.40f),
        Pose.LEFT_EAR to (0.03f to -0.40f), Pose.RIGHT_EAR to (-0.03f to -0.40f),
        Pose.MOUTH_LEFT to (0.012f to -0.37f), Pose.MOUTH_RIGHT to (-0.012f to -0.37f),
        Pose.LEFT_SHOULDER to (0.08f to -0.27f), Pose.RIGHT_SHOULDER to (-0.08f to -0.27f),
        Pose.LEFT_ELBOW to (0.12f to -0.13f), Pose.RIGHT_ELBOW to (-0.12f to -0.13f),
        Pose.LEFT_WRIST to (0.13f to 0f), Pose.RIGHT_WRIST to (-0.13f to 0f),
        Pose.LEFT_HIP to (0.05f to 0f), Pose.RIGHT_HIP to (-0.05f to 0f),
        Pose.LEFT_KNEE to (0.05f to 0.2f), Pose.RIGHT_KNEE to (-0.05f to 0.2f),
        Pose.LEFT_ANKLE to (0.05f to 0.4f), Pose.RIGHT_ANKLE to (-0.05f to 0.4f),
    )

    fun pose(cx: Float = 0.5f, cy: Float = 0.55f, scale: Float = 1f, angleDeg: Float = 0f): Pose {
        val a = angleDeg * PI.toFloat() / 180f
        val c = cos(a)
        val s = sin(a)
        val p = FloatArray(Pose.COUNT * 3)
        for (i in 0 until Pose.COUNT) {
            val (dx, dy) = SPOTS[i] ?: SPOTS.getValue(Pose.NOSE)
            val x = dx * scale
            val y = dy * scale
            p[i * 3] = cx + x * c - y * s
            p[i * 3 + 1] = cy + x * s + y * c
            p[i * 3 + 2] = 1f
        }
        return p.let(::Pose)
    }

    /** A w×h person mask: capsules along the limbs and torso, a disc for the head (radius ~0.05 × scale). */
    fun mask(pose: Pose, w: Int, h: Int, scale: Float = 1f): Mask {
        val a = ByteArray(w * h)
        fun capsule(i: Int, j: Int, r: Float) {
            val ax = pose.x(i); val ay = pose.y(i); val bx = pose.x(j); val by = pose.y(j)
            for (y in 0 until h) for (x in 0 until w) {
                val u = (x + 0.5f) / w; val v = (y + 0.5f) / h
                val dx = bx - ax; val dy = by - ay
                val l2 = dx * dx + dy * dy
                val t = if (l2 > 0f) (((u - ax) * dx + (v - ay) * dy) / l2).coerceIn(0f, 1f) else 0f
                val ex = u - ax - t * dx; val ey = v - ay - t * dy
                if (sqrt(ex * ex + ey * ey) <= r) a[y * w + x] = 255.toByte()
            }
        }
        val r = 0.035f * scale
        capsule(Pose.LEFT_SHOULDER, Pose.RIGHT_SHOULDER, r)
        capsule(Pose.LEFT_HIP, Pose.RIGHT_HIP, r)
        capsule(Pose.LEFT_SHOULDER, Pose.LEFT_HIP, 2 * r)
        capsule(Pose.RIGHT_SHOULDER, Pose.RIGHT_HIP, 2 * r)
        for ((i, j) in listOf(
            Pose.LEFT_SHOULDER to Pose.LEFT_ELBOW, Pose.LEFT_ELBOW to Pose.LEFT_WRIST,
            Pose.RIGHT_SHOULDER to Pose.RIGHT_ELBOW, Pose.RIGHT_ELBOW to Pose.RIGHT_WRIST,
            Pose.LEFT_HIP to Pose.LEFT_KNEE, Pose.LEFT_KNEE to Pose.LEFT_ANKLE,
            Pose.RIGHT_HIP to Pose.RIGHT_KNEE, Pose.RIGHT_KNEE to Pose.RIGHT_ANKLE,
        )) capsule(i, j, r)
        capsule(Pose.NOSE, Pose.NOSE, 0.05f * scale)
        capsule(Pose.NOSE, Pose.MOUTH_LEFT, 0.03f * scale)
        return Mask(w, h, a)
    }
}
