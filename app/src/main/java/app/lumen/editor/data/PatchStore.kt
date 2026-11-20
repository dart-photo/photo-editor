package app.lumen.editor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.util.UUID

/** Object-removal patches as PNG files under [dir], one per removal; ids are our own UUIDs. */
class PatchStore(private val dir: File) {
    fun save(bitmap: Bitmap): String {
        val id = UUID.randomUUID().toString()
        dir.mkdirs()
        val tmp = File(dir, "$id.tmp")
        tmp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "cannot save patch" } }
        val target = File(dir, "$id.png")
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        return id
    }

    /** Null for an unknown id or an unreadable file. */
    fun load(id: String): Bitmap? {
        if (!ID.matches(id)) return null
        val file = File(dir, "$id.png")
        if (!file.isFile) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private companion object {
        val ID = Regex("[0-9a-fA-F-]{36}")
    }
}
