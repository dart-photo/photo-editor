package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CurvesState
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.HslState
import app.lumen.editor.model.SplitTone
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings

/** Largest preset file accepted on import. */
const val MAX_IMPORT_BYTES = 256 * 1024

/**
 * A saved look: colour (adjustments, curves, HSL, split toning, filters), the effect, and optionally a face template
 * (beauty, reshape and makeup) applied to every face of the next photo. Geometry, layers and brushes are not part of it.
 */
@Serializable
data class Preset(
    val id: String,
    val name: String,
    val adjust: Adjustments,
    val curves: CurvesState,
    val hsl: HslState,
    val splitTone: SplitTone,
    val filter: FilterState,
    val effect: EffectState = EffectState(),
    /** Face retouch and makeup to give every detected face; null leaves faces as they are. */
    val face: FaceEdit? = null,
)

/** Presets and favourite look ids, as small JSON files in app-private storage. */
class PresetStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val favFile get() = File(dir, FAV_FILE)

    init {
        dir.mkdirs()
    }

    fun list(): List<Preset> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") && f.name != FAV_FILE }.orEmpty()
            .sortedBy { it.name }
            .mapNotNull { f -> runCatching { json.decodeFromString<Preset>(f.readText()) }.getOrNull() }

    fun save(name: String, from: EditState): Preset = saveWithFace(name, from, Presets.faceTemplate(from))

    /** The name a preset file carries, for an "add this preset?" question before importing; null if it is not one. */
    fun peekName(text: String): String? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        if (root["lumenPreset"] == null) null else root["name"]?.jsonPrimitive?.content?.trim()?.take(40)
    }.getOrNull()

    private fun saveWithFace(name: String, from: EditState, face: FaceEdit?): Preset {
        val clean = name.trim().ifEmpty { Strings.t(R.string.core_default_preset_name) }
        val safe = clean.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).ifEmpty { "preset" }
        val id = "$safe-${UUID.randomUUID().toString().take(6)}"
        val p = Preset(id, clean, from.adjust, from.curves, from.hsl, from.splitTone, from.filter, from.effect, face)
        writeAtomic(File(dir, "$id.json"), json.encodeToString(Preset.serializer(), p))
        return p
    }

    fun delete(id: String) {
        // Only plain file names, so an id can never reach outside the directory.
        if (id.contains('/') || id.contains('\\') || id.contains("..")) return
        File(dir, "$id.json").takeIf { it.name != FAV_FILE }?.delete()
    }

    fun apply(preset: Preset, to: EditState): EditState = Presets.apply(preset, to)

    /** Serialises the colour groups of a preset as a shareable file body. */
    fun exportJson(preset: Preset): String {
        val obj = buildJsonObject {
            put("lumenPreset", JsonPrimitive(FORMAT_VERSION))
            put("name", JsonPrimitive(preset.name))
            put("adjust", json.encodeToJsonElement(Adjustments.serializer(), preset.adjust))
            put("curves", json.encodeToJsonElement(CurvesState.serializer(), preset.curves))
            put("hsl", json.encodeToJsonElement(HslState.serializer(), preset.hsl))
            put("splitTone", json.encodeToJsonElement(SplitTone.serializer(), preset.splitTone))
            put("filter", json.encodeToJsonElement(FilterState.serializer(), preset.filter))
            put("effect", json.encodeToJsonElement(EffectState.serializer(), preset.effect))
            preset.face?.let { put("face", json.encodeToJsonElement(FaceEdit.serializer(), it)) }
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    /**
     * Parses a preset file and saves it under a new id; never throws.
     * [hasUserLut] tells which "user:*" filters exist on this device; others fall back to "none".
     */
    fun importJson(text: String, hasUserLut: (String) -> Boolean = { false }): Result<Preset> = runCatching {
        // Bound by bytes, not chars, so the limit matches what was read from the file.
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES) { Strings.t(R.string.core_preset_too_big) }
        require(text.isNotBlank()) { Strings.t(R.string.core_preset_empty) }
        val root = json.parseToJsonElement(text).jsonObject
        val version = root["lumenPreset"] ?: error(Strings.t(R.string.core_preset_not_preset))
        require(version.jsonPrimitive.int == FORMAT_VERSION) { Strings.t(R.string.core_preset_version) }
        var filter = root["filter"]?.let { json.decodeFromJsonElement(FilterState.serializer(), it) } ?: FilterState()
        if (filter.id.startsWith("user:") && !hasUserLut(filter.id)) filter = filter.copy(id = "none")
        val state = EditState(
            adjust = root["adjust"]?.let { json.decodeFromJsonElement(Adjustments.serializer(), it) } ?: Adjustments(),
            curves = root["curves"]?.let { json.decodeFromJsonElement(CurvesState.serializer(), it) } ?: CurvesState(),
            hsl = root["hsl"]?.let { json.decodeFromJsonElement(HslState.serializer(), it) } ?: HslState(),
            splitTone = root["splitTone"]?.let { json.decodeFromJsonElement(SplitTone.serializer(), it) } ?: SplitTone(),
            filter = filter,
            effect = root["effect"]?.let { json.decodeFromJsonElement(EffectState.serializer(), it) } ?: EffectState(),
        )
        val face = root["face"]?.let { json.decodeFromJsonElement(FaceEdit.serializer(), it) }
        val base = root["name"]?.jsonPrimitive?.content?.trim().orEmpty().take(40).ifEmpty { Strings.t(R.string.core_default_preset_name) }
        val taken = list().map { it.name }.toSet()
        var name = base
        var n = 2
        while (name in taken) name = "$base ($n)".also { n++ }
        saveWithFace(name, state, face?.copy(index = 0, makeup = face.makeup.copy(moles = emptyList())))
    }.recoverCatching { e ->
        // Normalise to a short reason; a bad cast or parse error is just "not valid".
        throw IllegalArgumentException(e.message?.takeIf { it.length < 80 } ?: Strings.t(R.string.core_preset_invalid))
    }

    fun favourites(): Set<String> =
        runCatching { json.decodeFromString(favSerializer, favFile.readText()) }.getOrDefault(emptySet())

    fun toggleFavourite(lookId: String): Set<String> {
        val cur = favourites()
        val next = if (lookId in cur) cur - lookId else cur + lookId
        writeAtomic(favFile, json.encodeToString(favSerializer, next))
        return next
    }

    // Temp file then rename, so a crash never leaves a half-written file.
    private fun writeAtomic(target: File, text: String) {
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw java.io.IOException("cannot write ${target.name}")
        }
    }

    companion object {
        private const val FORMAT_VERSION = 1
        private const val FAV_FILE = "favourites.json"
        private val favSerializer = SetSerializer(String.serializer())
    }
}
