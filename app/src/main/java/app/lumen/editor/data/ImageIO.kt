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
import androidx.core.graphics.createBitmap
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
/** [width] × [height] > 0: exact output pixels (13 E3); [dpi] > 0 is written into a JPEG; [maxKb] > 0 lowers lossy quality to fit. */
data class ExportOptions(
    val format: ExportFormat = ExportFormat.Jpeg,
    val quality: Int = 95,
    val maxSide: Int = Int.MAX_VALUE,
    val upscale: Int = 1,
    val width: Int = 0,
    val height: Int = 0,
    val dpi: Int = 0,
    val maxKb: Int = 0,
)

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

    /**
     * Encodes for an exact-size save (13 E3): a lossy format searches the highest quality that fits [ExportOptions.maxKb],
     * and a JPEG gets [ExportOptions.dpi] in its JFIF header.
     */
    fun encodeForExport(bitmap: Bitmap, options: ExportOptions): ByteArray {
        val budget = options.maxKb.toLong() * 1024L
        val quality = if (options.format.lossy && budget > 0) {
            app.lumen.editor.engine.ExportSizing.fitQuality(budget, max = options.quality.coerceIn(10, 100)) { q -> encode(bitmap, options.format, q).size.toLong() }
        } else options.quality
        val bytes = encode(bitmap, options.format, quality)
        return if (options.format == ExportFormat.Jpeg && options.dpi > 0) app.lumen.editor.engine.JpegDpi.withDpi(bytes, options.dpi) else bytes
    }

    /** One compressed file in memory; JPEG gets a white backing like [saveToGallery]. */
    fun encode(bitmap: Bitmap, format: ExportFormat, quality: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val toWrite = if (format == ExportFormat.Jpeg && bitmap.hasAlpha()) {
            createBitmap(bitmap.width, bitmap.height).also {
                Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(bitmap, 0f, 0f, null) }
            }
        } else bitmap
        try {
            toWrite.compress(compressFormat(format), quality, out)
        } finally {
            if (toWrite !== bitmap) toWrite.recycle()
        }
        return out.toByteArray()
    }

    @Suppress("DEPRECATION")
    private fun compressFormat(format: ExportFormat) = when (format) {
        ExportFormat.Jpeg -> Bitmap.CompressFormat.JPEG
        ExportFormat.Png -> Bitmap.CompressFormat.PNG
        ExportFormat.WebP -> if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
    }

    /** Writes the image into Pictures/Lumen via MediaStore (no storage permission needed). */
    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        name: String,
        format: ExportFormat = ExportFormat.Jpeg,
        quality: Int = 95,
    ): Uri = withContext(Dispatchers.IO) {
        val compress = compressFormat(format)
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
        try {
            insert(context, "$name.${format.extension}", format.mime) { toWrite.compress(compress, quality, it) }
        } finally {
            if (toWrite !== bitmap) toWrite.recycle()
        }
    }

    /** Writes ready-made file bytes (e.g. a JPEG with its DPI patched, 13 E5) into Pictures/Lumen. */
    suspend fun saveBytesToGallery(context: Context, bytes: ByteArray, name: String, mime: String, extension: String): Uri =
        withContext(Dispatchers.IO) { insert(context, "$name.$extension", mime) { it.write(bytes) } }

    /** Copies a finished file (slideshow GIF or MP4, 13 E4) into Pictures/Lumen, or Movies/Lumen when [video]. */
    suspend fun saveFileToGallery(context: Context, file: File, name: String, mime: String, extension: String, video: Boolean): Uri =
        withContext(Dispatchers.IO) { insert(context, "$name.$extension", mime, video) { out -> file.inputStream().use { it.copyTo(out) } } }

    /** MediaStore insert into Pictures/Lumen (Movies/Lumen for [video]), pending until [write] has finished; the entry is removed if it fails. */
    private fun insert(context: Context, displayName: String, mime: String, video: Boolean = false, write: (java.io.OutputStream) -> Unit): Uri {
        val resolver = context.contentResolver
        // The MediaColumns keys are shared by the image and video tables.
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES}/Dart PhotoEditor")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: error("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)?.use(write) ?: error("Cannot open output for $uri")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }
}
