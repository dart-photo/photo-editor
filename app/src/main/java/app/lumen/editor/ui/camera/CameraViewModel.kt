package app.lumen.editor.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.R
import app.lumen.editor.camera.FaceFxDraw
import app.lumen.editor.camera.FaceFx
import app.lumen.editor.camera.CameraLook
import app.lumen.editor.camera.CameraLooks
import app.lumen.editor.camera.CameraRatio
import app.lumen.editor.camera.FaceSticker
import app.lumen.editor.camera.FaceStickers
import app.lumen.editor.camera.StickerManifest
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.FaceStore
import app.lumen.editor.data.ModelDownloader
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.data.StickerAssets
import app.lumen.editor.engine.LayerRenderer
import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceDetector
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max

/**
 * Camera screen state (10 §10.3): the look (preset, filter, effect, live beauty, ratio, face sticker, which camera),
 * timer and 4-shot booth, the face-sticker pack, and turning captures into drafts. A single photo opens in the editor
 * with everything editable (colour as values, beauty as face edits, stickers as picture layers); a booth of four
 * photos, each baked with its look and stickers, opens as a 2 × 2 collage.
 */
class CameraViewModel(
    private val store: DraftStore,
    private val faceDetector: FaceDetector?,
    private val faceStore: FaceStore?,
    private val stickers: StickerAssets? = null,
    private val downloads: ModelDownloader? = null,
    val modelStore: app.lumen.editor.data.ModelStore? = null,
    presetStore: app.lumen.editor.data.PresetStore? = null,
    lutStore: app.lumen.editor.data.LutStore? = null,
) : ViewModel() {
    /** The user's own photo presets ("Của tôi") and imported filters, offered in the camera like the built-in ones. */
    val myPresets: List<app.lumen.editor.data.Preset> = runCatching { presetStore?.list().orEmpty() }.getOrDefault(emptyList())
    val userLuts: List<app.lumen.editor.data.LutStore.Entry> = runCatching { lutStore?.list().orEmpty() }.getOrDefault(emptyList())
    /** "Bố cục thông minh": live composition mask, score and framing tips over the preview. */
    var coach by mutableStateOf(false); private set
    /** Active composition mask mode (Auto / Portrait / Landscape / Subject). */
    var coachMode by mutableStateOf(app.lumen.editor.camera.CompositionCoach.Mode.Auto); private set
    /** The pose model (pack "pose") is on the device. */
    var poseReady by mutableStateOf(modelStore?.isInstalled(ModelPacks.POSE) == true); private set

    fun toggleCoach() { coach = !coach }
    fun chooseCoachMode(mode: app.lumen.editor.camera.CompositionCoach.Mode) { coachMode = mode }
    fun downloadPose() { downloads?.start(ModelPacks.POSE) }
    var look by mutableStateOf(CameraLook()); private set
    var saving by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    /** Seconds before the shutter fires: 0 (off), 3 or 10. */
    var timer by mutableStateOf(0); private set
    var booth by mutableStateOf(false); private set
    /** Seconds left on the running timer, or null. */
    var countdown by mutableStateOf<Int?>(null)
    /** Booth photos taken so far (baked), source paths. */
    var boothShots by mutableStateOf<List<String>>(emptyList()); private set

    var stickerManifest by mutableStateOf<StickerManifest?>(null); private set
    val stickersInstalled: Boolean get() = stickerManifest != null

    init {
        refreshStickers()
        downloads?.let { d ->
            viewModelScope.launch {
                d.outcomes.collect { o ->
                    if (o.pack.id == ModelPacks.POSE.id) {
                        if (o is ModelDownloader.Outcome.Installed) poseReady = true
                        else if (o is ModelDownloader.Outcome.Failed) error = app.lumen.editor.ui.common.downloadFailureMessage(o)
                        return@collect
                    }
                    if (o.pack.id != ModelPacks.STICKERS.id) return@collect
                    when (o) {
                        is ModelDownloader.Outcome.Installed -> { error = null; refreshStickers() }
                        is ModelDownloader.Outcome.Corrupt -> error = Strings.t(R.string.pack_download_corrupt)
                        is ModelDownloader.Outcome.Failed -> error = app.lumen.editor.ui.common.downloadFailureMessage(o)
                        is ModelDownloader.Outcome.Cancelled -> Unit
                    }
                }
            }
        }
    }

    val downloadProgress get() = downloads?.progress

    fun refreshStickers() {
        viewModelScope.launch { stickerManifest = withContext(Dispatchers.IO) { stickers?.takeIf { it.installed }?.manifest() } }
    }

    fun downloadStickers() {
        downloads?.start(ModelPacks.STICKERS)
    }

    fun stickerBitmap(name: String): Bitmap? = stickers?.bitmap(name)

    fun setPreset(id: String?) { look = look.copy(presetId = id, userPreset = myPresets.firstOrNull { it.id == id }) }
    fun setPresetStrength(v: Float) { look = look.copy(presetStrength = v.coerceIn(0f, 1f)) }
    fun setFilterStrength(v: Float) { look = look.copy(filterStrength = v.coerceIn(0f, 1f)) }
    fun setFilter(id: String) { look = look.copy(filterId = id) }
    fun setEffect(id: String) { look = look.copy(effectId = id) }
    fun setEffectAmount(v: Float) { look = look.copy(effectAmount = v.coerceIn(0f, 1f)) }
    fun setSmooth(v: Float) { look = look.copy(smooth = v.coerceIn(0f, 1f)) }
    fun setBright(v: Float) { look = look.copy(bright = v.coerceIn(0f, 1f)) }
    fun setSticker(id: String?) { look = look.copy(stickerId = id) }
    fun setFaceFx(id: String) { look = look.copy(faceFx = if (id in FaceFx.ALL) id else FaceFx.NONE) }
    fun flip() { look = look.copy(front = !look.front) }
    fun nextRatio() { look = look.copy(ratio = CameraRatio.entries[(look.ratio.ordinal + 1) % CameraRatio.entries.size]) }
    fun nextTimer() { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 } }
    fun toggleBooth() { booth = !booth; boothShots = emptyList() }
    fun clearError() { error = null }
    fun showError(message: String) { error = message }

    private fun sticker(): FaceSticker? = look.stickerId?.let { id -> stickerManifest?.stickers?.firstOrNull { it.id == id } }

    private suspend fun encode(photo: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        ByteArrayOutputStream().also { photo.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }

    /**
     * Saves the upright [photo] (already rotated, not mirrored) as a new draft's source, finds faces for the beauty
     * edits and stickers, and calls [onDone] with the draft id. [photo] is recycled here.
     */
    fun onCaptured(photo: Bitmap, onDone: (String) -> Unit) {
        if (saving) { photo.recycle(); return }
        saving = true
        val captured = look
        val sticker = sticker()
        viewModelScope.launch {
            try {
                val path = store.importBytes(encode(photo))
                val wantFaces = sticker != null || captured.smooth > 0f || captured.bright > 0f || captured.presetId != null || captured.faceFx != FaceFx.NONE
                val faces = if (wantFaces) detect(photo) else emptyList()
                val faceId = if (faces.isNotEmpty()) withContext(Dispatchers.IO) { faceStore?.save(faces) } else null
                var edit = CameraLooks.draftState(captured, photo.width.toFloat() / photo.height, faceId, faces.size)
                val sources = mutableListOf(path)
                if (captured.faceFx != FaceFx.NONE && faces.isNotEmpty()) {
                    // Wrinkles / rosy cheeks as one picture layer over the whole photo, so they can be erased or removed.
                    val marks = withContext(Dispatchers.Default) { marksLayerPng(captured.faceFx, faces, photo.width, photo.height, edit.crop) }
                    if (marks != null) {
                        val src = store.importBytes(marks)
                        edit = edit.copy(layers = edit.layers + app.lumen.editor.model.ImageLayer(id = UUID.randomUUID().toString(), source = src, cx = 0.5f, cy = 0.5f, scale = 1f))
                        sources += src
                    }
                }
                if (sticker != null && faces.isNotEmpty()) {
                    // Each sticker picture is copied into the draft's sources, so the draft stays self-contained.
                    val copies = HashMap<String, String>()
                    for (part in sticker.parts) {
                        if (part.file in copies) continue
                        val bytes = withContext(Dispatchers.IO) { stickers?.file(part.file)?.readBytes() } ?: continue
                        copies[part.file] = store.importBytes(bytes)
                    }
                    val layers = FaceStickers.layers(sticker, faces.map { it.points }, photo.width, photo.height, edit.crop, { copies[it] ?: "" }) { UUID.randomUUID().toString() }
                        .filter { it.source.isNotEmpty() }
                    edit = edit.copy(layers = edit.layers + layers)
                    sources += copies.values
                }
                val draft = Draft(id = store.newId(), kind = DraftKind.Edit, sources = sources.distinct(), edit = edit)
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

    /**
     * Booth: [baked] is one photo already rendered with the look (colour, effect, beauty, ratio, mirror) by the camera's
     * GL view; its stickers are drawn on here. After the fourth, a 2 × 2 collage draft opens via [onDone]. [baked] is
     * recycled here.
     */
    fun onBoothShot(baked: Bitmap, onDone: (String) -> Unit) {
        val sticker = sticker()
        val captured = look
        saving = true
        viewModelScope.launch {
            try {
                if (captured.faceFx != FaceFx.NONE) {
                    // The baked photo already has the face warp (GL view); its wrinkles / cheeks are drawn on here.
                    val faces = detect(baked)
                    if (faces.isNotEmpty()) withContext(Dispatchers.Default) {
                        val canvas = android.graphics.Canvas(baked)
                        for (f in faces) FaceFxDraw.draw(canvas, FaceFx.marks(captured.faceFx, f.points, baked.width, baked.height), 1f) { x, y -> x to y }
                    }
                }
                if (sticker != null) {
                    // The baked photo is already mirrored for the front camera: find faces on it as it is.
                    val faces = detect(baked)
                    if (faces.isNotEmpty()) withContext(Dispatchers.Default) {
                        val layers = FaceStickers.layers(sticker, faces.map { it.points }, baked.width, baked.height, app.lumen.editor.model.CropState(), { name ->
                            stickers?.file(name)?.path ?: ""
                        }) { UUID.randomUUID().toString() }
                        val canvas = android.graphics.Canvas(baked)
                        LayerRenderer.draw(canvas, baked.width.toFloat(), baked.height.toFloat(), layers) { p -> BitmapFactory.decodeFile(p) }
                    }
                }
                val path = store.importBytes(encode(baked))
                val shots = boothShots + path
                boothShots = shots
                if (shots.size >= BOOTH_SHOTS) {
                    val template = CollageTemplates.forCount(BOOTH_SHOTS).first()
                    val aspect = captured.ratio.aspect
                    val collage = CollageState(templateId = template.id, root = template.root, images = shots.map { CellImage(it) })
                        .let { if (aspect != null && aspect < 1f) it.copy(aspectW = 3, aspectH = 4) else it }
                    val draft = Draft(id = store.newId(), kind = DraftKind.Collage, sources = shots, collage = collage)
                    store.save(draft)
                    boothShots = emptyList()
                    onDone(draft.id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.cam_capture_failed, e.message ?: e.javaClass.simpleName)
            } finally {
                baked.recycle()
                saving = false
            }
        }
    }

    /** The face effect's marks for [faces] drawn in output space (after [crop]) as a transparent PNG, or null. */
    private fun marksLayerPng(fx: String, faces: List<Face>, w: Int, h: Int, crop: app.lumen.editor.model.CropState): ByteArray? {
        val (outW, outH) = app.lumen.editor.engine.Geometry.outputSize(w, h, crop)
        if (outW <= 0 || outH <= 0) return null
        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = android.graphics.Canvas(bmp)
            for (f in faces) FaceFxDraw.draw(canvas, FaceFx.marks(fx, f.points, w, h), outW.toFloat() / (w * (crop.right - crop.left)).coerceAtLeast(1f)) { x, y ->
                val (ox, oy) = app.lumen.editor.engine.Geometry.sourceToOutput(x / w, y / h, w, h, crop)
                ox * outW to oy * outH
            }
            java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally {
            bmp.recycle()
        }
    }

    /** Faces on a copy at most 1600 px long (landmarks are in uv, so the size does not matter for the result). */
    private suspend fun detect(photo: Bitmap): List<Face> {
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
            emptyList() // no beauty or stickers is better than no photo
        } finally {
            if (small !== photo) small.recycle()
        }
    }

    companion object {
        const val BOOTH_SHOTS = 4
        private const val MAX_DETECT = 1600
    }
}
