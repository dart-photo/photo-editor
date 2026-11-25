package app.lumen.editor.data

import app.lumen.editor.engine.AutoEnhance
import app.lumen.editor.engine.BeautyLook
import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FilterState
import kotlin.math.max
import kotlin.math.min

/** Pure preset logic shared by the editor, batch editing and tests. */
object Presets {
    const val BUILTIN_PREFIX = "builtin:"
    const val AUTO_ID = "auto"

    /** True when [e] changes nothing on the face (beauty, reshape, lines and makeup all off). */
    fun isNeutral(e: FaceEdit): Boolean = BeautyLook.isNeutral(e) && e.makeup.isEmpty()

    /**
     * The face part of a preset saved from [state]: the first edited face, without its moles (they belong to that person).
     * Null when no face was edited, so applying the preset leaves faces alone.
     */
    fun faceTemplate(state: EditState): FaceEdit? =
        state.face.edits.firstOrNull { !isNeutral(it) }?.let { it.copy(index = 0, makeup = it.makeup.copy(moles = emptyList())) }

    /**
     * [state] with [p] applied: colour, filter and effect are replaced; the face template goes to every detected face
     * (index kept). Geometry, layers, brushes, cutout, hair and body are untouched.
     */
    fun apply(p: Preset, state: EditState): EditState {
        val colour = state.copy(
            adjust = p.adjust, curves = p.curves, hsl = p.hsl, splitTone = p.splitTone, filter = p.filter, effect = p.effect,
        )
        val face = p.face ?: return colour
        if (colour.face.dataId == null) return colour
        return colour.copy(face = colour.face.copy(edits = colour.face.edits.map { face.copy(index = it.index) }))
    }

    private val json = kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }

    /** Every top-level fractional number of [o] times [k], except the keys in [keep]; whole numbers and nested objects stay. */
    private fun scaleNumbers(o: kotlinx.serialization.json.JsonObject, k: Float, keep: Set<String>) =
        kotlinx.serialization.json.JsonObject(o.mapValues { (key, v) ->
            val prim = v as? kotlinx.serialization.json.JsonPrimitive
            // Whole numbers (levels like denoise, indices) are settings, not strengths.
            val isFloat = prim != null && !prim.isString && ('.' in prim.content || 'E' in prim.content || 'e' in prim.content)
            val num = if (isFloat && key !in keep) prim!!.content.toFloatOrNull() else null
            if (num == null) v else kotlinx.serialization.json.JsonPrimitive(num * k + 0f)
        })

    /**
     * [p] at [strength] 0..1 (the camera's preset slider): every change it makes scaled toward "no change": adjustments,
     * curve points toward the diagonal, HSL, split-toning amounts (not hues), filter and effect strengths (not the
     * effect's own setting) and the face part's sliders.
     */
    fun scaled(p: Preset, strength: Float): Preset {
        val k = if (strength.isNaN()) 1f else strength.coerceIn(0f, 1f)
        if (k == 1f) return p
        fun curve(c: List<app.lumen.editor.model.CurvePoint>) = c.map { it.copy(y = it.x + (it.y - it.x) * k) }
        val adjust = json.decodeFromJsonElement(Adjustments.serializer(), scaleNumbers(json.encodeToJsonElement(Adjustments.serializer(), p.adjust) as kotlinx.serialization.json.JsonObject, k, emptySet()))
        val face = p.face?.let { f ->
            json.decodeFromJsonElement(FaceEdit.serializer(), scaleNumbers(json.encodeToJsonElement(FaceEdit.serializer(), f) as kotlinx.serialization.json.JsonObject, k, setOf("index")))
        }
        return p.copy(
            adjust = adjust,
            curves = p.curves.copy(master = curve(p.curves.master), red = curve(p.curves.red), green = curve(p.curves.green), blue = curve(p.curves.blue)),
            hsl = p.hsl.copy(hue = p.hsl.hue.map { it * k }, saturation = p.hsl.saturation.map { it * k }, luminance = p.hsl.luminance.map { it * k }),
            splitTone = p.splitTone.copy(shadowAmount = p.splitTone.shadowAmount * k, highlightAmount = p.splitTone.highlightAmount * k, midAmount = p.splitTone.midAmount * k, balance = p.splitTone.balance * k),
            filter = p.filter.copy(intensity = p.filter.intensity * k, stack = p.filter.stack.map { it.copy(intensity = it.intensity * k) }),
            effect = p.effect.copy(intensity = p.effect.intensity * k),
            face = face,
        )
    }

    /** Simple photo statistics used to suggest a preset (computed on a small copy). */
    data class PhotoStats(val luma: Float, val saturation: Float, val natureShare: Float)

    fun stats(argb: IntArray, w: Int, h: Int): PhotoStats {
        val n = min(argb.size, w * h)
        if (n <= 0) return PhotoStats(0.5f, 0f, 0f)
        var luma = 0.0
        var sat = 0.0
        var nature = 0
        for (i in 0 until n) {
            val c = argb[i]
            val r = (c shr 16 and 255) / 255f
            val g = (c shr 8 and 255) / 255f
            val b = (c and 255) / 255f
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            luma += 0.2126 * r + 0.7152 * g + 0.0722 * b
            val s = if (mx > 0f) (mx - mn) / mx else 0f
            sat += s
            // Greenery and sky: saturated pixels where green or blue leads.
            if (s > 0.25f && (g >= r && g >= b || b > r && b >= g)) nature++
        }
        return PhotoStats((luma / n).toFloat(), (sat / n).toFloat(), nature.toFloat() / n)
    }

    /** The built-in preset that fits a photo: portraits, dark photos, landscapes, everything else. */
    fun suggest(stats: PhotoStats, hasFaces: Boolean): Preset {
        val id = when {
            hasFaces && stats.luma < 0.35f -> "bright_skin"
            hasFaces -> "natural_portrait"
            stats.luma < 0.28f -> "night"
            stats.natureShare > 0.3f -> "landscape"
            else -> "clear"
        }
        return BuiltinPresets.byId(BUILTIN_PREFIX + id)!!
    }

    /** "Tự động": the suggested preset with its light and colour balance measured on this photo (AutoEnhance). */
    fun auto(argb: IntArray, w: Int, h: Int, hasFaces: Boolean): Preset {
        val base = suggest(stats(argb, w, h), hasFaces)
        val measured = AutoEnhance.analyze(argb, w, h)
        return base.copy(id = AUTO_ID, adjust = AutoEnhance.merge(base.adjust, measured).let { a ->
            // Keep the preset's own character on top of the measured correction.
            a.copy(exposure = (a.exposure + base.adjust.exposure).coerceIn(-1f, 1f), vibrance = (a.vibrance + base.adjust.vibrance).coerceIn(-1f, 1f))
        })
    }
}

