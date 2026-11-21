package app.lumen.editor.data

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.ImageLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID

@Serializable
enum class DraftKind { Edit, Collage }

@Serializable
data class Draft(
    val id: String,
    val kind: DraftKind,
    /** Absolute paths of the imported copies in app storage. */
    val sources: List<String>,
    val edit: EditState? = null,
    val collage: CollageState? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Drafts are JSON files in app-private storage, autosaved after every committed step.
 * Picked photos are copied in first, so drafts keep working offline and survive the
 * original being moved or deleted.
 */
class DraftStore internal constructor(
    private val draftDir: File,
    private val sourceDir: File,
    private val resolver: ContentResolver?,
) {
    constructor(context: Context) : this(
        File(context.filesDir, "drafts"),
        File(context.filesDir, "sources"),
        context.contentResolver,
    )

    init {
        draftDir.mkdirs()
        sourceDir.mkdirs()
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Single-threaded so two autosaves never interleave on the same file. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    private fun parse(file: File): Draft? =
        if (!file.exists()) null else runCatching { json.decodeFromString<Draft>(file.readText()) }.getOrNull()

    /** Parses every draft; a file that cannot be parsed is renamed to .json.bad, never deleted. */
    private fun readAll(): List<Draft> =
        draftDir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { file ->
            parse(file) ?: run {
                val bad = File(draftDir, file.name + ".bad")
                bad.delete()
                file.renameTo(bad)
                null
            }
        }

    private fun badFiles(): List<File> = draftDir.listFiles { f -> f.name.endsWith(".json.bad") }.orEmpty().toList()

    private fun writeDraft(draft: Draft) {
        val target = File(draftDir, "${draft.id}.json")
        val tmp = File(draftDir, "${draft.id}.json.tmp")
        tmp.writeText(json.encodeToString(draft.copy(updatedAt = System.currentTimeMillis())))
        if (!tmp.renameTo(target)) throw IOException("Cannot save draft ${draft.id}")
    }

    suspend fun list(): List<Draft> = withContext(io) { readAll().sortedByDescending { it.updatedAt } }

    suspend fun load(id: String): Draft? = withContext(io) { parse(File(draftDir, "$id.json")) }

    suspend fun save(draft: Draft) = withContext(io) { writeDraft(draft) }

    suspend fun saveThumbnail(id: String, bitmap: Bitmap) = withContext(io) {
        thumbnailFile(id).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    fun thumbnailFile(id: String) = File(draftDir, "$id.jpg")

    suspend fun delete(draft: Draft) = withContext(io) { deleteFiles(draft) }

    suspend fun deleteAll(ids: Collection<String>) = withContext(io) {
        ids.forEach { id ->
            val draft = parse(File(draftDir, "$id.json"))
            if (draft != null) {
                deleteFiles(draft)
            } else {
                File(draftDir, "$id.json").delete()
                thumbnailFile(id).delete()
            }
        }
    }

    private fun deleteFiles(draft: Draft) {
        File(draftDir, "${draft.id}.json").delete()
        thumbnailFile(draft.id).delete()
        referenced(draft).forEach { File(it).delete() }
    }

    /** New id, with its own copy of every source, so deleting one draft never breaks the other. */
    suspend fun duplicate(id: String): Draft? = withContext(io) {
        val original = parse(File(draftDir, "$id.json")) ?: return@withContext null
        val copies = HashMap<String, String>()
        fun copyOf(path: String): String = copies.getOrPut(path) {
            val src = File(path)
            if (!src.exists()) path else File(sourceDir, UUID.randomUUID().toString()).also { src.copyTo(it) }.absolutePath
        }
        val newId = newId()
        val copy = original.copy(
            id = newId,
            sources = original.sources.map(::copyOf),
            edit = original.edit?.let { e ->
                e.copy(layers = e.layers.map { if (it is ImageLayer) it.copy(source = copyOf(it.source)) else it })
            },
            collage = original.collage?.let { c -> c.copy(images = c.images.map { it.copy(source = copyOf(it.source)) }) },
        )
        val thumb = thumbnailFile(id)
        if (thumb.exists()) thumb.copyTo(thumbnailFile(newId), overwrite = true)
        writeDraft(copy)
        copy
    }

    private fun referenced(draft: Draft): List<String> =
        draft.sources +
            draft.collage?.images.orEmpty().map { it.source } +
            draft.edit?.layers.orEmpty().filterIsInstance<ImageLayer>().map { it.source }

    /** Deletes source files no draft references. Returns bytes freed. Never touches files newer than 10 minutes. */
    suspend fun cleanOrphanSources(): Long = withContext(io) {
        val all = readAll()
        // A draft we cannot read may still own sources, so do nothing while any is damaged.
        if (badFiles().isNotEmpty()) return@withContext 0L
        val keep = all.flatMap(::referenced).map { File(it).canonicalPath }.toSet()
        val cutoff = System.currentTimeMillis() - ORPHAN_GRACE_MS
        var freed = 0L
        sourceDir.listFiles().orEmpty().filter { it.isFile }.forEach { f ->
            if (f.canonicalPath !in keep && f.lastModified() < cutoff) {
                val size = f.length()
                if (f.delete()) freed += size
            }
        }
        freed
    }

    suspend fun storageBytes(): Long = withContext(io) {
        (draftDir.listFiles().orEmpty().toList() + sourceDir.listFiles().orEmpty().toList()).filter { it.isFile }.sumOf { it.length() }
    }

    /** Ids whose JSON could not be parsed; their files were renamed to <id>.json.bad and kept. */
    suspend fun damaged(): List<String> = withContext(io) {
        readAll()
        badFiles().map { it.name.removeSuffix(".json.bad") }.sorted()
    }

    /**
     * Deletes every damaged draft (<id>.json.bad and its thumbnail) at the user's request; returns how many. Their source
     * photos are left for [cleanOrphanSources], which runs again once no damaged draft is left.
     */
    suspend fun deleteDamaged(): Int = withContext(io) {
        badFiles().count { bad ->
            thumbnailFile(bad.name.removeSuffix(".json.bad")).delete()
            bad.delete()
        }
    }

    /** Copies a picked photo into app storage and returns the copy's path. */
    suspend fun importSource(uri: Uri): String = withContext(Dispatchers.IO) {
        val file = File(sourceDir, UUID.randomUUID().toString())
        val input = resolver?.openInputStream(uri) ?: error("Cannot open $uri")
        input.use { src -> file.outputStream().use { src.copyTo(it) } }
        file.absolutePath
    }

    /** Stores encoded image bytes (a camera capture) as a new source and returns its path. */
    suspend fun importBytes(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val file = File(sourceDir, UUID.randomUUID().toString())
        file.writeBytes(bytes)
        file.absolutePath
    }

    fun newId(): String = UUID.randomUUID().toString()

    private companion object {
        const val ORPHAN_GRACE_MS = 10 * 60 * 1000L
    }
}
