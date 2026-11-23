package app.lumen.editor.ui.slideshow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.graphics.createBitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.R
import app.lumen.editor.data.ImageIO
import app.lumen.editor.data.ModelDownloader
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.data.ModelStore
import app.lumen.editor.data.SlideshowLook
import app.lumen.editor.data.SlideshowPreset
import app.lumen.editor.data.SlideshowPresetStore
import app.lumen.editor.engine.BeatFxPixels
import app.lumen.editor.engine.BeatStyle
import app.lumen.editor.engine.BeatTiming
import app.lumen.editor.engine.GifEncoder
import app.lumen.editor.engine.Mp4Slideshow
import app.lumen.editor.engine.MusicDecoder
import app.lumen.editor.engine.MusicOverview
import app.lumen.editor.engine.MusicTrim
import app.lumen.editor.engine.MusicTrack
import app.lumen.editor.engine.SlidePlan
import app.lumen.editor.engine.SlideshowFrame
import app.lumen.editor.engine.SlideshowTiming
import app.lumen.editor.engine.Transition
import app.lumen.editor.engine.ai.BeatTracker
import app.lumen.editor.engine.ai.ModelRunner
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

enum class SlideFormat { Mp4, Gif }

/**
 * The song picked for the show: its waveform, beats and downbeats over the first 4 minutes (song time), and the part in
 * use ([window], as long as the video).
 */
class SlideMusic(val uri: Uri, val name: String, val overview: MusicOverview, val beats: FloatArray, val downbeats: FloatArray, val window: MusicTrim.Window) {
    /** Beats per minute of the chosen part (median beat gap), or null without beats there. */
    val bpm: Int? = MusicTrim.clip(beats, window).let { b ->
        if (b.size < 2) null else b.toList().zipWithNext { x, y -> y - x }.sorted()[(b.size - 1) / 2].let { (60f / it).roundToInt() }
    }
    /** The longest part that can be chosen: the beat-tracked start of the song. */
    val seconds: Float get() = minOf(overview.seconds, MusicDecoder.MAX_ANALYSE_SECONDS.toFloat())
}

/**
 * Slideshow (10 §10.6, 13 E4) for social posts: photos, a video length of 15 s, 30 s or 1 minute, music with beat sync,
 * and the MP4 / GIF export.
 */
