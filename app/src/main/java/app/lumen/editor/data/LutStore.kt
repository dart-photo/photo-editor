package app.lumen.editor.data

import java.io.File
import java.util.UUID
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings

/** User-imported .cube files kept in app-private storage, one file per LUT. */
class LutStore(private val dir: File) {
    data class Entry(val id: String, val name: String)

    init {
        dir.mkdirs()
    }

    fun list(): List<Entry> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(EXT) }.orEmpty()
            .sortedBy { it.name }
            .map { Entry("$PREFIX${it.name}", displayName(it)) }

    fun import(name: String, text: String): Result<Entry> {
        val lut = CubeLut.parse(text)
        lut.exceptionOrNull()?.let { return Result.failure(it) }
        val clean = name.trim().ifEmpty { "LUT" }
        val file = File(dir, "${safe(clean)}-${UUID.randomUUID().toString().take(6)}$EXT")
        // Written to a temp file first so a crash never leaves a half-written LUT.
        val tmp = File(dir, file.name + ".tmp")
        tmp.writeText("# lumen-name: ${clean.replace('\n', ' ')}\n$text")
        if (!tmp.renameTo(file)) {
            tmp.delete()
            return Result.failure(IllegalStateException(Strings.t(R.string.core_lut_save_failed)))
        }
        return Result.success(Entry("$PREFIX${file.name}", clean))
    }

    fun delete(id: String) {
        fileFor(id)?.delete()
    }

    fun load(id: String): CubeLut? {
        val f = fileFor(id)?.takeIf { it.isFile } ?: return null
        return runCatching { CubeLut.parse(f.readText()).getOrNull() }.getOrNull()
    }

    // Rejects ids that would escape the directory.
    private fun fileFor(id: String): File? {
        if (!id.startsWith(PREFIX)) return null
        val f = File(dir, id.removePrefix(PREFIX))
        return if (f.parentFile?.canonicalPath == dir.canonicalPath) f else null
    }

    private fun displayName(f: File): String {
        val first = runCatching { f.bufferedReader().use { it.readLine() } }.getOrNull()
        if (first != null && first.startsWith(NAME_TAG)) return first.removePrefix(NAME_TAG).trim()
        return f.name.removeSuffix(EXT)
    }

    private fun safe(name: String) = name.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).ifEmpty { "lut" }

    companion object {
        const val PREFIX = "user:"
        private const val EXT = ".cube"
        private const val NAME_TAG = "# lumen-name:"
    }
}
