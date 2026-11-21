package app.lumen.editor.data

import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings

/** A saved collage layout and style; [style] holds placeholder cells whose source is "". */
@Serializable
data class CollageTemplate(val id: String, val name: String, val count: Int, val style: CollageState)

/** User collage templates, one small JSON file each in app-private storage. */
class CollageTemplateStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        dir.mkdirs()
    }

    /** Templates for exactly [count] photos; unreadable or inconsistent files are skipped. */
    fun list(count: Int): List<CollageTemplate> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
            .sortedBy { it.name }
            .mapNotNull { f -> runCatching { json.decodeFromString<CollageTemplate>(f.readText()) }.getOrNull() }
            // A file whose count disagrees with its cells must never be applied.
            .filter { it.count == count && it.style.images.size == count }

    fun save(name: String, from: CollageState): CollageTemplate {
        val clean = name.trim().ifEmpty { Strings.t(R.string.core_default_collage_name) }.take(40)
        val safe = clean.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).ifEmpty { "collage" }
        val id = "$safe-${UUID.randomUUID().toString().take(6)}"
        // Photo paths are the user's; the template keeps only layout and per-slot pose.
        // Screenshot crops belong to those exact photos, so they are measured again after the template is applied.
        val style = from.copy(images = from.images.map { it.copy(source = "") }, shotCrops = emptyList())
        val t = CollageTemplate(id, clean, from.images.size, style)
        writeAtomic(File(dir, "$id.json"), json.encodeToString(CollageTemplate.serializer(), t))
        return t
    }

    fun delete(id: String) {
        // Only plain file names, so an id can never reach outside the directory.
        if (id.contains('/') || id.contains('\\') || id.contains("..")) return
        File(dir, "$id.json").delete()
    }

    /** Layout and style from [template], photos (source, in slot order) from [to]; [to] unchanged when counts differ. */
    fun apply(template: CollageTemplate, to: CollageState): CollageState {
        val n = to.images.size
        if (template.count != n || template.style.images.size != n) return to
        val images = to.images.mapIndexed { i, img ->
            val slot = template.style.images[i]
            // Template supplies placement; the photo keeps its own turn/flip.
            slot.copy(source = img.source, flipH = img.flipH, quarterTurns = img.quarterTurns)
        }
        return template.style.copy(images = images, blurSlot = template.style.blurSlot.coerceIn(0, (n - 1).coerceAtLeast(0)))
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
}
