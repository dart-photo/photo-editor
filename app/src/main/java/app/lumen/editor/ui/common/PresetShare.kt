package app.lumen.editor.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import app.lumen.editor.R
import app.lumen.editor.data.MAX_IMPORT_BYTES
import app.lumen.editor.data.Preset
import app.lumen.editor.data.PresetStore
import java.io.ByteArrayOutputStream
import java.io.File

/** File extension of shared presets (JSON inside). */
const val PRESET_EXTENSION = "lumenpreset"

/** Sends [preset] as a small .lumenpreset file through the Android share sheet (Zalo, Messenger, Drive…). */
fun sharePreset(context: Context, store: PresetStore, preset: Preset) = sharePresetText(context, preset.name, store.exportJson(preset))

/** Shares a preset file body (photo or slideshow preset) named after [name]. */
fun sharePresetText(context: Context, name: String, body: String) {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    // Old shared presets are not needed once sent; keep the folder small (the clipboard image lives in shared/clip).
    dir.listFiles()?.filter { it.isFile && it.name.endsWith(".$PRESET_EXTENSION") }?.forEach { it.delete() }
    val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "").trim().ifEmpty { "preset" }.take(40)
    val file = File(dir, "$safe.$PRESET_EXTENSION")
    file.writeText(body, Charsets.UTF_8)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/octet-stream")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_SUBJECT, name)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.preset_share_title, name)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.preset_share_none), Toast.LENGTH_SHORT).show()
    }
}

/** Reads a picked or received preset file as text, refusing anything larger than a preset can be. */
fun readPresetText(context: Context, uri: Uri): String {
    val stream = context.contentResolver.openInputStream(uri) ?: error(context.getString(R.string.preset_read_failed))
    stream.use {
        // readNBytes needs API 33; minSdk is 29, so read in chunks and stop at the limit.
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = it.read(chunk)
            if (n < 0) break
            total += n
            require(total <= MAX_IMPORT_BYTES) { context.getString(R.string.preset_too_big) }
            out.write(chunk, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
