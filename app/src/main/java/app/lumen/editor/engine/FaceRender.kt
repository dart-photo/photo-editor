package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit

/**
 * What the face blocks of the develop shader read. Masks are RGBA8, [maskWidth] × [maskHeight], laid out like the SOURCE:
 * maskA = (skin × smooth, skin × even, skin × (tone/2 + 0.5), under-eye × darkCircles),
 * maskB = (eyes × eyeBright, teeth × teeth, skin, 0) — values already weighted by each face's own sliders.
 * [prims] = face warp primitives, [FaceWarp.STRIDE] floats each (see FaceWarp).
 */
class FaceRender(val maskWidth: Int, val maskHeight: Int, val maskA: ByteArray, val maskB: ByteArray, val prims: FloatArray)

/** Rasterises the per-face regions from landmarks and weights them by each face's sliders (Task 1). */
object FaceMasks {
    /** (maskA, maskB) as described on [FaceRender], each w × h × 4. Faces without an edit entry contribute nothing. */
    fun bake(faces: List<Face>, edits: List<FaceEdit>, w: Int, h: Int): Pair<ByteArray, ByteArray> =
        ByteArray(w * h * 4).also { a -> for (i in 0 until w * h) a[i * 4 + 2] = 128.toByte() } to ByteArray(w * h * 4)
}

/** Builds the reshape primitives from landmarks and each face's sliders (Task 2). */
object FaceWarp {
    /** Floats per primitive; layout documented in FaceWarp (Task 2). */
    const val STRIDE = 8
    const val MAX_PRIMS = 64

    /** [srcAspect] = source width / height. Empty when nothing is reshaped. */
    @Suppress("UNUSED_PARAMETER")
    fun primitives(faces: List<Face>, edits: List<FaceEdit>, srcAspect: Float): FloatArray = FloatArray(0)
}
