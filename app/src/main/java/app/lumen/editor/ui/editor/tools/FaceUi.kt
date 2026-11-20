package app.lumen.editor.ui.editor.tools

import androidx.annotation.StringRes
import app.lumen.editor.R
import app.lumen.editor.engine.Geometry
import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.CropState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.Stroke
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

// Pure helpers behind the face panel and overlay, kept free of Compose so they run in plain JVM tests.

/** Auto beauty (03 §3.1): values for every slider from one level 0..1; keeps index, sets auto = level. */
internal fun autoBeauty(e: FaceEdit, level: Float): FaceEdit {
    // NaN would reach the shader through every slider, so it counts as "off".
    val l = if (level.isNaN()) 0f else level.coerceIn(0f, 1f)
    return FaceEdit(
        index = e.index,
        auto = l,
        smooth = 0.6f * l,
        even = 0.35f * l,
        eyeBright = 0.35f * l,
        darkCircles = 0.5f * l,
        teeth = 0.3f * l,
        slim = 0.25f * l,
        eyeSize = 0.2f * l,
        // Hairline is a manual reshape, not part of the auto beauty look.
        hairline = e.hairline,
        // Lines are part of the look (light); texture is a manual taste, kept.
        smileLines = 0.3f * l,
        wrinkles = 0.2f * l,
        texture = e.texture,
        // Makeup has its own tool; the auto beauty slider must not wipe it.
        makeup = e.makeup,
    )
}

/** Copies every beauty value of [from] (not index, not makeup: that has its own apply-to-all) onto each edit. */
internal fun applyToAll(edits: List<FaceEdit>, from: FaceEdit): List<FaceEdit> =
    edits.map { from.copy(index = it.index, makeup = it.makeup) }

/** Replaces the edit with [index] (adds it if missing). */
internal fun withEdit(edits: List<FaceEdit>, index: Int, transform: (FaceEdit) -> FaceEdit): List<FaceEdit> {
    val at = edits.indexOfFirst { it.index == index }
    return if (at < 0) edits + transform(FaceEdit(index = index))
    else edits.mapIndexed { i, e -> if (i == at) transform(e) else e }
}

/** Index of the face whose bounds contain uv (u, v), smallest box first; null if none. */
internal fun faceAt(faces: List<Face>, u: Float, v: Float): Int? {
    var best: Int? = null
    var bestArea = Float.MAX_VALUE
    for ((i, f) in faces.withIndex()) {
        if (u < f.left || u > f.right || v < f.top || v > f.bottom) continue
        val area = (f.right - f.left) * (f.bottom - f.top)
        if (area < bestArea) {
            bestArea = area
            best = i
        }
    }
    return best
}

/** Where a cover layer goes: centre in OUTPUT uv, width as a fraction of the output width, width/height, and the emoji font scale. */
internal data class CoverPose(val cx: Float, val cy: Float, val widthFraction: Float, val aspect: Float, val emojiScale: Float)

/** Pose of a layer that covers [face] (source uv bounds) in the output image; ignores the fine rotation, which only tilts the box. */
internal fun coverPose(face: Face, srcW: Int, srcH: Int, crop: CropState): CoverPose {
    val (cx, cy) = Geometry.sourceToOutput((face.left + face.right) / 2f, (face.top + face.bottom) / 2f, srcW, srcH, crop)
    val bw = max(1f, (face.right - face.left) * srcW)
    val bh = max(1f, (face.bottom - face.top) * srcH)
    // A quarter turn swaps which source side runs along the output's horizontal.
    val odd = crop.quarterTurns % 2 != 0
    val w = if (odd) bh else bw
    val h = if (odd) bw else bh
    val canvas = Geometry.canvasSize(srcW, srcH, crop)
    val widthFraction = w / max(1e-3f, crop.width * canvas.width)
    val (outW, outH) = Geometry.outputSize(srcW, srcH, crop)
    val emoji = (widthFraction * outW * 0.95f / max(1, min(outW, outH))).coerceIn(0.02f, 0.5f)
    return CoverPose(cx, cy, widthFraction, w / h, emoji)
}

/**
 * One zig-zag brush stroke in SOURCE uv that blankets the face box with round dots (for the mosaic / blur brush).
 * Width is a fraction of the source short side (MosaicMask caps it at 0.3, so rows are added for big faces).
 */
