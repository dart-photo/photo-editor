package app.lumen.editor.data

import app.lumen.editor.model.Watermark
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Saved watermarks (13 D5): one JSON list plus logo PNGs in one folder, like StickerLibrary. Call off the main thread. */
class WatermarkStore(val dir: File) {
    init {
        dir.mkdirs()
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file = File(dir, FILE)

    // Random suffix, not a timestamp: two saves in the same millisecond must not collide.
    fun newLogoFile(): File = File(dir, "logo-${UUID.randomUUID()}.png")

    /** Newest first; an unreadable file reads as no watermarks rather than crashing the panel. */
    @Synchronized
    fun list(): List<Watermark> =
        if (!file.exists()) emptyList() else runCatching { json.decodeFromString<List<Watermark>>(file.readText()) }.getOrDefault(emptyList())

    /** Adds or replaces [w] (by id) at the front; a watermark with neither text nor logo is ignored. */
    @Synchronized
    fun save(w: Watermark) {
        if (w.text.isBlank() && w.logo == null) return
        write(listOf(w) + list().filter { it.id != w.id })
    }

    @Synchronized
    fun delete(id: String) {
        val all = list()
        all.firstOrNull { it.id == id }?.let { logoFile(it)?.delete() }
        write(all.filter { it.id != id })
    }

    /** The logo file of [w] when it exists inside this folder; names that would leave the folder are refused. */
    fun logoFile(w: Watermark): File? {
        val name = w.logo ?: return null
        val f = File(dir, name)
        return f.takeIf { it.parentFile?.canonicalPath == dir.canonicalPath && it.isFile }
    }

    private fun write(all: List<Watermark>) {
        // Write then rename so a crash mid-write never leaves half a file.
        val tmp = File(dir, "$FILE.tmp")
        tmp.writeText(json.encodeToString(all))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    companion object {
        const val DIR = "watermarks"
        const val FILE = "watermarks.json"
    }
}
