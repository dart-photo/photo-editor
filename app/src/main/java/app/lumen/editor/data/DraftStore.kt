package app.lumen.editor.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.EditState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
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
class DraftStore(private val context: Context) {
    private val draftDir = File(context.filesDir, "drafts").apply { mkdirs() }
    private val sourceDir = File(context.filesDir, "sources").apply { mkdirs() }
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Single-threaded so two autosaves never interleave on the same file. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    suspend fun list(): List<Draft> = withContext(io) {
        draftDir.listFiles { f -> f.extension == "json" }.orEmpty()
            .mapNotNull { runCatching { json.decodeFromString<Draft>(it.readText()) }.getOrNull() }
            .sortedByDescending { it.updatedAt }
    }

    suspend fun load(id: String): Draft? = withContext(io) {
        val file = File(draftDir, "$id.json")
        if (!file.exists()) null else runCatching { json.decodeFromString<Draft>(file.readText()) }.getOrNull()
    }

    suspend fun save(draft: Draft) = withContext(io) {
        val target = File(draftDir, "${draft.id}.json")
        val tmp = File(draftDir, "${draft.id}.json.tmp")
        tmp.writeText(json.encodeToString(draft.copy(updatedAt = System.currentTimeMillis())))
        tmp.renameTo(target)
    }

    suspend fun saveThumbnail(id: String, bitmap: Bitmap) = withContext(io) {
        thumbnailFile(id).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    fun thumbnailFile(id: String) = File(draftDir, "$id.jpg")

    suspend fun delete(draft: Draft) = withContext(io) {
        File(draftDir, "${draft.id}.json").delete()
        thumbnailFile(draft.id).delete()
        draft.sources.forEach { File(it).delete() }
    }

    /** Copies a picked photo into app storage and returns the copy's path. */
    suspend fun importSource(uri: Uri): String = withContext(Dispatchers.IO) {
        val file = File(sourceDir, UUID.randomUUID().toString())
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open $uri")
        input.use { src -> file.outputStream().use { src.copyTo(it) } }
        file.absolutePath
    }

    fun newId(): String = UUID.randomUUID().toString()
}
