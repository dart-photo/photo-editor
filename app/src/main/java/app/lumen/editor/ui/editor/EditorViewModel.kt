package app.lumen.editor.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.MaskStore
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.ModelRunner
import app.lumen.editor.data.ImageIO
import app.lumen.editor.model.EditState
import app.lumen.editor.model.History
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.engine.ClonePatch
import app.lumen.editor.model.CloneState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import java.util.UUID

/**
 * Live state vs. committed state: sliders update [state] continuously (preview only);
 * [commit] records an undo step and autosaves the draft.
 */
class EditorViewModel(
    private val store: DraftStore,
    private val draftId: String,
    private val masks: MaskStore? = null,
    private val models: ModelRunner? = null,
) : ViewModel() {

    private var draft: Draft? = null
    private var history = History(EditState())

    var state by mutableStateOf(EditState()); private set
    var preview by mutableStateOf<Bitmap?>(null); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    /** Refined cutout mask (MaskRefine.compose of the stored AI mask) for the renderer and overlay; null until the model has run. */
    var cutoutMask by mutableStateOf<Mask?>(null); private set
    var cutoutBusy by mutableStateOf(false); private set

    /** Runs the model for [mode] ("subject" | "portrait") on the preview, saves the mask and records it in state.cutout as one step. Task 1. */
    fun runCutout(mode: String) {
    }

    // Unpatched decode; never mutated so undo is just re-patching from it.
    private var original: Bitmap? = null
    private var patchedFor: CloneState? = null
    private var patchJob: Job? = null

    init {
        viewModelScope.launch {
            val d = store.load(draftId)
            if (d == null) {
                error = "Không tìm thấy bản nháp"
                return@launch
            }
            draft = d
            history = History(d.edit ?: EditState())
            state = history.current
            original = runCatching { ImageIO.decode(d.sources.first(), PREVIEW_MAX_SIDE) }
                .onFailure { error = "Không đọc được ảnh: ${it.message}" }
                .getOrNull()
            preview = original
            refreshPreview()
        }
    }

    fun update(transform: (EditState) -> EditState) {
        state = transform(state)
    }

    fun commit() {
        if (history.commit(state)) afterChange()
    }

    /** Update and commit in one step (buttons, chips). */
    fun applyStep(transform: (EditState) -> EditState) {
        update(transform)
        commit()
    }

    fun undo() {
        history.undo()?.let { state = it; afterChange() }
    }

    fun redo() {
        history.redo()?.let { state = it; afterChange() }
    }

    /** Drops uncommitted slider movement (e.g. cancelled gesture). */
    fun revert() {
        state = history.current
    }

    private val layerBitmaps = HashMap<String, Bitmap?>()

    /** Decoded bitmap for an image layer, cached; long side <= 1024 to keep the preview light. */
    fun layerBitmap(path: String): Bitmap? {
        if (layerBitmaps.containsKey(path)) return layerBitmaps[path]
        val bmp = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > LAYER_MAX_SIDE) sample *= 2
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
        layerBitmaps[path] = bmp
        return bmp
    }

    /** Imports a picked image into the draft and adds it as a layer; returns the new layer id. */
    suspend fun addImageLayer(uri: Uri): String {
        val path = store.importSource(uri)
        val id = UUID.randomUUID().toString()
        applyStep { it.copy(layers = it.layers + ImageLayer(id = id, source = path)) }
        return id
    }

    /** Full-resolution source with committed clone strokes applied. */
    suspend fun loadFullRes(maxSide: Int): Bitmap {
        val full = ImageIO.decode(draft!!.sources.first(), maxSide)
        val clone = history.current.clone
        if (clone.strokes.isEmpty()) return full
        val patched = withContext(Dispatchers.Default) { ClonePatch.apply(full, clone) }
        if (patched !== full) full.recycle()
        return patched
    }

    suspend fun saveThumbnail(bitmap: Bitmap) = store.saveThumbnail(draftId, bitmap)

    private fun afterChange() {
        canUndo = history.canUndo
        canRedo = history.canRedo
        refreshPreview()
        val d = draft ?: return
        // Keep every image a layer still uses next to the base photo so the draft stays self-contained.
        val layerSources = history.current.layers.filterIsInstance<ImageLayer>().map { it.source }
        val updated = d.copy(edit = history.current, sources = (listOf(d.sources.first()) + layerSources).distinct())
        draft = updated
        viewModelScope.launch { store.save(updated) }
    }

    /** Re-patches the preview from the original whenever the committed clone strokes differ from what is shown. */
    private fun refreshPreview() {
        val base = original ?: return
        val clone = history.current.clone
        if (clone == patchedFor) return
        patchedFor = clone
        patchJob?.cancel()
        if (clone.strokes.isEmpty()) { preview = base; return }
        patchJob = viewModelScope.launch {
            val patched = withContext(Dispatchers.Default) { ClonePatch.apply(base, clone) }
            preview = patched
        }
    }

    companion object {
        const val PREVIEW_MAX_SIDE = 2048
        private const val LAYER_MAX_SIDE = 1024
    }
}
