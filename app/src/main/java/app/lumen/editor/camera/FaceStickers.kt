package app.lumen.editor.camera

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** One picture of a face sticker, placed on an [anchor] of the face; [width], [dx], [dy] are in face widths (dy < 0 = up). */
@Serializable
data class StickerPart(val file: String, val anchor: String, val width: Float, val dx: Float = 0f, val dy: Float = 0f)

/** A face sticker of the downloadable pack: names by language, a thumbnail and its parts. */
@Serializable
data class FaceSticker(val id: String, val name: Map<String, String> = emptyMap(), val thumb: String, val parts: List<StickerPart>) {
    fun displayName(language: String): String = name[language] ?: name["vi"] ?: name.values.firstOrNull() ?: id
}

@Serializable
data class StickerManifest(val version: Int = 1, val stickers: List<FaceSticker>) {
    /** Every picture the manifest names (parts and thumbnails). */
    fun files(): Set<String> = stickers.flatMap { s -> s.parts.map { it.file } + s.thumb }.toSet()
}

/** Where a part goes on the photo: centre in uv, [width] as a fraction of the photo width, [rotation] in degrees (clockwise). */
data class StickerPlacement(val cx: Float, val cy: Float, val width: Float, val rotation: Float)

/**
 * Face stickers (camera "Sticker"): the pack's manifest (stickers.json) and the placement of each part from the 478
 * MediaPipe landmarks. Scale comes from the face width (landmarks 234 – 454), the turn from the line between the outer
 * eye corners (33 – 263), so a sticker follows the head. Pure maths, shared by the live overlay and the captured draft.
 */
object FaceStickers {
    const val MANIFEST = "stickers.json"

    /** Anchor name → landmarks whose mean is the anchor point. */
    val ANCHORS: Map<String, IntArray> = mapOf(
        "forehead" to intArrayOf(10),
        "eyes" to intArrayOf(33, 263),
        "nose" to intArrayOf(1),
        "mouth" to intArrayOf(13, 14),
        "chin" to intArrayOf(152),
        "cheek_left" to intArrayOf(50),
        "cheek_right" to intArrayOf(280),
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** The manifest, with parts on unknown anchors dropped; null when the text is not a manifest. */
    fun parse(text: String): StickerManifest? = runCatching {
        val m = json.decodeFromString(StickerManifest.serializer(), text)
        m.copy(stickers = m.stickers.map { s -> s.copy(parts = s.parts.filter { it.anchor in ANCHORS && it.width > 0f }) })
    }.getOrNull()

    /** [part] on the face whose landmarks are [points] (uv pairs) in a [w] × [h] px photo. */
    fun place(part: StickerPart, points: FloatArray, w: Int, h: Int): StickerPlacement {
        fun px(i: Int) = points[i * 2] * w
        fun py(i: Int) = points[i * 2 + 1] * h
        val faceW = hypot(px(454) - px(234), py(454) - py(234)).coerceAtLeast(1f)
        val angle = atan2(py(263) - py(33), px(263) - px(33))
        val idx = ANCHORS.getValue(part.anchor)
        val ax = idx.map { px(it) }.average().toFloat()
        val ay = idx.map { py(it) }.average().toFloat()
        // Offset in the face's own frame (x along the eye line, y down the face), turned with the head.
        val ox = part.dx * faceW
        val oy = part.dy * faceW
        val c = cos(angle)
        val s = sin(angle)
        val cx = ax + ox * c - oy * s
        val cy = ay + ox * s + oy * c
        return StickerPlacement(cx / w, cy / h, part.width * faceW / w, Math.toDegrees(angle.toDouble()).toFloat())
    }

    /**
     * [sticker] on every face ([faces] = landmark arrays in source uv of a [srcW] × [srcH] photo) as picture layers of a
     * draft with [crop]: positions in output space, mirrored with the crop's flip; [source] gives each picture's path.
     */
    fun layers(
        sticker: FaceSticker,
        faces: List<FloatArray>,
        srcW: Int,
        srcH: Int,
        crop: app.lumen.editor.model.CropState,
        source: (String) -> String,
        newId: () -> String,
    ): List<app.lumen.editor.model.ImageLayer> {
        val (outW, _) = app.lumen.editor.engine.Geometry.outputSize(srcW, srcH, crop)
        return faces.flatMap { pts ->
            sticker.parts.map { part ->
                val p = place(part, pts, srcW, srcH)
                val (ox, oy) = app.lumen.editor.engine.Geometry.sourceToOutput(p.cx, p.cy, srcW, srcH, crop)
                app.lumen.editor.model.ImageLayer(
                    id = newId(),
                    source = source(part.file),
                    flipH = crop.flipH,
                    cx = ox,
                    cy = oy,
                    scale = p.width * srcW / outW.coerceAtLeast(1),
                    rotation = if (crop.flipH) -p.rotation else p.rotation,
                )
            }
        }
    }
}
