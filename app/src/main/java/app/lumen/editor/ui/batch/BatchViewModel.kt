package app.lumen.editor.ui.batch

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.data.BatchItem
import app.lumen.editor.data.BatchPlan
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.EditClipboard
import app.lumen.editor.data.ExportOptions
import app.lumen.editor.data.ImageIO
import app.lumen.editor.data.Preset
import app.lumen.editor.data.PresetStore
import app.lumen.editor.engine.ColorTransfer
import app.lumen.editor.engine.DenoiseBitmap
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.model.EditState
import app.lumen.editor.model.Watermark
import app.lumen.editor.engine.LayerRenderer
import app.lumen.editor.engine.WatermarkMath
import android.graphics.Canvas
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Applies one recipe to many photos, one at a time, so only one full-size bitmap is alive at once. */
class BatchViewModel(
    @Suppress("unused") private val store: DraftStore,
    private val presets: PresetStore,
    paths: List<String>,
    /** Runs the subject model for "Tách nền" (13 C5); null = the option does nothing. */
    private val models: app.lumen.editor.engine.ai.ModelRunner? = null,
    /** Saved watermarks (13 D5) to stamp on every photo; null = the row is empty. */
    private val watermarks: app.lumen.editor.data.WatermarkStore? = null,
) : ViewModel() {

    var items by mutableStateOf(paths.take(BatchPlan.MAX_PHOTOS).map { BatchItem(it) }); private set
    var presetList by mutableStateOf<List<Preset>>(emptyList()); private set
    var useClipboard by mutableStateOf(EditClipboard.hasContent); private set
    var selectedPreset by mutableStateOf<String?>(null); private set
    var running by mutableStateOf(false); private set
    var finished by mutableStateOf(false); private set
    /** "Theo tông ảnh đầu" (13 A4): every photo is colour-matched to the first one; works with or without a recipe. */
    var matchFirst by mutableStateOf(false); private set
    /** "Tách nền" (13 C5): BatchPlan.CUTOUT_OFF or one of BatchPlan.CUTOUT_CHOICES. */
    var cutout by mutableStateOf(BatchPlan.CUTOUT_OFF); private set
    var markList by mutableStateOf<List<Watermark>>(emptyList()); private set
    /** "Watermark" (13 D5): id of the saved watermark stamped on every photo, or null. */
    var selectedMark by mutableStateOf<String?>(null); private set

    private var job: Job? = null

    init {
        viewModelScope.launch { presetList = withContext(Dispatchers.IO) { presets.list() } }
        viewModelScope.launch { markList = withContext(Dispatchers.IO) { watermarks?.list().orEmpty() } }
    }

    /** Picks a watermark; picking the current one again turns it off. */
    fun chooseMark(id: String) {
        if (running) return
        selectedMark = if (selectedMark == id) null else id
    }

    val canStart: Boolean get() = !running && !finished && (recipe() != null || matchFirst || cutout != BatchPlan.CUTOUT_OFF || selectedMark != null)

    /** Picks a cutout background; picking the current one again turns the cutout off. */
    fun chooseCutout(choice: String) {
        if (running) return
        cutout = if (cutout == choice) BatchPlan.CUTOUT_OFF else choice
    }

    fun toggleMatchFirst() {
        if (running) return
        matchFirst = !matchFirst
    }

    fun chooseClipboard() {
        if (running || !EditClipboard.hasContent) return
        useClipboard = true
        selectedPreset = null
    }

    fun choosePreset(id: String) {
        if (running) return
        useClipboard = false
        selectedPreset = id
    }

    private fun recipe(): EditState? = when {
        useClipboard && EditClipboard.hasContent -> EditClipboard.paste(EditState())
        selectedPreset != null -> presetList.firstOrNull { it.id == selectedPreset }?.let { presets.apply(it, EditState()) }
        else -> null
    }

    private fun mark(index: Int, status: String) {
        items = items.mapIndexed { i, it -> if (i == index) it.copy(status = status) else it }
    }

    fun start(context: Context, view: PreviewView, options: ExportOptions) {
        if (running || finished) return
        val mark = markList.firstOrNull { it.id == selectedMark }
        val state = BatchPlan.stateFor(recipe() ?: (if (matchFirst || cutout != BatchPlan.CUTOUT_OFF || mark != null) EditState() else return))
        val cut = cutout
        val appContext = context.applicationContext
        val match = matchFirst
        running = true
        job = viewModelScope.launch {
            try {
                view.setState(state, false)
                // The logo is decoded once for the whole run; a missing logo leaves the text part only.
                val stamp = mark?.let { m -> Stamp(m, withContext(Dispatchers.IO) { watermarks?.logoFile(m)?.let { f -> runCatching { android.graphics.BitmapFactory.decodeFile(f.path) }.getOrNull() } }) }
                // The first photo's colour statistics; an unreadable first photo just turns matching off.
                val first = if (match) labStats(items.first().path) else null
                for (index in items.indices) {
                    val own = if (first == null) null else if (index == 0) first else labStats(items[index].path)
                    val photoState = if (first != null && own != null) BatchPlan.matchToFirst(state, index, own, first) else state
                    view.setState(photoState, false)
                    process(appContext, view, options, index, photoState, cut, stamp)
                }
            } finally {
                running = false
                finished = true
            }
        }
    }

    private class Stamp(val mark: Watermark, val logo: Bitmap?)

    /** Draws the watermark with the editor's layer renderer, so it looks the same as one inserted in the editor. */
    private fun applyStamp(photo: Bitmap, stamp: Stamp): Bitmap {
        val out = if (photo.isMutable) photo else photo.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val logoKey = "watermark-logo"
        val image: (String) -> Bitmap? = { if (it == logoKey) stamp.logo else null }
        val layers = WatermarkMath.layers(stamp.mark, logoKey.takeIf { stamp.logo != null }, w / h, { UUID.randomUUID().toString() }) {
            LayerRenderer.measure(it, w, h, image)
        }
        LayerRenderer.draw(Canvas(out), w, h, layers, image = image)
        return out
    }

    private suspend fun process(context: Context, view: PreviewView, options: ExportOptions, index: Int, state: EditState, cut: String, stamp: Stamp?) {
        var full: Bitmap? = null
        var out: Bitmap? = null
        try {
            val side = minOf(DECODE_MAX_SIDE, view.renderer.maxTextureSize)
            full = ImageIO.decode(items[index].path, side)
            // Denoise is a CPU pre-filter at the decoded resolution, like the editor's export (DenoiseBitmap).
            val decoded = full
            full = withContext(Dispatchers.Default) { DenoiseBitmap.apply(decoded, state.adjust.denoise) }
            if (full !== decoded) decoded.recycle()
            out = renderWhenReady(view, full, options.maxSide)
            val background = BatchPlan.cutoutBackground(cut)
            if (background != null) {
                // The subject model runs on the finished render, so the mask fits exactly what is saved.
                val runner = models ?: error("cutout unavailable")
                val rendered = out
                val mask = app.lumen.editor.engine.ai.Segmenter.segment(runner, rendered, "subject")
                check(app.lumen.editor.engine.ai.SegmenterMath.coverage(mask.alpha) >= MIN_SUBJECT_COVERAGE) { "no subject" }
                out = withContext(Dispatchers.Default) {
                    val w = rendered.width
                    val h = rendered.height
                    val px = IntArray(w * h)
                    rendered.getPixels(px, 0, w, 0, 0, w, h)
                    val cutPx = app.lumen.editor.engine.BatchCutout.apply(px, w, h, mask, background)
                    Bitmap.createBitmap(cutPx, w, h, Bitmap.Config.ARGB_8888)
                }
                rendered.recycle()
            }
            if (stamp != null) {
                val plain = out
                out = withContext(Dispatchers.Default) { applyStamp(plain, stamp) }
                if (out !== plain) plain.recycle()
            }
            ImageIO.saveToGallery(context, out, "lumen_batch_${System.currentTimeMillis()}_$index", BatchPlan.cutoutFormat(cut, options.format), options.quality)
            mark(index, "done")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // One unreadable photo (or an out-of-memory) must not stop the rest.
            mark(index, "failed")
        } finally {
            // Free native memory now rather than waiting for GC before the next photo.
            full?.recycle()
            out?.recycle()
        }
    }

    private suspend fun labStats(path: String): FloatArray? = runCatching {
        val small = ImageIO.decode(path, STATS_SIDE)
        withContext(Dispatchers.Default) {
            val px = IntArray(small.width * small.height)
            small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
            small.recycle()
            ColorTransfer.stats(px, small.width, small.height)
        }
    }.getOrNull()

    /** The GL surface of a tiny hidden view appears a moment after composition, so retry until it is ready. */
    private suspend fun renderWhenReady(view: PreviewView, full: Bitmap, maxSide: Int): Bitmap {
        var waited = 0L
        while (true) {
            try {
                return view.render(full, maxSide)
            } catch (e: IllegalStateException) {
                if (e.message?.contains("not ready") != true || waited >= READY_TIMEOUT_MS) throw e
                delay(READY_POLL_MS)
                waited += READY_POLL_MS
            }
        }
    }

    override fun onCleared() {
        job?.cancel()
    }

    private companion object {
        const val DECODE_MAX_SIDE = 4096
        const val STATS_SIDE = 256
        const val READY_POLL_MS = 100L
        const val READY_TIMEOUT_MS = 5_000L
        // Like the editor's cutout: under 0.5 % of pixels is "no subject", counted as a failed photo.
        const val MIN_SUBJECT_COVERAGE = 0.005f
    }
}
