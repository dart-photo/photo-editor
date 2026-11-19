package app.lumen.editor.data

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/** Remembers which one-time hints were dismissed, as a JSON list of ids. */
class HintStore(private val file: File) {
    private val json = Json
    private val serializer = ListSerializer(String.serializer())

    // Read once; a corrupt file means nothing was dismissed and is overwritten on the next dismiss.
    private val dismissed: MutableSet<String> by lazy {
        runCatching { json.decodeFromString(serializer, file.readText()) }
            .getOrDefault(emptyList()).toMutableSet()
    }

    @Synchronized
    fun isDismissed(id: String): Boolean = id in dismissed

    @Synchronized
    fun dismiss(id: String) {
        if (!dismissed.add(id)) return
        runCatching {
            file.parentFile?.mkdirs()
            // Temp file then rename, so a crash mid-write cannot leave half a file.
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(serializer, dismissed.toList()))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
