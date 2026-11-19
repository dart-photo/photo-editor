package app.lumen.editor.data

import app.lumen.editor.engine.ai.Mask
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Saves AI masks as files under [dir] so drafts can reference them by id.
 * File = 8-byte header (width, height as big-endian ints) + GZIP'd alpha. Anything unreadable loads as null.
 */
class MaskStore(private val dir: File) {
    fun save(mask: Mask): String {
        val id = UUID.randomUUID().toString()
        dir.mkdirs()
        val bytes = ByteArrayOutputStream(mask.alpha.size / 4 + 64)
        DataOutputStream(bytes).use { it.writeInt(mask.width); it.writeInt(mask.height) }
        GZIPOutputStream(bytes).use { it.write(mask.alpha) }
        // Temp + rename so a crash mid-write cannot leave a half mask behind a valid id.
        val tmp = File(dir, "$id.tmp")
        tmp.writeBytes(bytes.toByteArray())
        val target = File(dir, "$id$EXT")
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "cannot save mask" }
        }
        return id
    }

    fun load(id: String): Mask? {
        // Ids come from drafts; only accept our own UUIDs so a damaged draft cannot point outside [dir].
        if (!ID.matches(id)) return null
        val file = File(dir, "$id$EXT")
        return runCatching {
            FileInputStream(file).use { raw ->
                val head = DataInputStream(raw)
                val w = head.readInt()
                val h = head.readInt()
                if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE) return null
                val alpha = ByteArray(w * h)
                GZIPInputStream(raw).use { gz ->
                    DataInputStream(gz).readFully(alpha)
                    // Trailing bytes mean the header does not describe this payload.
                    if (gz.read() != -1) return null
                }
                Mask(w, h, alpha)
            }
        }.getOrNull()
    }

    fun delete(id: String) {
        if (!ID.matches(id)) return
        File(dir, "$id$EXT").delete()
    }

    private companion object {
        const val EXT = ".mask"
        const val MAX_SIDE = 8192
        val ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }
}
