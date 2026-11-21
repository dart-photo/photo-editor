package app.lumen.editor.ui.slideshow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.graphics.createBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.data.ImageIO
import app.lumen.editor.engine.GifEncoder
import app.lumen.editor.engine.Mp4Slideshow
import app.lumen.editor.engine.SlideshowFrame
import app.lumen.editor.engine.SlideshowTiming
import app.lumen.editor.engine.Transition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

enum class SlideFormat { Mp4, Gif }

/** Slideshow (10 §10.6, 13 E4): photo order, look and output choices, and the MP4 / GIF export. */
class SlideshowViewModel(paths: List<String>) : ViewModel() {
    var photos by mutableStateOf(paths); private set
    var previews by mutableStateOf<Map<String, Bitmap>>(emptyMap()); private set
    var format by mutableStateOf(SlideFormat.Mp4)
    var transition by mutableStateOf(Transition.Fade)
    var seconds by mutableFloatStateOf(2.5f)
    var ratio by mutableStateOf(RATIOS[0])
    /** Index into [VIDEO_SIDES] or [GIF_SIDES], depending on [format]. */
    var sizeIndex by mutableIntStateOf(0)
    var dither by mutableStateOf(true)
    /** Export progress 0..1, null when not exporting. */
    var progress by mutableStateOf<Float?>(null); private set
    @Volatile private var cancelRequested = false

    val aspect get() = ratio.first.toFloat() / ratio.second
    val fps get() = if (format == SlideFormat.Gif) GIF_FPS else VIDEO_FPS
    val longSide get() = if (format == SlideFormat.Gif) GIF_SIDES[sizeIndex.coerceIn(0, GIF_SIDES.lastIndex)] else VIDEO_SIDES[sizeIndex.coerceIn(0, VIDEO_SIDES.lastIndex)]

    init {
        viewModelScope.launch {
            previews = coroutineScope {
                paths.distinct().map { p -> async { runCatching { p to ImageIO.decode(p, PREVIEW_SIDE) }.getOrNull() } }.awaitAll()
            }.filterNotNull().toMap()
            // Photos that cannot be decoded are left out instead of showing black.
            photos = photos.filter { it in previews }
        }
    }

    fun timing(fps: Int = this.fps) = SlideshowTiming(photos.size, seconds, transition, fps)

    /** Moves photo [from] one place earlier (-1) or later (+1). */
    fun move(from: Int, by: Int) {
        val to = from + by
        if (from !in photos.indices || to !in photos.indices) return
        photos = photos.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    fun remove(index: Int) {
        if (photos.size <= MIN_PHOTOS || index !in photos.indices) return
        photos = photos.toMutableList().also { it.removeAt(index) }
    }

    fun cancel() { cancelRequested = true }

    /** Renders and saves the show; returns the saved size, or null when cancelled. */
    suspend fun export(context: Context): Pair<Int, Int>? = withContext(Dispatchers.Default) {
        cancelRequested = false
        progress = 0f
        val list = photos
        val gif = format == SlideFormat.Gif
        val (w, h) = SlideshowTiming.videoSize(longSide, aspect)
        val fps = this@SlideshowViewModel.fps
        val timing = SlideshowTiming(list.size, seconds, transition, fps)
        val file = File(context.cacheDir, if (gif) "slideshow.tmp.gif" else "slideshow.tmp.mp4")
        // Only the current and next photo are needed at a time, so at most three full-size decodes are kept.
        val cache = LinkedHashMap<Int, Bitmap?>()
        fun photo(i: Int): Bitmap? = cache.getOrPut(i) {
            while (cache.size >= 3) cache.remove(cache.keys.first())
            val path = list[i]
            val pv = previews[path] ?: return@getOrPut null
            // Large enough for the cover fit and the Ken Burns zoom of this frame size.
            val need = ceil(max(pv.width, pv.height) * max(w.toFloat() / pv.width, h.toFloat() / pv.height) * SlideshowTiming.KEN_BURNS_ZOOM).toInt().coerceIn(256, 4096)
            runCatching { runBlocking { ImageIO.decode(path, need) } }.getOrNull() ?: pv
        }
        val frame = createBitmap(w, h)
        val canvas = Canvas(frame)
        val render = { f: Int, out: IntArray ->
            SlideshowFrame.draw(canvas, w.toFloat(), h.toFloat(), timing.layersAt(f), ::photo)
            frame.getPixels(out, 0, w, 0, 0, w, h)
        }
        try {
            if (gif) {
                val pixels = IntArray(w * h)
                file.outputStream().buffered().use { out ->
                    val enc = GifEncoder(out, w, h)
                    for (f in 0 until timing.frameCount) {
                        if (cancelRequested) break
                        render(f, pixels)
                        enc.addFrame(pixels, 100 / fps, dither)
                        progress = (f + 1).toFloat() / timing.frameCount
                    }
                    enc.finish()
                }
            } else {
                Mp4Slideshow.encode(file, w, h, fps, timing.frameCount, render, onProgress = { progress = it }, cancelled = { cancelRequested })
            }
            if (cancelRequested) return@withContext null
            val name = "lumen_slideshow_${System.currentTimeMillis()}"
            if (gif) ImageIO.saveFileToGallery(context, file, name, "image/gif", "gif", video = false)
            else ImageIO.saveFileToGallery(context, file, name, "video/mp4", "mp4", video = true)
            w to h
        } finally {
            file.delete()
            frame.recycle()
            progress = null
        }
    }

    companion object {
        const val MIN_PHOTOS = 2
        const val MAX_PHOTOS = 20
        const val PREVIEW_SIDE = 960
        const val VIDEO_FPS = 30
        /** GIF frames are big; 10 per second keeps fades smooth enough at a sane file size. */
        const val GIF_FPS = 10
        val VIDEO_SIDES = listOf(1280, 1920)
        val GIF_SIDES = listOf(320, 480)
        val RATIOS = listOf(16 to 9, 9 to 16, 1 to 1, 4 to 5)
    }
}
