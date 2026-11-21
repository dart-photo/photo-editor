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
import app.lumen.editor.engine.DenoiseBitmap
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.model.EditState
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
) : ViewModel() {

    var items by mutableStateOf(paths.take(BatchPlan.MAX_PHOTOS).map { BatchItem(it) }); private set
    var presetList by mutableStateOf<List<Preset>>(emptyList()); private set
    var useClipboard by mutableStateOf(EditClipboard.hasContent); private set
    var selectedPreset by mutableStateOf<String?>(null); private set
    var running by mutableStateOf(false); private set
    var finished by mutableStateOf(false); private set

    private var job: Job? = null

    init {
        viewModelScope.launch { presetList = withContext(Dispatchers.IO) { presets.list() } }
    }

    val canStart: Boolean get() = !running && !finished && recipe() != null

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
        val state = BatchPlan.stateFor(recipe() ?: return)
        val appContext = context.applicationContext
        running = true
        job = viewModelScope.launch {
            try {
                view.setState(state, false)
                for (index in items.indices) {
                    process(appContext, view, options, index, state)
                }
            } finally {
                running = false
                finished = true
            }
        }
    }

    private suspend fun process(context: Context, view: PreviewView, options: ExportOptions, index: Int, state: EditState) {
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
            ImageIO.saveToGallery(context, out, "lumen_batch_${System.currentTimeMillis()}_$index", options.format, options.quality)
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
        const val READY_POLL_MS = 100L
        const val READY_TIMEOUT_MS = 5_000L
    }
}
