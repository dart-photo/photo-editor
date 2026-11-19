package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CurvesState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.HslState
import app.lumen.editor.model.SplitTone
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** A saved colour recipe: everything except geometry, local edits and layers. */
@Serializable
data class Preset(
    val id: String,
    val name: String,
    val adjust: Adjustments,
    val curves: CurvesState,
    val hsl: HslState,
    val splitTone: SplitTone,
    val filter: FilterState,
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

    fun save(name: String, from: EditState): Preset {
        val clean = name.trim().ifEmpty { "Công thức" }
        val safe = clean.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).ifEmpty { "preset" }
        val id = "$safe-${UUID.randomUUID().toString().take(6)}"
        val p = Preset(id, clean, from.adjust, from.curves, from.hsl, from.splitTone, from.filter)
        writeAtomic(File(dir, "$id.json"), json.encodeToString(Preset.serializer(), p))
        return p
    }

    fun delete(id: String) {
        // Only plain file names, so an id can never reach outside the directory.
        if (id.contains('/') || id.contains('\\') || id.contains("..")) return
        File(dir, "$id.json").takeIf { it.name != FAV_FILE }?.delete()
    }

    fun apply(preset: Preset, to: EditState): EditState = to.copy(
        adjust = preset.adjust, curves = preset.curves, hsl = preset.hsl,
        splitTone = preset.splitTone, filter = preset.filter,
    )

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

    private companion object {
        const val FAV_FILE = "favourites.json"
        val favSerializer = SetSerializer(String.serializer())
    }
}
