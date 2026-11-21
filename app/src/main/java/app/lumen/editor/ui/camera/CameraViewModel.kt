package app.lumen.editor.ui.camera

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.R
import app.lumen.editor.camera.CameraLook
import app.lumen.editor.camera.CameraLooks
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.FaceStore
import app.lumen.editor.engine.ai.FaceDetector
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Camera screen state (10 §10.3): the look (preset + live beauty + which camera), and turning a capture into a draft
 * that opens in the editor with the same look as editable values (CameraLooks.draftState).
 */
class CameraViewModel(
    private val store: DraftStore,
    private val faceDetector: FaceDetector?,
    private val faceStore: FaceStore?,
) : ViewModel() {
    var look by mutableStateOf(CameraLook()); private set
    var saving by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    fun setPreset(id: String?) { look = look.copy(presetId = id) }
    fun setSmooth(v: Float) { look = look.copy(smooth = v.coerceIn(0f, 1f)) }
    fun setBright(v: Float) { look = look.copy(bright = v.coerceIn(0f, 1f)) }
    fun flip() { look = look.copy(front = !look.front) }
    fun clearError() { error = null }
    fun showError(message: String) { error = message }

    /**
     * Saves the upright [photo] (already rotated, not mirrored) as a new draft's source, finds faces for the beauty
     * edits, and calls [onDone] with the draft id on the main thread. [photo] is recycled here.
     */
    fun onCaptured(photo: Bitmap, onDone: (String) -> Unit) {
        if (saving) { photo.recycle(); return }
        saving = true
        val captured = look
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.Default) {
                    ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
                }
                val path = store.importBytes(bytes)
                val faces = if (captured.smooth > 0f || captured.bright > 0f || captured.presetId != null) detect(photo) else emptyList()
                val faceId = if (faces.isNotEmpty()) withContext(Dispatchers.IO) { faceStore?.save(faces) } else null
                val draft = Draft(
                    id = store.newId(),
                    kind = DraftKind.Edit,
                    sources = listOf(path),
                    edit = CameraLooks.draftState(captured, faceId, faces.size),
                )
                store.save(draft)
                onDone(draft.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.cam_capture_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                photo.recycle()
                saving = false
            }
        }
    }

    /** Faces on a copy at most 1600 px long (landmarks are in uv, so the size does not matter for the result). */
    private suspend fun detect(photo: Bitmap): List<app.lumen.editor.engine.ai.Face> {
        val detector = faceDetector ?: return emptyList()
        val long = max(photo.width, photo.height)
        val small = if (long > MAX_DETECT) {
            val s = MAX_DETECT.toFloat() / long
            withContext(Dispatchers.Default) { Bitmap.createScaledBitmap(photo, (photo.width * s).toInt(), (photo.height * s).toInt(), true) }
        } else photo
        return try {
            detector.detect(small)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList() // no beauty is better than no photo
        } finally {
            if (small !== photo) small.recycle()
        }
    }

    private companion object {
        const val MAX_DETECT = 1600
    }
}
