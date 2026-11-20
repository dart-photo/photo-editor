package app.lumen.editor.ui.editor.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import app.lumen.editor.data.StickerLibrary
import app.lumen.editor.engine.CutoutSticker
import app.lumen.editor.ui.editor.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Size to decode a picked picture at so its long side is at most [maxSide] (never upscales, never below 1 px). */
internal fun pickedTargetSize(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
    val scale = maxSide.toFloat() / max(w, h)
    if (scale >= 1f) return w to h
    return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
}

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

    private const val PICKED_MAX_SIDE = 2048

    /** "Thêm ảnh tách nền": cut the subject out of another picture, keep it in the library and insert it as a layer. */
    suspend fun addCutoutPicture(context: Context, vm: EditorViewModel, uri: Uri): String {
        var bitmap: Bitmap? = null
        var out: Bitmap? = null
        return try {
            bitmap = withContext(Dispatchers.IO) {
                // ImageDecoder applies EXIF rotation; software allocator so the pixels can be read.
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val (tw, th) = pickedTargetSize(info.size.width, info.size.height, PICKED_MAX_SIDE)
                    decoder.setTargetSize(tw, th)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }
            val mask = vm.segmentOther(bitmap) ?: return "Không tìm thấy chủ thể"
            // Null file = nothing to cut; the status string says why.
            val (file, failure) = withContext(Dispatchers.IO) {
                val w = bitmap.width
                val h = bitmap.height
                val px = IntArray(w * h)
                bitmap.getPixels(px, 0, w, 0, 0, w, h)
                val (pixels, size) = CutoutSticker.cut(px, w, h, mask) ?: return@withContext null to "Không tìm thấy chủ thể"
                val cutBitmap = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888)
                out = cutBitmap
                cutBitmap.setPixels(pixels, 0, size[0], 0, 0, size[0], size[1])
                val f = StickerLibrary(File(context.filesDir, STICKER_DIR)).newFile()
                val ok = FileOutputStream(f).use { cutBitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (ok) f to null else { f.delete(); null to "Không lưu được ảnh tách nền" }
            }
            if (file == null) return failure ?: "Không thêm được ảnh tách nền"
            vm.addImageLayer(Uri.fromFile(file))
            "Đã thêm ảnh tách nền"
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            "Không thêm được ảnh tách nền"
        } catch (e: OutOfMemoryError) {
            "Ảnh quá lớn để tách nền"
        } finally {
            bitmap?.recycle()
            out?.recycle()
        }
    }
}
