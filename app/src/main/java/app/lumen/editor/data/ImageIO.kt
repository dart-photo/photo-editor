package app.lumen.editor.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

enum class ExportFormat(val label: String, val mime: String, val extension: String, val lossy: Boolean) {
    Jpeg("JPEG", "image/jpeg", "jpg", true),
    Png("PNG", "image/png", "png", false),
    WebP("WebP", "image/webp", "webp", true),
}

/** [maxSide] caps the long side of the output; Int.MAX_VALUE keeps the original size. */
/** [upscale] 1 = off, 2 or 4 = AI super-resolution of the rendered photo before saving (09 siêu nét). */
data class ExportOptions(val format: ExportFormat = ExportFormat.Jpeg, val quality: Int = 95, val maxSide: Int = Int.MAX_VALUE, val upscale: Int = 1)

object ImageIO {

    /**
     * Decodes [path] with EXIF orientation applied, downscaled so the long side is at most
     * [maxSide]. Always returns a software ARGB_8888 bitmap (uploadable to GL).
     */
    suspend fun decode(path: String, maxSide: Int): Bitmap = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(File(path))
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = maxSide.toFloat() / max(w, h)
            if (scale < 1f) {
                decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Like [decode] for a content [uri] (photo picker result), without importing it into a draft. */
    suspend fun decodeUri(context: Context, uri: Uri, maxSide: Int): Bitmap = withContext(Dispatchers.IO) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val scale = maxSide.toFloat() / max(info.size.width, info.size.height)
            if (scale < 1f) {
                decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }

    /** Writes the image into Pictures/Lumen via MediaStore (no storage permission needed). */
    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        name: String,
        format: ExportFormat = ExportFormat.Jpeg,
        quality: Int = 95,
    ): Uri = withContext(Dispatchers.IO) {
        @Suppress("DEPRECATION")
        val compress = when (format) {
            ExportFormat.Jpeg -> Bitmap.CompressFormat.JPEG
            ExportFormat.Png -> Bitmap.CompressFormat.PNG
            ExportFormat.WebP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        }
        // JPEG has no alpha: a transparent background would come out black without a white backing.
        val toWrite = if (format == ExportFormat.Jpeg && bitmap.hasAlpha()) {
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(bitmap, 0f, 0f, null)
                }
            }
        } else {
            bitmap
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.${format.extension}")
            put(MediaStore.Images.Media.MIME_TYPE, format.mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Lumen")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: error("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)?.use { toWrite.compress(compress, quality, it) }
                ?: error("Cannot open output for $uri")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        if (toWrite !== bitmap) toWrite.recycle()
        uri
    }
}