internal fun coverStroke(face: Face, srcW: Int, srcH: Int): Stroke {
    val short = max(1, min(srcW, srcH)).toFloat()
    val bw = (face.right - face.left) * srcW
    val bh = (face.bottom - face.top) * srcH
    val widthPx = min(0.3f * short, max(0.002f * short, bh / 2f))
    val rx = widthPx / 2f / srcW
    val ry = widthPx / 2f / srcH
    val cx = (face.left + face.right) / 2f
    // A box narrower than one dot collapses to its centre line.
    val xa = if (face.left + rx <= face.right - rx) face.left + rx else cx
    val xb = if (face.left + rx <= face.right - rx) face.right - rx else cx
    val y0 = face.top + ry
    val y1 = face.bottom - ry
    val pts = ArrayList<Float>()
    if (bh <= widthPx || y1 <= y0) {
        // The box is no taller than one dot: a single centred row.
        val y = (face.top + face.bottom) / 2f
        pts += xa; pts += y
        pts += xb; pts += y
    } else {
        // Rows 0.8 dot apart so neighbouring rows overlap and no seam is left.
        val rows = ceil(((bh - widthPx) / (0.8f * widthPx)).toDouble()).toInt() + 1
        for (r in 0 until rows) {
            val y = y0 + (y1 - y0) * r / (rows - 1).coerceAtLeast(1)
            val (a, b) = if (r % 2 == 0) xa to xb else xb to xa
            pts += a; pts += y
            pts += b; pts += y
        }
    }
    return Stroke(brush = "solid", width = widthPx / short, points = pts)
}

/** A skin preset chip (03 §3.2): [id] is what [skinPreset] takes, [label] the name resource. */
internal class SkinPresetInfo(val id: String, @StringRes val label: Int)

internal val SKIN_PRESETS = listOf(
    SkinPresetInfo("dewy", R.string.ta_face_skin_dewy),
    SkinPresetInfo("milk", R.string.ta_face_skin_milk),
    SkinPresetInfo("glass", R.string.ta_face_skin_glass),
    SkinPresetInfo("satin", R.string.ta_face_skin_satin),
    SkinPresetInfo("freckles", R.string.ta_face_skin_freckles),
    SkinPresetInfo("tan", R.string.ta_face_skin_tan),
)

/**
 * Applies a skin preset: sets smooth / even / tone / texture (and the highlight or one freckle patch where the look
 * needs it); reshape, lips and other makeup, hairline and the line sliders stay. Unknown id = unchanged.
 */
internal fun skinPreset(e: FaceEdit, id: String): FaceEdit {
    fun glow(amount: Float, style: String) = e.makeup.copy(highlight = e.makeup.highlight.copy(style = style, amount = amount))
    return when (id) {
        // 水光肌: wet-looking skin, bright highlights.
        "dewy" -> e.copy(smooth = 0.45f, even = 0.3f, tone = 0.1f, texture = 0.2f, makeup = glow(1f, "full"))
        // 牛奶肌: fair and soft.
        "milk" -> e.copy(smooth = 0.55f, even = 0.45f, tone = 0.5f, texture = 0.15f)
        // 玻璃肌: very smooth and glossy.
        "glass" -> e.copy(smooth = 0.9f, even = 0.5f, tone = 0.15f, texture = 0f, makeup = glow(0.75f, "full"))
        // 缎光肌: soft sheen, some texture kept.
        "satin" -> e.copy(smooth = 0.35f, even = 0.25f, tone = 0.05f, texture = 0.3f, makeup = glow(0.35f, "cheek"))
        // 雀斑肌: light smoothing and one freckle patch (never a second one).
        "freckles" -> {
            val m = if (e.makeup.moles.any { it.kind == "freckles" }) e.makeup else addMole(e.makeup, "freckles")
            e.copy(smooth = 0.2f, even = 0f, tone = 0f, texture = 0.3f, makeup = m)
        }
        // 美黑肌: darker, warmer.
        "tan" -> e.copy(smooth = 0.25f, even = 0.2f, tone = -0.6f, texture = 0.2f)
        else -> e
    }
}

/** Clone and heal strokes need a source point; the concealer (03 §3.2 遮瑕笔) takes its colour from the surroundings. */
internal fun cloneNeedsSource(mode: String): Boolean = mode != "conceal"
