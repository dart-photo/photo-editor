package app.lumen.editor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.lumen.editor.camera.FaceStickers
import app.lumen.editor.camera.StickerManifest
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The downloaded face-sticker pack (ModelPacks.STICKERS) as a manifest and decoded pictures; empty until installed. */
class StickerAssets(private val store: ModelStore) {
    private val bitmaps = ConcurrentHashMap<String, Bitmap>()

    val installed: Boolean get() = store.isInstalled(ModelPacks.STICKERS)

    fun manifest(): StickerManifest? =
        store.file(ModelPacks.STICKER_PREFIX + FaceStickers.MANIFEST)?.let { runCatching { it.readText() }.getOrNull() }?.let(FaceStickers::parse)

    /** The installed file for a manifest picture name. */
    fun file(name: String): File? = store.file(ModelPacks.STICKER_PREFIX + name)

    fun bitmap(name: String): Bitmap? = bitmaps[name] ?: file(name)?.let { f ->
        BitmapFactory.decodeFile(f.path)?.also { bitmaps[name] = it }
    }
}
