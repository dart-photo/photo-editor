package app.lumen.editor.ui.editor.tools

import android.content.Context
import android.graphics.Bitmap
import app.lumen.editor.data.StickerLibrary
import app.lumen.editor.engine.CutoutSticker
import app.lumen.editor.ui.editor.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** "Thành sticker": cut the subject out and keep it in the user's sticker library. */
object CutoutActions {
    const val STICKER_DIR = "my-stickers"

    /** Returns a short Vietnamese status for a snackbar/toast, e.g. "Đã lưu vào Sticker của tôi". */
    suspend fun makeSticker(context: Context, vm: EditorViewModel): String {
        val preview = vm.preview ?: return "Chưa tách nền"
        val mask = vm.cutoutMask ?: return "Chưa tách nền"
        return withContext(Dispatchers.IO) {
            var out: Bitmap? = null
            try {
                // Pixels and file writes stay off the main thread; the preview is only read.
                val px = IntArray(preview.width * preview.height)
                preview.getPixels(px, 0, preview.width, 0, 0, preview.width, preview.height)
                val (pixels, size) = CutoutSticker.cut(px, preview.width, preview.height, mask)
                    ?: return@withContext "Không tìm thấy chủ thể"
                out = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888)
                out.setPixels(pixels, 0, size[0], 0, 0, size[0], size[1])
                val file = StickerLibrary(File(context.filesDir, STICKER_DIR)).newFile()
                val ok = FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (!ok) {
                    file.delete()
                    "Không lưu được sticker"
                } else {
                    "Đã lưu vào Sticker của tôi"
                }
            } catch (e: Exception) {
                "Không lưu được sticker"
            } catch (e: OutOfMemoryError) {
                "Không lưu được sticker"
            } finally {
                out?.recycle()
            }
        }
    }
}
