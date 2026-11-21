package app.lumen.editor.data

import app.lumen.editor.model.CollageState
import app.lumen.editor.model.PosterTemplate
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** "Mẫu poster của tôi" (13 E1): the current poster with its typed texts, one JSON file each in app-private storage. */
class PosterTemplateStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        dir.mkdirs()
    }

    /** Saved templates, oldest first; unreadable files or ones without a photo cell are skipped. */
    fun list(): List<PosterTemplate> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
            .sortedWith(compareBy<File>({ it.lastModified() }, { it.name }))
            .mapNotNull { f -> runCatching { json.decodeFromString(PosterTemplate.serializer(), f.readText()) }.getOrNull() }
            .filter { it.cells.isNotEmpty() }

    /** Saves [from]'s poster with each typed caption (and its colour / size / outline) baked in; null outside poster mode. */
    fun save(name: String, from: CollageState): PosterTemplate? {
        val base = from.poster ?: return null
        val texts = base.texts.mapIndexed { i, t ->
            val c = from.posterCaptions.getOrNull(i) ?: return@mapIndexed t
            t.copy(key = "", text = c.text, color = c.color ?: t.color, size = t.size * c.scale.coerceIn(0.4f, 1.6f), outline = c.outline ?: t.outline)
        }
        val id = "my_" + UUID.randomUUID().toString().take(8)
        val t = base.copy(id = id, name = name.trim().take(40), texts = texts)
        val target = File(dir, "$id.json")
        // Temp file then rename, so a crash never leaves a half-written file.
        val tmp = File(dir, "$id.json.tmp")
        tmp.writeText(json.encodeToString(PosterTemplate.serializer(), t))
        if (!tmp.renameTo(target)) { tmp.delete(); throw java.io.IOException("cannot write ${target.name}") }
        return t
    }

    fun delete(id: String) {
        // Only plain file names, so an id can never reach outside the directory.
        if (id.contains('/') || id.contains('\\') || id.contains("..")) return
        File(dir, "$id.json").delete()
    }
}
