package app.lumen.editor.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class AppSettings(
    val exportFormat: ExportFormat = ExportFormat.Jpeg,
    val exportQuality: Int = 95,
    /** Long side for edited photos; Int.MAX_VALUE keeps the original size. */
    val editorExportSize: Int = Int.MAX_VALUE,
    val collageExportSize: Int = 3000,
    /** system | vi | en (10 §10.7). */
    val language: String = "system",
    /** system | dark | light. */
    val theme: String = "system",
)

/** User preferences as one small JSON file in app-private storage. */
class SettingsStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val file get() = File(dir, FILE_NAME)

    // A damaged or unreadable file must never block the app, so any failure means defaults.
    fun load(): AppSettings =
        runCatching { json.decodeFromString<AppSettings>(file.readText()) }
            .getOrDefault(AppSettings())
            .let { it.copy(exportQuality = it.exportQuality.coerceIn(MIN_QUALITY, MAX_QUALITY)) }

    fun save(settings: AppSettings) {
        val clean = settings.copy(exportQuality = settings.exportQuality.coerceIn(MIN_QUALITY, MAX_QUALITY))
        runCatching {
            dir.mkdirs()
            // Write to a temp file then rename, so a crash mid-write cannot leave half a file.
            val tmp = File(dir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(AppSettings.serializer(), clean))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    private companion object {
        const val FILE_NAME = "settings.json"
        const val MIN_QUALITY = 70
        const val MAX_QUALITY = 100
    }
}
