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
import app.lumen.editor.engine.DecodedMusic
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

/** The song picked for the show and its beats (empty when none was found). */
class SlideMusic(val uri: Uri, val name: String, val decoded: DecodedMusic, val beats: FloatArray, val downbeats: FloatArray) {
    /** Beats per minute from the median beat gap, or null without beats. */
    val bpm: Int? = if (beats.size < 2) null else beats.toList().zipWithNext { a, b -> b - a }.sorted()[(beats.size - 1) / 2].let { (60f / it).roundToInt() }
}

/** Slideshow (10 §10.6, 13 E4): photo order, look and output choices, music with beat sync, and the MP4 / GIF export. */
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
    var seconds by mutableFloatStateOf(2.5f)
    var ratio by mutableStateOf(RATIOS[0])
    /** Index into [VIDEO_SIDES] or [GIF_SIDES], depending on [format]. */
    var sizeIndex by mutableIntStateOf(0)
    var dither by mutableStateOf(true)
    /** Export progress 0..1, null when not exporting. */
    var progress by mutableStateOf<Float?>(null); private set
    @Volatile private var cancelRequested = false

    var music by mutableStateOf<SlideMusic?>(null); private set
    var beatStyle by mutableStateOf(BeatStyle.Mix)
    /** Beat analysis progress 0..1, null when idle. */
    var musicProgress by mutableStateOf<Float?>(null); private set
    var musicError by mutableStateOf<String?>(null); private set
    /** A song waiting for the beat model download (uri, name). */
    var pendingMusic by mutableStateOf<Pair<Uri, String>?>(null); private set
    /** Name of the song being analysed. */
    var analysingName by mutableStateOf<String?>(null); private set
    /** True while the whole song is read for the trim waveform (before the beat analysis). */
    var readingSong by mutableStateOf(false); private set
    /** The picked song (uri, name), kept to re-analyse another part of it. */
    var source by mutableStateOf<Pair<Uri, String>?>(null); private set
    /** Length and loudness of the whole picked song, for the trim tool. */
    var overview by mutableStateOf<MusicOverview?>(null); private set
    /** The part of the song in use (or about to be, once [applyTrim] runs). */
    var trim by mutableStateOf<MusicTrim.Window?>(null)
    private var musicJob: Job? = null

    /** The trim window differs from the part that was analysed. */
    val trimChanged: Boolean get() {
        val m = music ?: return false
        val t = trim ?: return false
        return kotlin.math.abs(m.decoded.startSeconds - t.start) > 0.05f || kotlin.math.abs(m.decoded.seconds - t.length) > 0.1f
    }

    /** The last preset applied; shown as selected while the settings still match it. */
    var presetId by mutableStateOf<String?>(null); private set
    /** Saved presets ("Của tôi"); reloaded after a save, import or delete. */
    var myPresets by mutableStateOf(presetStore?.list().orEmpty()); private set

    fun look() = SlideshowLook(transition, seconds, beatStyle, ratio)

    fun isApplied(p: SlideshowPreset) = presetId == p.id && look() == p.look

    fun applyPreset(p: SlideshowPreset) {
        transition = p.look.transition
        seconds = p.look.seconds.coerceIn(SlideshowLook.MIN_SECONDS, SlideshowLook.MAX_SECONDS)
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
                        is ModelDownloader.Outcome.Installed -> if (pendingMusic != null) analyse()
                        is ModelDownloader.Outcome.Corrupt -> musicError = Strings.t(R.string.pack_download_corrupt)
                        is ModelDownloader.Outcome.Failed -> musicError = app.lumen.editor.ui.common.downloadFailureMessage(o)
                        is ModelDownloader.Outcome.Cancelled -> Unit
                    }
                }
            }
        }
    }

    /** Plain timing, or beat timing once a song is analysed. */
    fun plan(fps: Int = this.fps): SlidePlan {
        val m = music ?: return SlideshowTiming(photos.size, seconds, transition, fps)
        return BeatTiming(photos.size, m.beats, m.downbeats, m.decoded.seconds, seconds, beatStyle, fps)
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

    /**
     * Uses the song at [uri]: reads it whole for the trim waveform, picks its first two minutes, then finds the beat in
     * that part now, or after the beat model is downloaded.
     */
    fun pickMusic(uri: Uri, name: String) {
        val context = appContext ?: return
        removeMusic()
        source = uri to name
        musicJob = viewModelScope.launch {
            readingSong = true
            musicProgress = 0f
            analysingName = name
            try {
                val o = withContext(Dispatchers.IO) { MusicDecoder.overview(context, uri, onProgress = { musicProgress = it }) }
                overview = o
                trim = MusicTrim.default(o.seconds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                source = null
                musicError = Strings.t(R.string.slide_music_failed, e.message ?: e.javaClass.simpleName)
                return@launch
            } finally {
                readingSong = false
                musicProgress = null
                analysingName = null
            }
            if (store != null && !store.isInstalled(ModelPacks.BEAT)) pendingMusic = source else analyse()
        }
    }

    /** Moves the trim window from a range slider's handles. */
    fun setTrimRange(start: Float, end: Float, movedEnd: Boolean) {
        val o = overview ?: return
        trim = MusicTrim.fromRange(start, end, o.seconds, movedEnd)
    }

    /** Finds the beat again in the chosen part of the song. */
    fun applyTrim() {
        if (store != null && !store.isInstalled(ModelPacks.BEAT)) { pendingMusic = source; return }
        analyse()
    }

    fun downloadBeatModel() {
        musicError = null
        downloads?.start(ModelPacks.BEAT)
    }

    fun removeMusic() {
        musicJob?.cancel()
        musicJob = null
        music = null
        pendingMusic = null
        source = null
        overview = null
        trim = null
        musicProgress = null
        readingSong = false
        analysingName = null
        musicError = null
        musicFile()?.delete()
    }

    private fun musicFile(): File? = appContext?.let { File(it.cacheDir, "slideshow_music.pcm") }

    private fun analyse() {
        val context = appContext ?: return
        val r = runner ?: return
        val (uri, name) = source ?: return
        val window = trim ?: MusicTrim.Window(0f, MusicTrim.MAX_SECONDS)
        musicJob?.cancel()
        pendingMusic = null
        musicError = null
        musicJob = viewModelScope.launch {
            musicProgress = 0f
            analysingName = name
            try {
                val decoded = withContext(Dispatchers.IO) {
                    MusicDecoder.decode(context, uri, musicFile()!!, window.start, window.length, onProgress = { musicProgress = 0.3f * it })
                }
                val (beats, downs) = BeatTracker.track(r, decoded.mono, decoded.sampleRate) { musicProgress = 0.3f + 0.7f * it }
                music = SlideMusic(uri, name, decoded, beats, downs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                music = null
                musicError = Strings.t(R.string.slide_music_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                musicProgress = null
                analysingName = null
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
                val audio = song?.let { MusicTrack.encode(it.decoded, plan.frameCount.toFloat() / fps) { cancelRequested } }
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
            frame.recycle()
            progress = null
        }
    }

    override fun onCleared() {
        musicFile()?.delete()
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
