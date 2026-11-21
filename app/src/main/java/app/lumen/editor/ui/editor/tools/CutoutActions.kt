package app.lumen.editor.ui.editor.tools

import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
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

    /** Returns a short localised status for a snackbar/toast, e.g. "Saved to My stickers". */
    suspend fun makeSticker(context: Context, vm: EditorViewModel): String {
        val preview = vm.preview ?: return Strings.t(R.string.ta_cutout_no_cutout)
        val mask = vm.cutoutMask ?: return Strings.t(R.string.ta_cutout_no_cutout)
        return withContext(Dispatchers.IO) {
            var out: Bitmap? = null
            try {
                // Pixels and file writes stay off the main thread; the preview is only read.
                val px = IntArray(preview.width * preview.height)
                preview.getPixels(px, 0, preview.width, 0, 0, preview.width, preview.height)
                val (pixels, size) = CutoutSticker.cut(px, preview.width, preview.height, mask)
                    ?: return@withContext Strings.t(R.string.ta_cutout_no_subject)
                out = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888)
                out.setPixels(pixels, 0, size[0], 0, 0, size[0], size[1])
                val file = StickerLibrary(File(context.filesDir, STICKER_DIR)).newFile()
                val ok = FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (!ok) {
                    file.delete()
                    Strings.t(R.string.ta_cutout_save_sticker_failed)
                } else {
                    Strings.t(R.string.ta_cutout_sticker_saved)
                }
            } catch (e: Exception) {
                Strings.t(R.string.ta_cutout_save_sticker_failed)
            } catch (e: OutOfMemoryError) {
                Strings.t(R.string.ta_cutout_save_sticker_failed)
            } finally {
                out?.recycle()
            }
        }
    }

    /**
     * Long-press on the cut-out photo: copies the subject (transparent PNG) to the phone clipboard, so it can be pasted
     * into chats or other apps. Returns a status, or null when Android shows its own "copied" confirmation (13+).
     */
    suspend fun copySubject(context: Context, vm: EditorViewModel): String? {
        val preview = vm.preview ?: return Strings.t(R.string.ta_cutout_no_cutout)
        val mask = vm.cutoutMask ?: return Strings.t(R.string.ta_cutout_no_cutout)
        val uri = withContext(Dispatchers.IO) {
            var out: Bitmap? = null
            try {
                val px = IntArray(preview.width * preview.height)
                preview.getPixels(px, 0, preview.width, 0, 0, preview.width, preview.height)
                val (pixels, size) = CutoutSticker.cut(px, preview.width, preview.height, mask) ?: return@withContext null
                out = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, size[0], 0, 0, size[0], size[1]) }
                // Shared through FileProvider (cache/shared); one file, replaced on each copy.
                val dir = File(context.cacheDir, "shared/clip").apply { mkdirs() }
                val file = File(dir, "lumen-subject.png")
                FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
                androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                null
            } finally {
                out?.recycle()
            }
        } ?: return Strings.t(R.string.clip_copy_failed)
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        clipboard.setPrimaryClip(android.content.ClipData.newUri(context.contentResolver, Strings.t(R.string.clip_label), uri))
        return if (android.os.Build.VERSION.SDK_INT >= 33) null else Strings.t(R.string.clip_copied)
    }

    /** "Dán từ clipboard": cuts out an image copied in another app (or in Lumen) and adds it like "Thêm ảnh tách nền". */
    suspend fun pasteFromClipboard(context: Context, vm: EditorViewModel): String {
        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
        val clip = clipboard.primaryClip ?: return Strings.t(R.string.clip_no_image)
        val uri = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            .firstOrNull { u -> context.contentResolver.getType(u)?.startsWith("image/") == true }
            ?: return Strings.t(R.string.clip_no_image)
        return addCutoutPicture(context, vm, uri)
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
            val mask = vm.segmentOther(bitmap) ?: return Strings.t(R.string.ta_cutout_no_subject)
            // Null file = nothing to cut; the status string says why.
            val (file, failure) = withContext(Dispatchers.IO) {
                val w = bitmap.width
                val h = bitmap.height
                val px = IntArray(w * h)
                bitmap.getPixels(px, 0, w, 0, 0, w, h)
                val (pixels, size) = CutoutSticker.cut(px, w, h, mask) ?: return@withContext null to Strings.t(R.string.ta_cutout_no_subject)
                val cutBitmap = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888)
                out = cutBitmap
                cutBitmap.setPixels(pixels, 0, size[0], 0, 0, size[0], size[1])
                val f = StickerLibrary(File(context.filesDir, STICKER_DIR)).newFile()
                val ok = FileOutputStream(f).use { cutBitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (ok) f to null else { f.delete(); null to Strings.t(R.string.ta_cutout_save_picture_failed) }
            }
            if (file == null) return failure ?: Strings.t(R.string.ta_cutout_add_picture_failed)
            vm.addImageLayer(Uri.fromFile(file))
            Strings.t(R.string.ta_cutout_picture_added)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Strings.t(R.string.ta_cutout_add_picture_failed)
        } catch (e: OutOfMemoryError) {
            Strings.t(R.string.ta_cutout_picture_too_big)
        } finally {
            bitmap?.recycle()
            out?.recycle()
        }
    }
}
