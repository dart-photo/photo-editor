package app.lumen.editor.ui.editor

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.ImageIO
import app.lumen.editor.model.EditState
import app.lumen.editor.model.History
import kotlinx.coroutines.launch

/**
 * Live state vs. committed state: sliders update [state] continuously (preview only);
 * [commit] records an undo step and autosaves the draft.
 */
class EditorViewModel(private val store: DraftStore, private val draftId: String) : ViewModel() {

    private var draft: Draft? = null
    private var history = History(EditState())

    var state by mutableStateOf(EditState()); private set
    var preview by mutableStateOf<Bitmap?>(null); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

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
            preview = runCatching { ImageIO.decode(d.sources.first(), PREVIEW_MAX_SIDE) }
                .onFailure { error = "Không đọc được ảnh: ${it.message}" }
                .getOrNull()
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

    /** Decoded bitmap for an image layer; filled in by the layers track. */
    fun layerBitmap(path: String): Bitmap? = null

    suspend fun loadFullRes(maxSide: Int): Bitmap = ImageIO.decode(draft!!.sources.first(), maxSide)

    suspend fun saveThumbnail(bitmap: Bitmap) = store.saveThumbnail(draftId, bitmap)

    private fun afterChange() {
        canUndo = history.canUndo
        canRedo = history.canRedo
        val d = draft ?: return
        val updated = d.copy(edit = history.current)
        draft = updated
        viewModelScope.launch { store.save(updated) }
    }

    companion object {
        const val PREVIEW_MAX_SIDE = 2048
    }
}
