package app.lumen.editor.data

import kotlinx.serialization.Serializable
import java.io.File

@Serializable
data class AppSettings(
    val exportFormat: ExportFormat = ExportFormat.Jpeg,
    val exportQuality: Int = 95,
    /** Long side for edited photos; Int.MAX_VALUE keeps the original size. */
    val editorExportSize: Int = Int.MAX_VALUE,
    val collageExportSize: Int = 3000,
)

/** User preferences. Persistence is filled in by the settings track. */
class SettingsStore(private val dir: File) {
    fun load(): AppSettings = AppSettings()

    fun save(settings: AppSettings) {
        // Filled in by the settings track.
    }
}