class SlideshowViewModel(
    paths: List<String>,
    private val appContext: Context? = null,
    private val runner: ModelRunner? = null,
    private val store: ModelStore? = null,
    private val downloads: ModelDownloader? = null,
    val presetStore: SlideshowPresetStore? = null,
) : ViewModel() {
    var photos by mutableStateOf(paths); private set
    var previews by mutableStateOf<Map<String, Bitmap>>(emptyMap()); private set
    var format by mutableStateOf(SlideFormat.Mp4)
    var transition by mutableStateOf(Transition.Fade)
    /** Video length, one of [SlideshowLook.LENGTHS]. */
    var length by mutableFloatStateOf(SlideshowLook.LENGTHS[0]); private set
    var ratio by mutableStateOf(RATIOS[0])
    /** Index into [VIDEO_SIDES] or [GIF_SIDES], depending on [format]. */
    var sizeIndex by mutableIntStateOf(0)
    var dither by mutableStateOf(true)
    /** Export progress 0..1, null when not exporting. */
    var progress by mutableStateOf<Float?>(null); private set
    @Volatile private var cancelRequested = false

    var music by mutableStateOf<SlideMusic?>(null); private set
    var beatStyle by mutableStateOf(BeatStyle.Mix)
    /** Reading or beat-tracking progress 0..1, null when idle. */
    var musicProgress by mutableStateOf<Float?>(null); private set
    var musicError by mutableStateOf<String?>(null); private set
    /** True while the song is read (before its beats are tracked). */
    var readingSong by mutableStateOf(false); private set
    /** The picked song (uri, name) while it is read, analysed or waiting for the beat model. */
    var source by mutableStateOf<Pair<Uri, String>?>(null); private set
    /** The read song waiting for the beat model download. */
    var pendingOverview by mutableStateOf<MusicOverview?>(null); private set
    private var musicJob: Job? = null

    /** The last preset applied; shown as selected while the settings still match it. */
    var presetId by mutableStateOf<String?>(null); private set
    /** Saved presets ("Của tôi"); reloaded after a save, import or delete. */
    var myPresets by mutableStateOf(presetStore?.list().orEmpty()); private set

    fun look() = SlideshowLook(transition, length, beatStyle, ratio)

    fun isApplied(p: SlideshowPreset) = presetId == p.id && look() == p.look

    fun applyPreset(p: SlideshowPreset) {
        transition = p.look.transition
        setVideoLength(p.look.length)
        beatStyle = p.look.beatStyle
        ratio = p.look.ratio
        presetId = p.id
    }

    fun savePreset(name: String): SlideshowPreset? = presetStore?.save(name, look())?.also { myPresets = presetStore.list(); presetId = it.id }

    fun importPreset(text: String): Result<SlideshowPreset> =
        (presetStore ?: return Result.failure(IllegalStateException())).importJson(text).onSuccess { myPresets = presetStore.list() }

    fun deletePreset(id: String) {
        presetStore?.delete(id)
        myPresets = presetStore?.list().orEmpty()
        if (presetId == id) presetId = null
    }

    /** Sets the video length; the music part keeps its start and takes the new length. */
    fun setVideoLength(seconds: Float) {
        length = SlideshowLook.nearestLength(seconds)
        music?.let { m -> music = m.copyWindow(MusicTrim.resize(m.window, length, m.seconds)) }
    }

    /** Slides the music part by [seconds] (dragging the waveform). */
    fun dragMusic(seconds: Float) {
        val m = music ?: return
        music = m.copyWindow(MusicTrim.drag(m.window, seconds, m.seconds))
    }

    private fun SlideMusic.copyWindow(w: MusicTrim.Window) = SlideMusic(uri, name, overview, beats, downbeats, w)

    val aspect get() = ratio.first.toFloat() / ratio.second
    val fps get() = if (format == SlideFormat.Gif) GIF_FPS else VIDEO_FPS
    val longSide get() = if (format == SlideFormat.Gif) GIF_SIDES[sizeIndex.coerceIn(0, GIF_SIDES.lastIndex)] else VIDEO_SIDES[sizeIndex.coerceIn(0, VIDEO_SIDES.lastIndex)]
    val downloadProgress get() = downloads?.progress

    init {
        viewModelScope.launch {
            previews = coroutineScope {
                paths.distinct().map { p -> async { runCatching { p to ImageIO.decode(p, PREVIEW_SIDE) }.getOrNull() } }.awaitAll()
            }.filterNotNull().toMap()
            // Photos that cannot be decoded are left out instead of showing black.
            photos = photos.filter { it in previews }
        }
        downloads?.let { d ->
            viewModelScope.launch {
                d.outcomes.collect { o ->
                    if (o.pack.id != ModelPacks.BEAT.id) return@collect
                    when (o) {
                        is ModelDownloader.Outcome.Installed -> pendingOverview?.let { analyse(it) }
                        is ModelDownloader.Outcome.Corrupt -> musicError = Strings.t(R.string.pack_download_corrupt)
                        is ModelDownloader.Outcome.Failed -> musicError = app.lumen.editor.ui.common.downloadFailureMessage(o)
                        is ModelDownloader.Outcome.Cancelled -> Unit
                    }
                }
            }
        }
    }

    /** Timing for [length]: even cuts, or cuts on the beats of the chosen music part. */
    fun plan(fps: Int = this.fps): SlidePlan {
        val n = photos.size
        val m = music ?: return SlideshowTiming(n, length / n.coerceAtLeast(1), transition, fps)
        val w = m.window
        return BeatTiming(n, MusicTrim.clip(m.beats, w), MusicTrim.clip(m.downbeats, w), w.length, 0f, beatStyle, fps, totalSeconds = minOf(length, w.length.coerceAtLeast(1f)))
    }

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

    /** Uses the song at [uri]: reads it once, then tracks the beats of its first 4 minutes (after the model download if needed). */
    fun pickMusic(uri: Uri, name: String) {
        val context = appContext ?: return
        removeMusic()
        source = uri to name
        musicJob = viewModelScope.launch {
            readingSong = true
            musicProgress = 0f
            val o = try {
                withContext(Dispatchers.IO) { MusicDecoder.overview(context, uri, onProgress = { musicProgress = it }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                source = null
                musicError = Strings.t(R.string.slide_music_failed, e.message ?: e.javaClass.simpleName)
                return@launch
            } finally {
                readingSong = false
                musicProgress = null
            }
            if (store != null && !store.isInstalled(ModelPacks.BEAT)) pendingOverview = o else analyse(o)
        }
    }

    fun downloadBeatModel() {
        musicError = null
        downloads?.start(ModelPacks.BEAT)
    }

    fun removeMusic() {
        musicJob?.cancel()
        musicJob = null
        music = null
        source = null
        pendingOverview = null
        musicProgress = null
        readingSong = false
        musicError = null
    }

    private fun musicFile(context: Context): File = File(context.cacheDir, "slideshow_music.pcm")

    private fun analyse(o: MusicOverview) {
        val r = runner ?: return
        val (uri, name) = source ?: return
        musicJob?.cancel()
        pendingOverview = null
        musicError = null
        musicJob = viewModelScope.launch {
            musicProgress = 0f
            try {
                val (beats, downs) = BeatTracker.track(r, o.mono, o.monoRate) { musicProgress = it }
                val total = minOf(o.seconds, MusicDecoder.MAX_ANALYSE_SECONDS.toFloat())
                music = SlideMusic(uri, name, o, beats, downs, MusicTrim.default(total, length))
                source = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                music = null
                source = null
                musicError = Strings.t(R.string.slide_music_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                musicProgress = null
            }
        }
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
        val plan = plan(fps)
        val song = music
        val file = File(context.cacheDir, if (gif) "slideshow.tmp.gif" else "slideshow.tmp.mp4")
        // Only the current and next photo are needed at a time, so at most three full-size decodes are kept.
        val cache = LinkedHashMap<Int, Bitmap?>()
        fun photo(i: Int): Bitmap? = cache.getOrPut(i) {
            while (cache.size >= 3) cache.remove(cache.keys.first())
            val path = list[i]
            val pv = previews[path] ?: return@getOrPut null
            // Large enough for the cover fit and the zoom of this frame size.
            val need = ceil(max(pv.width, pv.height) * max(w.toFloat() / pv.width, h.toFloat() / pv.height) * MAX_ZOOM).toInt().coerceIn(256, 4096)
            runCatching { runBlocking { ImageIO.decode(path, need) } }.getOrNull() ?: pv
        }
        val frame = createBitmap(w, h)
        val canvas = Canvas(frame)
        val render = { f: Int, out: IntArray ->
            SlideshowFrame.draw(canvas, w.toFloat(), h.toFloat(), plan.layersAt(f), ::photo)
            frame.getPixels(out, 0, w, 0, 0, w, h)
            BeatFxPixels.apply(out, w, h, plan.fxAt(f))
        }
        try {
            if (gif) {
                val pixels = IntArray(w * h)
                file.outputStream().buffered().use { out ->
                    val enc = GifEncoder(out, w, h)
                    for (f in 0 until plan.frameCount) {
                        if (cancelRequested) break
                        render(f, pixels)
                        enc.addFrame(pixels, 100 / fps, dither)
                        progress = (f + 1).toFloat() / plan.frameCount
                    }
                    enc.finish()
                }
            } else {
                // The chosen part of the song is decoded only now, for the sound track.
                val audio = song?.let { m ->
                    // The video ends on a beat near the chosen length, so it can run slightly past the part: decode enough.
                    val clip = MusicDecoder.decode(context, m.uri, musicFile(context), m.window.start, maxOf(m.window.length, plan.frameCount.toFloat() / fps + 0.1f)) { cancelRequested }
                    MusicTrack.encode(clip, plan.frameCount.toFloat() / fps) { cancelRequested }
                }
                Mp4Slideshow.encode(file, w, h, fps, plan.frameCount, render, onProgress = { progress = it }, cancelled = { cancelRequested }, audio = audio)
            }
            if (cancelRequested) return@withContext null
            val name = "lumen_slideshow_${System.currentTimeMillis()}"
            if (gif) ImageIO.saveFileToGallery(context, file, name, "image/gif", "gif", video = false)
            else ImageIO.saveFileToGallery(context, file, name, "video/mp4", "mp4", video = true)
            w to h
        } catch (e: IllegalStateException) {
            if (cancelRequested) null else throw e
        } finally {
            file.delete()
            musicFile(context).delete()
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
        /** Largest zoom any plan draws (Ken Burns 1.12, beat punch 1.1), so photos are decoded big enough. */
        private const val MAX_ZOOM = 1.12f
        val VIDEO_SIDES = listOf(1280, 1920)
        val GIF_SIDES = listOf(320, 480)
        val RATIOS = SlideshowLook.RATIOS
    }
}
