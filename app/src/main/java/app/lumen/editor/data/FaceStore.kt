package app.lumen.editor.data

import app.lumen.editor.engine.ai.Face
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Detected faces saved under [dir] so a draft keeps the same faces (and face indices) across sessions.
 * File = 4-byte header (face count) + GZIP'd faces: bounds (4 floats), tooSmall (1 byte), 956 point floats each.
 * Anything unreadable loads as null.
 */
class FaceStore(private val dir: File) {
    /** Saves [faces] (may be empty) and returns a new id. */
    fun save(faces: List<Face>): String {
        val id = UUID.randomUUID().toString()
        dir.mkdirs()
        val bytes = ByteArrayOutputStream(faces.size * Face.COUNT * 8 + 64)
        DataOutputStream(bytes).use { it.writeInt(faces.size) }
        GZIPOutputStream(bytes).use { gz ->
            val out = DataOutputStream(gz)
            for (f in faces) {
                out.writeFloat(f.left); out.writeFloat(f.top); out.writeFloat(f.right); out.writeFloat(f.bottom)
                out.writeBoolean(f.tooSmall)
                for (v in f.points) out.writeFloat(v)
            }
            out.flush()
        }
        // Temp + rename so a crash mid-write cannot leave a half file behind a valid id.
        val tmp = File(dir, "$id.tmp")
        tmp.writeBytes(bytes.toByteArray())
        val target = File(dir, "$id$EXT")
        if (!tmp.renameTo(target)) {
            target.delete()
            check(tmp.renameTo(target)) { "cannot save faces" }
        }
        return id
    }

    /** Null for an unknown id or an unreadable file. */
    fun load(id: String): List<Face>? {
        // Ids come from drafts; only accept our own UUIDs so a damaged draft cannot point outside [dir].
        if (!ID.matches(id)) return null
        val file = File(dir, "$id$EXT")
        return runCatching {
            FileInputStream(file).use { raw ->
                val n = DataInputStream(raw).readInt()
                if (n < 0 || n > MAX_FACES) return null
                GZIPInputStream(raw).use { gz ->
                    val input = DataInputStream(gz)
                    val faces = ArrayList<Face>(n)
                    repeat(n) {
                        val l = input.readFloat(); val t = input.readFloat(); val r = input.readFloat(); val b = input.readFloat()
                        val small = input.readBoolean()
                        val pts = FloatArray(Face.COUNT * 2) { input.readFloat() }
                        faces.add(Face(pts, l, t, r, b, small))
                    }
                    // Trailing bytes mean the header does not describe this payload.
                    if (gz.read() != -1) return null
                    faces
                }
            }
        }.getOrNull()
    }

    fun delete(id: String) {
        if (!ID.matches(id)) return
        File(dir, "$id$EXT").delete()
    }

    private companion object {
        const val EXT = ".face"
        const val MAX_FACES = 64
        val ID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }
}