/** Presets that ship with the app ("Có sẵn"); names come from string resources by id (ui PresetPanel). */
object BuiltinPresets {
    private fun p(id: String, adjust: Adjustments, filter: String = "none", filterAmount: Float = 1f, face: FaceEdit? = null) =
        Preset(Presets.BUILTIN_PREFIX + id, id, adjust, app.lumen.editor.model.CurvesState(), app.lumen.editor.model.HslState(),
            app.lumen.editor.model.SplitTone(), FilterState(filter, filterAmount), face = face)

    val ALL: List<Preset> = listOf(
        p("natural_portrait",
            Adjustments(exposure = 0.05f, highlights = -0.15f, shadows = 0.1f, vibrance = 0.1f, clarity = -0.05f),
            "warm", 0.3f,
            FaceEdit(smooth = 0.35f, even = 0.25f, eyeBright = 0.2f, darkCircles = 0.3f, teeth = 0.2f, texture = 0.3f)),
        p("bright_skin",
            Adjustments(exposure = 0.12f, brightness = 0.08f, highlights = -0.1f, shadows = 0.15f, temperature = -0.05f, tint = 0.05f, vibrance = 0.05f),
            face = FaceEdit(smooth = 0.45f, even = 0.4f, tone = 0.4f, eyeBright = 0.25f, darkCircles = 0.4f, teeth = 0.3f, slim = 0.15f, eyeSize = 0.1f, texture = 0.25f)),
        p("clear",
            Adjustments(exposure = 0.05f, contrast = 0.1f, clarity = 0.15f, dehaze = 0.1f, vibrance = 0.25f, temperature = -0.08f),
            "cool", 0.3f),
        p("landscape",
            Adjustments(highlights = -0.2f, shadows = 0.2f, vibrance = 0.35f, saturation = 0.1f, clarity = 0.25f, dehaze = 0.2f, sharpen = 0.2f),
            "vivid", 0.6f),
        p("night",
            Adjustments(exposure = 0.2f, highlights = -0.25f, shadows = 0.35f, blacks = -0.05f, temperature = -0.1f, clarity = 0.1f, grain = 0.1f),
            "cool", 0.2f),
        p("film",
            Adjustments(contrast = -0.1f, saturation = -0.1f, temperature = 0.1f, fade = 0.25f, grain = 0.25f),
            "film", 0.8f,
            FaceEdit(smooth = 0.2f, even = 0.15f)),
        p("vintage",
            Adjustments(saturation = -0.15f, fade = 0.3f, grain = 0.3f, vignette = 0.3f),
            "vintage", 0.8f),
        p("mono",
            Adjustments(contrast = 0.2f, clarity = 0.15f, grain = 0.15f, vignette = 0.2f),
            "noir", 0.8f),
    )

    fun byId(id: String): Preset? = ALL.firstOrNull { it.id == id }
}
