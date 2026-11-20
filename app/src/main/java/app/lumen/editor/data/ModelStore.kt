package app.lumen.editor.data

import android.content.res.AssetManager
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/** Result of importing one picked file. */
sealed interface ImportResult {
    /** Installed [files] of [pack] (the pack may still miss other files). */
    data class Installed(val pack: ModelPack, val files: List<String>) : ImportResult
    /** The file is not one of the known models (wrong download, damaged file). */
    data object Unknown : ImportResult
    data class Failed(val message: String) : ImportResult
}

/**
 * Where model files come from: bundled assets/models first, then imported files in [dir] (app-private). Import accepts any
 * known model file or a known pack zip, identified by SHA-256 only. Pure JVM except for [assets] (null in tests).
 */
class ModelStore(
    private val dir: File,
    private val assets: AssetManager?,
    // Injectable so tests can use tiny packs instead of the real 25 MB files.
    private val packs: List<ModelPack> = ModelPacks.ALL,
) {
    private fun hasAsset(name: String): Boolean =
        assets?.let { a -> runCatching { a.open("models/$name").close(); true }.getOrDefault(false) } ?: false

    /** Imported file for [name], or null (bundled assets are read through [isBundled] / [openAsset]). */
    fun file(name: String): File? = File(dir, name).takeIf { it.isFile && it.length() > 0 }

    fun isBundled(name: String): Boolean = hasAsset(name)

    fun isAvailable(name: String): Boolean = isBundled(name) || file(name) != null

    fun isInstalled(pack: ModelPack): Boolean = pack.files.all { isAvailable(it.name) }

    fun openAsset(name: String): InputStream = requireNotNull(assets) { "no assets" }.open("models/$name")

    /** Removes the imported files of [pack] (bundled files are never touched). */
    fun delete(pack: ModelPack) {
        for (f in pack.files) File(dir, f.name).delete()
    }

    /** Copies [input] to a temp file while hashing it, then installs it if it is a known model file or pack zip. */
    fun import(input: InputStream): ImportResult {
        dir.mkdirs()
        val tmp = File(dir, "import-${UUID.randomUUID()}.tmp")
        return try {
            val sha = copyHashing(input, tmp)
            val match = packs.flatMap { p -> p.files.map { p to it } }.firstOrNull { it.second.sha256 == sha }
            if (match != null) {
                moveInto(tmp, match.second.name)
                return ImportResult.Installed(match.first, listOf(match.second.name))
            }
            val zipPack = packs.firstOrNull { it.zipSha256 == sha }
            if (zipPack != null) return installZip(tmp, zipPack)
            ImportResult.Unknown
        } catch (e: Exception) {
            ImportResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            tmp.delete()
        }
    }

    private fun installZip(zip: File, pack: ModelPack): ImportResult {
        val installed = ArrayList<String>()
        ZipInputStream(zip.inputStream().buffered()).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                if (entry.isDirectory) continue
                val part = File(dir, "import-${UUID.randomUUID()}.part")
                try {
                    // The stream must not be closed here: it is the zip's own stream, positioned at this entry.
                    val sha = copyHashing(NonClosing(zin), part)
                    val file = pack.files.firstOrNull { it.sha256 == sha } ?: continue
                    moveInto(part, file.name)
                    installed += file.name
                } finally {
                    part.delete()
                }
            }
        }
        return if (installed.isEmpty()) ImportResult.Unknown else ImportResult.Installed(pack, installed)
    }

    private fun moveInto(src: File, name: String) {
        val target = File(dir, name)
        target.delete()
        if (!src.renameTo(target)) {
            src.copyTo(target, overwrite = true)
        }
    }

    private class NonClosing(private val inner: InputStream) : InputStream() {
        override fun read(): Int = inner.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len)
        override fun close() {}
    }

    companion object {
        /** SHA-256 hex of everything read from [input], written to [out]. */
        fun copyHashing(input: InputStream, out: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 16)
            out.outputStream().buffered().use { o ->
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    o.write(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
