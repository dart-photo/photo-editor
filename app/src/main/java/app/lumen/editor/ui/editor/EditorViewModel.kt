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
import app.lumen.editor.engine.BokehFieldMath
import app.lumen.editor.engine.ai.DepthEstimator
import app.lumen.editor.model.BokehState
import app.lumen.editor.engine.ai.Mask
import app.lumen.editor.engine.ai.DepthMath
import app.lumen.editor.engine.BokehExtras
import app.lumen.editor.engine.ai.MaskRefine
import app.lumen.editor.engine.ai.ModelRunner
import app.lumen.editor.engine.ai.Segmenter
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.CutoutState
import kotlinx.coroutines.CancellationException
import app.lumen.editor.data.ImageIO
import app.lumen.editor.model.EditState
import app.lumen.editor.model.History
import app.lumen.editor.model.ImageLayer
import app.lumen.editor.engine.ClonePatch
import app.lumen.editor.engine.ObjectRemoval
import app.lumen.editor.model.CloneState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.lumen.editor.engine.FaceMasks
import app.lumen.editor.engine.FaceRender
import app.lumen.editor.engine.FaceWarp
import app.lumen.editor.engine.HairField
import app.lumen.editor.engine.HairFieldMath
import app.lumen.editor.engine.MakeupBake
import app.lumen.editor.engine.MakeupLook
import app.lumen.editor.engine.MakeupRender
import app.lumen.editor.model.Makeup
import app.lumen.editor.engine.ai.Face
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FaceState
import kotlin.math.max
import kotlin.math.roundToInt
import java.util.UUID
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings

/**
 * Live state vs. committed state: sliders update [state] continuously (preview only);
 * [commit] records an undo step and autosaves the draft.
 */
class EditorViewModel(
    private val store: DraftStore,
    private val draftId: String,
    private val masks: MaskStore? = null,
    private val models: ModelRunner? = null,
    private val faceDetector: app.lumen.editor.engine.ai.FaceDetector? = null,
    private val faceStore: app.lumen.editor.data.FaceStore? = null,
    private val hairSegmenter: app.lumen.editor.engine.ai.HairSegmenter? = null,
    private val poseDetector: app.lumen.editor.engine.ai.PoseDetector? = null,
    private val modelStore: app.lumen.editor.data.ModelStore? = null,
    private val patchStore: app.lumen.editor.data.PatchStore? = null,
    /** Downloads missing model packs (app-wide, so a download survives leaving the editor). */
    val downloads: app.lumen.editor.data.ModelDownloader? = null,
) : ViewModel() {

    private var draft: Draft? = null
    private var history = History(EditState())

    var state by mutableStateOf(EditState()); private set
    var preview by mutableStateOf<Bitmap?>(null); private set
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    /** Hides the current message (closed by the user, timed out, or another tool opened). */
    fun clearError() {
        error = null
    }

    /** Refined cutout mask (MaskRefine.compose of the stored AI mask) for the renderer and overlay; null until the model has run. */
    var cutoutMask by mutableStateOf<Mask?>(null); private set
    var cutoutBusy by mutableStateOf(false); private set

    /** Runs the model for [mode] ("subject" | "portrait") on the preview, saves the mask and records it in state.cutout as one step. */
    fun runCutout(mode: String) {
        if (mode == "portrait" && !requirePack(app.lumen.editor.data.ModelPacks.PORTRAIT)) return
        val runner = models
        val store = masks
        val photo = preview
        if (runner == null || store == null || photo == null) {
            error = Strings.t(R.string.core_err_cutout_unavailable)
            return
        }
        if (cutoutBusy) return
        cutoutBusy = true
        viewModelScope.launch {
            try {
                // "auto" (06 §6.1 hasFace): portrait matting when the photo has a face, the salient-subject model otherwise.
                val used = if (mode == "auto") resolveCutoutMode(photo) else mode
                val mask = Segmenter.segment(runner, photo, used)
                if (SegmenterMath.coverage(mask.alpha) < MIN_SUBJECT_COVERAGE) {
                    error = Strings.t(R.string.core_err_no_subject)
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { store.save(mask) }
                baseCache = id to mask
                applyStep { it.copy(cutout = it.cutout.copy(mode = used, maskId = id, strokes = emptyList(), tapPoints = emptyList())) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_cutout_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_err_cutout_oom)
            } finally {
                cutoutBusy = false
            }
        }
    }

    /** Model pack a feature needs but that is not imported yet; the UI shows the import dialog while it is set. */
    var missingPack by mutableStateOf<app.lumen.editor.data.ModelPack?>(null); private set

    /** True when every file of [pack] is available; otherwise asks the UI to offer the import and returns false. */
    fun requirePack(pack: app.lumen.editor.data.ModelPack): Boolean {
        val store = modelStore ?: return true
        if (store.isInstalled(pack)) return true
        missingPack = pack
        return false
    }

    fun dismissMissingPack() {
        missingPack = null
    }

    private val _toasts = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Short confirmations the screen shows as a Toast (they must not stay on the canvas like [error]). */
    val toasts: kotlinx.coroutines.flow.SharedFlow<String> = _toasts

    /** The last pack-download failure shown in [error], so a successful retry can clear it. */
    private var downloadError: String? = null

    init {
        // Report finished pack downloads; a successful one closes the dialog so the user can tap the feature again.
        downloads?.let { d ->
            viewModelScope.launch {
                d.outcomes.collect { o ->
                    if (o is app.lumen.editor.data.ModelDownloader.Outcome.Installed && missingPack?.id == o.pack.id) missingPack = null
                    val ui = packOutcomeUi(
                        o, error, downloadError,
                        installedText = Strings.t(R.string.core_model_installed),
                        failureText = {
                            if (it is app.lumen.editor.data.ModelDownloader.Outcome.Failed) app.lumen.editor.ui.common.downloadFailureMessage(it)
                            else Strings.t(R.string.pack_download_corrupt)
                        },
                    )
                    error = ui.error
                    downloadError = ui.downloadError
                    ui.toast?.let { _toasts.tryEmit(it) }
                }
            }
        }
    }

    /** Starts downloading the pack the dialog is offering. */
    fun downloadMissingPack() {
        val pack = missingPack ?: return
        downloads?.start(pack)
    }

    fun cancelPackDownload() {
        missingPack?.let { downloads?.cancel(it.id) }
    }

    /** AI super-resolution of an export (09 siêu nét); bundled model, so no pack check. */
    suspend fun upscale(bitmap: Bitmap, factor: Int, onTile: () -> Unit = {}): Bitmap {
        val runner = models ?: return bitmap
        return app.lumen.editor.engine.ai.Upscaler.upscale(runner, bitmap, factor) { onTile() }
    }

    var removalBusy by mutableStateOf(false); private set

    /**
     * Removes what [strokes] (SOURCE uv brush, as in the cutout brush) cover with MI-GAN, as one step. Returns false when it
     * did not start (pack missing, busy), so the caller keeps the painted strokes for another try.
     */
    fun removeObject(strokes: List<app.lumen.editor.model.Stroke>): Boolean {
        val runner = models
        val store = patchStore
        val photo = preview
        val selection = removalSelection
        if (runner == null || store == null || photo == null || (strokes.isEmpty() && selection == null)) return false
        if (!requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return false
        if (removalBusy) return false
        removalBusy = true
        viewModelScope.launch {
            try {
                val hole = withContext(Dispatchers.Default) {
                    val a = ByteArray(photo.width * photo.height)
                    for (st in strokes) MaskRefine.stamp(a, photo.width, photo.height, st.copy(brush = "solid"))
                    if (selection != null) {
                        val sel = app.lumen.editor.engine.RemovalMath.holeFromMask(selection, photo.width, photo.height)
                        for (i in a.indices) if (sel[i].toInt() != 0) a[i] = 255.toByte()
                    }
                    a
                }
                val result = ObjectRemoval.inpaint(runner, photo, hole)
                if (result == null) {
                    error = Strings.t(R.string.core_remove_nothing)
                    return@launch
                }
                val (bmp, rect) = result
                val id = withContext(Dispatchers.IO) { store.save(bmp) }
                val patch = app.lumen.editor.model.RemovalPatch(id, rect[0], rect[1], rect[2], rect[3])
                applyStep { it.copy(removal = it.removal.copy(patches = it.removal.patches + patch)) }
                clearRemovalSelection()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_remove_failed, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_remove_failed, "OOM")
            } finally {
                removalBusy = false
            }
        }
        return true
    }

    // Smart removal (spec 13 C1, C2). Screen state like the pending brush strokes, not an undo step; masks are in source uv.
    /** What "Xoá" will remove besides the brush strokes: union of the bystander mask and the tap mask (null = nothing). */
    var removalSelection by mutableStateOf<app.lumen.editor.engine.ai.Mask?>(null); private set
    /** Tap prompts (u, v, label) of the current tap mask, drawn as dots. */
    var removalPoints by mutableStateOf<List<Float>>(emptyList()); private set
    private var removalTapMask: app.lumen.editor.engine.ai.Mask? = null
    private var removalPeople: app.lumen.editor.engine.ai.Mask? = null

    private fun updateRemovalSelection() {
        val a = removalPeople
        val b = removalTapMask
        removalSelection = if (a != null && b != null) app.lumen.editor.engine.RemovalMath.unionMasks(a, b) else a ?: b
    }

    fun clearRemovalSelection() {
        removalPoints = emptyList()
        removalTapMask = null
        removalPeople = null
        removalSelection = null
    }

    /** Adds a tap prompt at source uv ([u], [v]) — [keep] false subtracts — and re-decodes all tap prompts with MobileSAM. */
    fun removalTap(u: Float, v: Float, keep: Boolean) {
        val points = removalPoints + listOf(u, v, if (keep) 1f else 0f)
        // SAM with only remove points returns an arbitrary mask; a subtract tap without keep points can only drop a person.
        if (!app.lumen.editor.engine.RemovalMath.hasKeepPoint(points)) {
            val people = removalPeople
            if (people == null || !app.lumen.editor.engine.RemovalMath.maskHit(people, u, v)) {
                error = Strings.t(R.string.core_rm_subtract_needs_keep)
                return
            }
            runRemovalSam { runner, photo ->
                removalPeople = app.lumen.editor.engine.RemovalMath.subtractMask(people, samMask(runner, photo, listOf(u, v, 1f)))
                updateRemovalSelection()
            }
            return
        }
        runRemovalSam { runner, photo ->
            val mask = samMask(runner, photo, points)
            if (SegmenterMath.coverage(mask.alpha) < MIN_TAP_COVERAGE) {
                error = Strings.t(R.string.core_tap_select_nothing)
                return@runRemovalSam
            }
            removalTapMask = mask
            removalPoints = points
            updateRemovalSelection()
        }
    }

    /** Selects every person smaller than the main face (spec 13 C2): two SAM prompts per bystander, masks combined. */
    fun findBystanders() {
        val detector = faceDetector
        if (detector == null) {
            error = Strings.t(R.string.core_err_face_unavailable)
            return
        }
        runRemovalSam { runner, photo ->
            // Always detect on the current photo: the face tool's list is not refreshed after a removal.
            val found = detector.detect(photo)
            val prompts = app.lumen.editor.engine.RemovalMath.bystanderPrompts(found)
            if (prompts.isEmpty()) {
                error = Strings.t(R.string.core_rm_no_bystanders)
                return@runRemovalSam
            }
            var people: app.lumen.editor.engine.ai.Mask? = null
            for (p in prompts) {
                val m = samMask(runner, photo, p)
                people = people?.let { app.lumen.editor.engine.RemovalMath.unionMasks(it, m) } ?: m
            }
            removalPeople = people
            updateRemovalSelection()
            error = Strings.t(R.string.core_rm_bystanders_found, prompts.size)
        }
    }

    private fun runRemovalSam(block: suspend (app.lumen.editor.engine.ai.ModelRunner, Bitmap) -> Unit) {
        if (!requirePack(app.lumen.editor.data.ModelPacks.SAM)) return
        val runner = models
        val photo = preview
        if (runner == null || photo == null) {
            error = Strings.t(R.string.core_tap_select_unavailable)
            return
        }
        if (removalBusy) return
        removalBusy = true
        viewModelScope.launch {
            try {
                block(runner, photo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_tap_select_failed, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_tap_select_failed, "OOM")
            } finally {
                removalBusy = false
            }
        }
    }

    var retouchBusy by mutableStateOf(false); private set

    /** One-tap red-eye fix (spec 13 B1): one patch per eye that had red pixels, replacing earlier red-eye patches. */
    fun fixRedEyes() = runRetouch("redeye", R.string.core_redeye_none) { px, w, h, list ->
        val out = ArrayList<Pair<IntArray, IntArray>>()
        for (f in list) for (right in listOf(false, true)) {
            val (cx, cy, r) = app.lumen.editor.engine.RetouchMath.irisCircle(f, right, w, h).let { Triple(it[0], it[1], it[2]) }
            if (r <= 0f) continue
            val rect = intArrayOf(
                // fixRedEye searches 1.6 × the iris radius; the patch must hold that whole disc.
                kotlin.math.floor(cx - 1.6f * r - 2f).toInt().coerceIn(0, w - 1), kotlin.math.floor(cy - 1.6f * r - 2f).toInt().coerceIn(0, h - 1),
                kotlin.math.ceil(cx + 1.6f * r + 2f).toInt().coerceIn(1, w), kotlin.math.ceil(cy + 1.6f * r + 2f).toInt().coerceIn(1, h),
            )
            if (rect[2] <= rect[0] || rect[3] <= rect[1]) continue
            val sub = crop(px, w, rect)
            val before = sub.copyOf()
            val allow = app.lumen.editor.engine.RetouchMath.eyeOpening(f, right, rect, w, h)
            val n = app.lumen.editor.engine.RetouchMath.fixRedEye(sub, rect[2] - rect[0], rect[3] - rect[1], cx - rect[0], cy - rect[1], r, allow)
            if (n > 0) out += rect to app.lumen.editor.engine.RetouchMath.changedOnly(before, sub)
        }
        out
    }

    /** One-tap shine reduction (spec 13 B2): one patch per face, replacing earlier shine patches. */
    fun reduceShine() = runRetouch("shine", R.string.core_shine_none) { px, w, h, list ->
        val out = ArrayList<Pair<IntArray, IntArray>>()
        for (f in list) {
            val rect = app.lumen.editor.engine.RetouchMath.faceRect(f, w, h)
            val rw = rect[2] - rect[0]
            val rh = rect[3] - rect[1]
            val sub = crop(px, w, rect)
            val before = sub.copyOf()
            val radius = kotlin.math.max(2, (0.06f * (f.right - f.left) * w).roundToInt())
            val blur = app.lumen.editor.engine.RetouchMath.boxBlur(sub, rw, rh, radius)
            val weight = app.lumen.editor.engine.RetouchMath.shineWeight(f, rect, w, h)
            if (app.lumen.editor.engine.RetouchMath.reduceShine(sub, blur, weight, 0.7f) > 0) {
                out += rect to app.lumen.editor.engine.RetouchMath.changedOnly(before, sub)
            }
        }
        out
    }

    private fun crop(px: IntArray, w: Int, rect: IntArray): IntArray {
        val rw = rect[2] - rect[0]
        val rh = rect[3] - rect[1]
        return IntArray(rw * rh) { i -> px[(rect[1] + i / rw) * w + rect[0] + i % rw] }
    }

    /**
     * Runs a one-tap retouch over the photo WITHOUT the earlier patches of [kind] (the preview already contains them, so a
     * second run would find nothing to fix), saves each (rect px, pixels) as a patch of [kind] and replaces the old ones
     * in one step. [build] gets the ARGB pixels, size and the usable faces.
     */
    private fun runRetouch(kind: String, noneMsg: Int, build: (IntArray, Int, Int, List<app.lumen.editor.engine.ai.Face>) -> List<Pair<IntArray, IntArray>>) {
        val base = original
        val store = patchStore
        val list = faces?.filter { !it.tooSmall }
        if (base == null || store == null || list.isNullOrEmpty()) {
            error = Strings.t(R.string.core_err_find_face_first)
            return
        }
        // Restoration patches are drawn above removal patches, so the retouch would not show; say so instead.
        if (app.lumen.editor.engine.RetouchMath.hiddenByRestore(history.current.restore)) {
            error = Strings.t(R.string.core_retouch_under_restore)
            return
        }
        if (retouchBusy) return
        retouchBusy = true
        viewModelScope.launch {
            try {
                val current = history.current
                val found = withContext(Dispatchers.Default) {
                    val others = current.removal.patches.filter { it.kind != kind }
                    val photo = ObjectRemoval.applyPatches(ClonePatch.apply(denoisedBase(base, current.adjust.denoise), current.clone), others) { store.load(it) }
                    // getPixels fails on hardware bitmaps; copy those.
                    val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
                    val w = src.width
                    val h = src.height
                    val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
                    Triple(build(px, w, h, list), w, h)
                }
                val (results, w, h) = found
                if (results.isEmpty()) {
                    error = Strings.t(noneMsg)
                    return@launch
                }
                val added = withContext(Dispatchers.IO) {
                    results.map { (rect, sub) ->
                        val bmp = Bitmap.createBitmap(sub, rect[2] - rect[0], rect[3] - rect[1], Bitmap.Config.ARGB_8888)
                        val id = store.save(bmp).also { bmp.recycle() }
                        app.lumen.editor.model.RemovalPatch(
                            id, rect[0].toFloat() / w, rect[1].toFloat() / h, rect[2].toFloat() / w, rect[3].toFloat() / h, kind = kind,
                        )
                    }
                }
                applyStep { it.copy(removal = it.removal.copy(patches = app.lumen.editor.engine.RetouchMath.replaceKind(it.removal.patches, kind, added))) }
                error = if (kind == "redeye") Strings.t(R.string.core_redeye_fixed, added.size) else Strings.t(R.string.core_shine_done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_retouch_failed, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_retouch_failed, "OOM")
            } finally {
                retouchBusy = false
            }
        }
    }

    var toneBusy by mutableStateOf(false); private set

    /**
     * Cut-out "Khớp màu với ảnh nền": measures the pasted picture [layerId] (visible pixels only) and the photo around
     * where it sits, and sets the picture's tone to move toward the background at 70 % (one step; strength adjustable).
     */
    fun matchPictureTone(layerId: String) {
        val photo = preview ?: return
        val layer = history.current.layers.firstOrNull { it.id == layerId } as? ImageLayer ?: return
        val picture = layerBitmap(layer.source) ?: return
        if (toneBusy) return
        toneBusy = true
        val crop = history.current.crop
        viewModelScope.launch {
            try {
                val stats = withContext(Dispatchers.Default) {
                    val pw = picture.width
                    val ph = picture.height
                    val src = app.lumen.editor.engine.PictureTone.opaqueStats(IntArray(pw * ph).also { picture.getPixels(it, 0, pw, 0, 0, pw, ph) }, pw, ph)
                        ?: return@withContext null
                    val w = photo.width
                    val h = photo.height
                    val px = IntArray(w * h).also { photo.getPixels(it, 0, w, 0, 0, w, h) }
                    // Layer positions are in the cropped output; map the area around it back onto the photo. A turned
                    // canvas (quarter turns) is not mapped: then the whole photo is the reference.
                    val ref = if (crop.quarterTurns % 4 != 0) {
                        app.lumen.editor.engine.ColorTransfer.stats(px, w, h)
                    } else {
                        val ow = ((crop.right - crop.left) * w).roundToInt().coerceAtLeast(1)
                        val oh = ((crop.bottom - crop.top) * h).roundToInt().coerceAtLeast(1)
                        val r = app.lumen.editor.engine.PictureTone.around(layer, pw.toFloat() / ph, ow, oh)
                        val x0 = (crop.left * w).roundToInt() + r[0]
                        val y0 = (crop.top * h).roundToInt() + r[1]
                        val rw = (r[2] - r[0]).coerceAtMost(w - x0).coerceAtLeast(1)
                        val rh = (r[3] - r[1]).coerceAtMost(h - y0).coerceAtLeast(1)
                        val sub = IntArray(rw * rh) { i -> px[((y0 + i / rw).coerceIn(0, h - 1)) * w + (x0 + i % rw).coerceIn(0, w - 1)] }
                        app.lumen.editor.engine.ColorTransfer.stats(sub, rw, rh)
                    }
                    src to ref
                }
                if (stats == null) {
                    error = Strings.t(R.string.tone_nothing)
                    return@launch
                }
                applyStep { s ->
                    val l = s.layers.firstOrNull { it.id == layerId } as? ImageLayer ?: return@applyStep s
                    s.copy(layers = app.lumen.editor.engine.LayerMath.replace(s.layers, l.copy(tone = app.lumen.editor.model.ColorMatch(stats.first.toList(), stats.second.toList(), TONE_STRENGTH))))
                }
            } finally {
                toneBusy = false
            }
        }
    }

    var copyMakeupBusy by mutableStateOf(false); private set

    /**
     * Copy makeup (13 B9): finds the largest usable face in [reference] (system photo picker, decoded small; recycled here),
     * reads its makeup colours and sets lips, blush, eyeshadow and brows of face [faceIndex] as one step.
     */
    fun copyMakeup(reference: Bitmap, faceIndex: Int) {
        val detector = faceDetector
        if (detector == null || copyMakeupBusy) {
            reference.recycle()
            if (detector == null) error = Strings.t(R.string.core_err_face_unavailable)
            return
        }
        copyMakeupBusy = true
        viewModelScope.launch {
            try {
                // MediaPipe gets its own copy: it may recycle the bitmap it is given.
                val copy = reference.copy(Bitmap.Config.ARGB_8888, false)
                val found = try { detector.detect(copy) } finally { if (!copy.isRecycled) copy.recycle() }
                val face = found.filter { !it.tooSmall }.maxByOrNull { (it.right - it.left) * (it.bottom - it.top) }
                val sample = face?.let { f ->
                    withContext(Dispatchers.Default) {
                        val w = reference.width
                        val h = reference.height
                        val px = IntArray(w * h).also { reference.getPixels(it, 0, w, 0, 0, w, h) }
                        app.lumen.editor.engine.MakeupCopy.measure(px, w, h, f)
                    }
                }
                if (sample == null) {
                    error = Strings.t(R.string.hs_copy_no_face)
                    return@launch
                }
                applyStep { s ->
                    s.copy(face = s.face.copy(edits = app.lumen.editor.ui.editor.tools.withEdit(s.face.edits, faceIndex) {
                        it.copy(makeup = app.lumen.editor.engine.MakeupCopy.apply(it.makeup, sample))
                    }))
                }
                error = Strings.t(R.string.hs_copy_done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.hs_copy_unreadable)
            } finally {
                reference.recycle()
                copyMakeupBusy = false
            }
        }
    }

    var matchBusy by mutableStateOf(false); private set

    /**
     * Colour match (13 A4) to the reference photo [reference] (picked with the system photo picker, decoded small): stores
     * the Lab statistics of the current photo and of the reference in the filter as one step; strength starts at 0.8.
     */
    fun matchColors(reference: Bitmap) {
        val photo = preview ?: return
        if (matchBusy) return
        matchBusy = true
        viewModelScope.launch {
            try {
                val (src, ref) = withContext(Dispatchers.Default) { labStats(photo) to labStats(reference) }
                applyStep { it.copy(filter = it.filter.copy(match = app.lumen.editor.model.ColorMatch(src.toList(), ref.toList(), MATCH_STRENGTH))) }
            } finally {
                matchBusy = false
            }
        }
    }

    private fun labStats(b: Bitmap): FloatArray {
        // Statistics only need a small grid; scale first so a 2048 px preview is not read pixel by pixel.
        val s = minOf(1f, 256f / max(b.width, b.height))
        val small = if (s < 1f) Bitmap.createScaledBitmap(b, max(1, (b.width * s).roundToInt()), max(1, (b.height * s).roundToInt()), true) else b
        val px = IntArray(small.width * small.height)
        small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
        if (small !== b) small.recycle()
        return app.lumen.editor.engine.ColorTransfer.stats(px, small.width, small.height)
    }

    var restoreBusy by mutableStateOf(false); private set

    /** The preview without face restoration (null when there is none), for "hold to compare" in the restore tool. */
    var previewBeforeRestore by mutableStateOf<Bitmap?>(null); private set

    /**
     * Restores every face of the current photo with GFPGAN (pack "face") as one step, replacing earlier restoration (it
     * runs on the photo without it). Faces come from the face tool when detected, else from a fresh detection.
     */
    fun restoreFaces() {
        val runner = models
        val store = patchStore
        val detector = faceDetector
        if (runner == null || store == null || detector == null || preview == null) {
            error = Strings.t(R.string.core_err_face_unavailable)
            return
        }
        if (!requirePack(app.lumen.editor.data.ModelPacks.FACE)) return
        if (restoreBusy) return
        restoreBusy = true
        error = null
        viewModelScope.launch {
            try {
                // Restore from the photo without the current restoration, so a second run does not restore twice.
                val base = original ?: return@launch
                val current = history.current
                val photo = withContext(Dispatchers.Default) {
                    ObjectRemoval.applyPatches(ClonePatch.apply(denoisedBase(base, current.adjust.denoise), current.clone), current.removal.patches) { patchStore?.load(it) }
                }
                val found = faces ?: detector.detect(photo)
                val results = app.lumen.editor.engine.ai.FaceRestorer.restore(runner, photo, found)
                if (results.isEmpty()) {
                    error = Strings.t(R.string.fr_none)
                    return@launch
                }
                val patches = withContext(Dispatchers.IO) {
                    results.map { (bmp, r) -> app.lumen.editor.model.RemovalPatch(store.save(bmp), r[0], r[1], r[2], r[3]).also { bmp.recycle() } }
                }
                applyStep { it.copy(restore = it.restore.copy(patches = patches)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.fr_failed, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.fr_failed, "OOM")
            } finally {
                // The model is ~340 MB; do not keep its session after use.
                withContext(kotlinx.coroutines.NonCancellable) { runner.unload(app.lumen.editor.engine.ai.FaceRestorer.MODEL) }
                restoreBusy = false
            }
        }
    }

    var mosaicBusy by mutableStateOf(false); private set

    /**
     * "Che mặt tự động" (13 C7): one cover rectangle per face, or per face but the largest when [skipLargest], added to the
     * mosaic as one step. Uses the faces the face tool found, else a fresh detection that is not recorded in state.face.
     */
    fun autoMosaicFaces(skipLargest: Boolean) {
        val detector = faceDetector
        val photo = preview
        val known = faces
        if (photo == null || (known == null && detector == null)) {
            error = Strings.t(R.string.core_err_face_unavailable)
            return
        }
        if (mosaicBusy) return
        mosaicBusy = true
        viewModelScope.launch {
            try {
                val found = known ?: detector?.detect(photo).orEmpty()
                if (found.isEmpty()) {
                    error = Strings.t(R.string.tb_mosaic_no_faces)
                    return@launch
                }
                val added = app.lumen.editor.engine.MosaicMask.faceStrokes(found.map { floatArrayOf(it.left, it.top, it.right, it.bottom) }, skipLargest)
                if (added.isNotEmpty()) applyStep { it.copy(mosaic = it.mosaic.copy(strokes = it.mosaic.strokes + added)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_face_unavailable)
            } finally {
                mosaicBusy = false
            }
        }
    }

    // MobileSAM embedding of the current preview (the encoder is the slow part; every tap reuses it).
    private var samCache: Pair<Bitmap, app.lumen.editor.engine.ai.SamEmbedding>? = null

    /** SAM mask for [points] on [photo], encoding [photo] only when it is not the cached one (cutout and removal share it). */
    private suspend fun samMask(runner: app.lumen.editor.engine.ai.ModelRunner, photo: Bitmap, points: List<Float>): app.lumen.editor.engine.ai.Mask {
        val emb = samCache?.takeIf { it.first === photo }?.second
            ?: app.lumen.editor.engine.ai.SamSegmenter.embed(runner, photo).also { samCache = photo to it }
        return app.lumen.editor.engine.ai.SamSegmenter.decode(runner, emb, points)
    }

    /**
     * Tap-to-select (06 §6.1): adds a prompt at source uv ([u], [v]) — [keep] = select, false = remove from the selection —
     * runs MobileSAM and records the result as the cutout mask (mode "tap", brush strokes cleared) in one step.
     */
    fun samTap(u: Float, v: Float, keep: Boolean) {
        // Points left over from an earlier tap selection must not leak into a new one after another mask replaced it.
        val prior = if (state.cutout.mode == "tap") state.cutout.tapPoints else emptyList()
        samRun(prior + listOf(u, v, if (keep) 1f else 0f))
    }

    /** Drops the last tap prompt (none left = no tap mask). */
    fun samUndoPoint() {
        val pts = state.cutout.tapPoints
        if (pts.size < 3) return
        val rest = pts.dropLast(3)
        if (rest.isEmpty()) applyStep { it.copy(cutout = it.cutout.copy(tapPoints = emptyList(), maskId = null)) } else samRun(rest)
    }

    private fun samRun(points: List<Float>) {
        if (!requirePack(app.lumen.editor.data.ModelPacks.SAM)) return
        val runner = models
        val store = masks
        val photo = preview
        if (runner == null || store == null || photo == null) {
            error = Strings.t(R.string.core_tap_select_unavailable)
            return
        }
        if (cutoutBusy) return
        cutoutBusy = true
        viewModelScope.launch {
            try {
                val mask = samMask(runner, photo, points)
                // A tap may pick something small (an eye, a button), so the floor is far below the whole-subject one.
                if (SegmenterMath.coverage(mask.alpha) < MIN_TAP_COVERAGE) {
                    error = Strings.t(R.string.core_tap_select_nothing)
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { store.save(mask) }
                baseCache = id to mask
                applyStep { it.copy(cutout = it.cutout.copy(mode = "tap", maskId = id, strokes = emptyList(), tapPoints = points)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_tap_select_failed, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_tap_select_failed, "OOM")
            } finally {
                cutoutBusy = false
            }
        }
    }

    /** "portrait" when [photo] has a face (faces already found for this draft, or a fresh detection), else "subject". */
    private suspend fun resolveCutoutMode(photo: Bitmap): String {
        // Without the portrait pack "auto" stays on the bundled subject model instead of asking for a download.
        if (modelStore?.isInstalled(app.lumen.editor.data.ModelPacks.PORTRAIT) == false) return "subject"
        if (!faces.isNullOrEmpty()) return "portrait"
        val detector = faceDetector ?: return "subject"
        return runCatching { if (detector.detect(photo).isNotEmpty()) "portrait" else "subject" }.getOrDefault("subject")
    }

    /**
     * Cuts the subject out of another picture (06 §6.2 添加抠图): runs the cutout model on [bitmap] ("auto" picks portrait
     * when it has a face). Null when the model is unavailable or finds nothing.
     */
    suspend fun segmentOther(bitmap: Bitmap, mode: String = "auto"): Mask? {
        val runner = models ?: return null
        val used = if (mode == "auto") resolveOtherMode(bitmap) else mode
        val mask = Segmenter.segment(runner, bitmap, used)
        return mask.takeIf { SegmenterMath.coverage(it.alpha) >= MIN_SUBJECT_COVERAGE }
    }

    private suspend fun resolveOtherMode(bitmap: Bitmap): String {
        if (modelStore?.isInstalled(app.lumen.editor.data.ModelPacks.PORTRAIT) == false) return "subject"
        val detector = faceDetector ?: return "subject"
        return runCatching { if (detector.detect(bitmap).isNotEmpty()) "portrait" else "subject" }.getOrDefault("subject")
    }

    /** Detected faces for state.face.dataId (null = detection has not run), and what the face shader blocks read. */
    var faces by mutableStateOf<List<app.lumen.editor.engine.ai.Face>?>(null); private set
    var faceRender by mutableStateOf<app.lumen.editor.engine.FaceRender?>(null); private set
    var faceBusy by mutableStateOf(false); private set

    /** Detects faces on the preview, saves them and records state.face (dataId + one FaceEdit per face) as one step (Task 1). */
    fun detectFaces() {
        val detector = faceDetector
        val store = faceStore
        val photo = preview
        if (detector == null || store == null || photo == null) {
            error = Strings.t(R.string.core_err_face_unavailable)
            return
        }
        if (faceBusy) return
        faceBusy = true
        viewModelScope.launch {
            try {
                val found = detector.detect(photo)
                if (found.isEmpty()) {
                    error = Strings.t(R.string.core_err_no_face)
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { store.save(found) }
                faceCache = id to found
                applyStep { it.copy(face = FaceState(dataId = id, edits = found.indices.map { i -> FaceEdit(index = i) })) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_face_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_err_face_oom)
            } finally {
                faceBusy = false
            }
        }
    }

    /** Id of the preset last applied ("auto", "builtin:…" or a saved one), for highlighting it in the Preset panel. */
    var lastPreset by mutableStateOf<String?>(null); private set
    var presetBusy by mutableStateOf(false); private set

    /** Detected faces as a FaceState (detecting and saving them first when needed); null when there is no face. */
    private suspend fun ensureFaces(): FaceState? {
        state.face.dataId?.let { return state.face }
        val detector = faceDetector ?: return null
        val store = faceStore ?: return null
        val photo = preview ?: return null
        val found = detector.detect(photo)
        if (found.isEmpty()) return null
        val id = withContext(Dispatchers.IO) { store.save(found) }
        faceCache = id to found
        return FaceState(dataId = id, edits = found.indices.map { i -> FaceEdit(index = i) })
    }

    /** Applies [preset] as one step; finds the faces first when the preset retouches faces and none were detected yet. */
    fun applyPreset(preset: app.lumen.editor.data.Preset) {
        if (presetBusy) return
        if (preset.face == null || state.face.dataId != null) {
            applyStep { app.lumen.editor.data.Presets.apply(preset, it) }
            lastPreset = preset.id
            return
        }
        presetBusy = true
        viewModelScope.launch {
            try {
                val faces = runCatching { ensureFaces() }.getOrNull()
                applyStep { s -> app.lumen.editor.data.Presets.apply(preset, if (faces != null) s.copy(face = faces) else s) }
                lastPreset = preset.id
            } finally {
                presetBusy = false
            }
        }
    }

    /** "Tự động": measures the photo, finds faces, and applies the built-in preset that fits, tuned to this photo. */
    fun autoPreset() {
        val photo = preview ?: return
        if (presetBusy) return
        presetBusy = true
        viewModelScope.launch {
            try {
                val faces = runCatching { ensureFaces() }.getOrNull()
                val p = withContext(Dispatchers.Default) {
                    // Scaling draws through a software canvas, which cannot read hardware bitmaps.
                    val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
                    val small = Bitmap.createScaledBitmap(src, 128, (128f * photo.height / photo.width).toInt().coerceAtLeast(1), true)
                    if (src !== photo) src.recycle()
                    val px = IntArray(small.width * small.height)
                    small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
                    if (small !== photo) small.recycle()
                    app.lumen.editor.data.Presets.auto(px, 128, px.size / 128, hasFaces = faces != null)
                }
                applyStep { s -> app.lumen.editor.data.Presets.apply(p, if (faces != null) s.copy(face = faces) else s) }
                lastPreset = p.id
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.preset_auto_failed, e.message ?: "?")
            } finally {
                presetBusy = false
            }
        }
    }

    // Loaded faces by FaceStore id, so slider drags only redo the mask bake.
    private var faceCache: Pair<String, List<Face>>? = null
    private var faceFor: FaceState? = null
    private var faceJob: Job? = null

    /** Reloads faces for state.face.dataId and rebuilds [faceRender] when state.face changes; cancels a stale bake like the bokeh refresh. */
    private fun refreshFace() {
        // Makeup has its own bake (refreshMakeup), so a makeup change does not redo the masks; only foundation
        // feeds them (it smooths and evens the skin, FaceMasks).
        val f = state.face.let { it.copy(edits = it.edits.map { e -> e.copy(makeup = Makeup(foundation = e.makeup.foundation)) }) }
        if (f == faceFor) return
        faceFor = f
        faceJob?.cancel()
        val id = f.dataId
        if (id == null) {
            faces = null
            faceRender = null
            return
        }
        faceJob = viewModelScope.launch {
            // A missing or damaged file (lost draft data) just means "not detected"; the editor stays usable.
            val list = faceCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { faceStore?.load(id) }?.also { faceCache = id to it }
            if (list == null) {
                faces = null
                faceRender = null
                return@launch
            }
            faces = list
            val photo = preview
            val active = list.indices.any { i -> !list[i].tooSmall && f.edits.any { it.index == i && !isFaceEditNeutral(it) } }
            if (photo == null || !active) {
                faceRender = null
                return@launch
            }
            val aspect = photo.width.toFloat() / max(1, photo.height)
            // Mask grid like Segmenter: long side <= 1024, same proportions as the photo.
            val scale = minOf(1f, FACE_MASK_SIDE.toFloat() / max(photo.width, photo.height))
            val gw = max(1, (photo.width * scale).roundToInt())
            val gh = max(1, (photo.height * scale).roundToInt())
            faceRender = withContext(Dispatchers.Default) {
                val (a, b, c) = FaceMasks.bake(list, f.edits, gw, gh)
                FaceRender(gw, gh, a, b, c, FaceWarp.primitives(list, f.edits, aspect))
            }
        }
    }

    var blemishBusy by mutableStateOf(false); private set

    /** Finds spots of [kind] ("acne" | "mole") on the detected faces and adds one heal stroke per spot, as one undo step. */
    fun removeBlemishes(kind: String) {
        val photo = preview
        val list = faces
        if (photo == null || list.isNullOrEmpty()) {
            error = Strings.t(R.string.core_err_find_face_first)
            return
        }
        if (blemishBusy) return
        blemishBusy = true
        viewModelScope.launch {
            try {
                val existing = state.clone.strokes
                val found = withContext(Dispatchers.Default) {
                    val px = IntArray(photo.width * photo.height)
                    photo.getPixels(px, 0, photo.width, 0, 0, photo.width, photo.height)
                    app.lumen.editor.engine.BlemishMath.detect(px, photo.width, photo.height, list, kind, existing)
                }
                if (found.isEmpty()) {
                    error = Strings.t(if (kind == "mole") R.string.core_err_no_mole else R.string.core_err_no_blemish)
                    return@launch
                }
                applyStep { it.copy(clone = it.clone.copy(strokes = it.clone.strokes + found)) }
                error = Strings.t(if (kind == "mole") R.string.core_blemish_removed_mole else R.string.core_blemish_removed_blemish, found.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_autoremove_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } finally {
                blemishBusy = false
            }
        }
    }

    /** Body reshape displacement (BodyWarp.build of the stored pose + person mask); null when nothing is reshaped. */
    var bodyWarp by mutableStateOf<FloatArray?>(null); private set
    var bodyBusy by mutableStateOf(false); private set

    /** Finds the person on the preview, saves the mask and records pose + mask in state.body as one step (sliders kept). */
    fun detectBody() {
        if (!requirePack(app.lumen.editor.data.ModelPacks.POSE)) return
        val detector = poseDetector
        val store = masks
        val photo = preview
        if (detector == null || store == null || photo == null) {
            error = Strings.t(R.string.core_err_body_unavailable)
            return
        }
        if (bodyBusy) return
        bodyBusy = true
        viewModelScope.launch {
            try {
                val found = detector.detect(photo)
                if (found == null) {
                    error = Strings.t(R.string.core_err_no_person)
                    return@launch
                }
                val (pose, mask) = found
                val id = withContext(Dispatchers.IO) { store.save(mask) }
                bodyMaskCache = id to mask
                applyStep { it.copy(body = it.body.copy(pose = pose.points.toList(), maskId = id)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_body_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_err_body_oom)
            } finally {
                bodyBusy = false
            }
        }
    }

    private var bodyMaskCache: Pair<String, Mask>? = null
    private var bodyFor: Any? = null
    private var bodyJob: Job? = null

    /** Rebuilds [bodyWarp] when the pose, mask or a shape slider changes (the stretch sliders live in the crop). */
    private fun refreshBody() {
        val b = state.body
        val key = b.copy(legsLong = 0f, height = 0f)
        if (key == bodyFor) return
        bodyFor = key
        bodyJob?.cancel()
        val pose = app.lumen.editor.engine.ai.Pose.of(b.pose)
        if (pose == null || !app.lumen.editor.engine.BodyWarp.isActive(b)) { bodyWarp = null; return }
        bodyJob = viewModelScope.launch {
            val id = b.maskId
            val mask = if (id == null) null else bodyMaskCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { bodyMaskCache = id to it }
            val photo = preview ?: return@launch
            val aspect = photo.width.toFloat() / max(1, photo.height)
            bodyWarp = withContext(Dispatchers.Default) { app.lumen.editor.engine.BodyWarp.build(pose, mask, b, aspect) }
        }
    }

    /** Hair field (HairFieldMath.compose of the stored mask + brush) for the renderer; null until the model has run. */
    var hairField by mutableStateOf<HairField?>(null); private set
    var hairBusy by mutableStateOf(false); private set

    /** Runs the hair model on the preview, saves the mask and records it in state.hair as one step (brush strokes cleared). */
    fun runHair() {
        if (!requirePack(app.lumen.editor.data.ModelPacks.HAIR)) return
        val seg = hairSegmenter
        val store = masks
        val photo = preview
        if (seg == null || store == null || photo == null) {
            error = Strings.t(R.string.core_err_hair_unavailable)
            return
        }
        if (hairBusy) return
        hairBusy = true
        viewModelScope.launch {
            try {
                val mask = seg.segment(photo)
                if (SegmenterMath.coverage(mask.alpha) < MIN_HAIR_COVERAGE) {
                    error = Strings.t(R.string.core_err_no_hair)
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { store.save(mask) }
                hairMaskCache = id to mask
                applyStep { it.copy(hair = it.hair.copy(maskId = id, strokes = emptyList())) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_hair_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_err_hair_oom)
            } finally {
                hairBusy = false
            }
        }
    }

    private var hairMaskCache: Pair<String, Mask>? = null
    private var hairFor: Any? = null
    private var hairJob: Job? = null

    /** Hair style displacement (HairStyleWarp.build of the stored mask + brush); null when no style is picked. */
    var hairWarp by mutableStateOf<FloatArray?>(null); private set
    private var hairWarpFor: Any? = null
    private var hairWarpJob: Job? = null

    /** Rebuilds [hairWarp] when the mask, brush, faces, style or style amount change. */
    private fun refreshHairWarp() {
        val h = state.hair
        val key = listOf(h.maskId, h.strokes, state.face.dataId, h.style, h.styleAmount)
        if (key == hairWarpFor) return
        hairWarpFor = key
        hairWarpJob?.cancel()
        val id = h.maskId
        if (id == null || !app.lumen.editor.engine.HairStyleWarp.isActive(h)) { hairWarp = null; return }
        hairWarpJob = viewModelScope.launch {
            val mask = hairMaskCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { hairMaskCache = id to it }
            val photo = preview
            if (mask == null || photo == null) { hairWarp = null; return@launch }
            val faceId = state.face.dataId
            val faceList = if (faceId == null) emptyList() else faceCache?.takeIf { it.first == faceId }?.second
                ?: withContext(Dispatchers.IO) { faceStore?.load(faceId) }?.also { faceCache = faceId to it } ?: emptyList()
            val aspect = photo.width.toFloat() / max(1, photo.height)
            hairWarp = withContext(Dispatchers.Default) { app.lumen.editor.engine.HairStyleWarp.build(mask, h, faceList, aspect) }
        }
    }

    var flyawayBusy by mutableStateOf(false); private set

    /**
     * Flyaway removal (13 B11): finds fine strands in a thin band outside the hair mask and repaints them with MI-GAN (pack
     * "inpaint") as one "flyaway" patch that keeps only the hole pixels, replacing an earlier one. Runs on the photo without
     * earlier flyaway patches, like the one-tap retouches, and is refused under face restoration.
     */
    fun removeFlyaways() {
        val runner = models
        val store = patchStore
        val base = original
        val hair = history.current.hair
        val id = hair.maskId
        if (runner == null || store == null || base == null || id == null) {
            error = Strings.t(R.string.hs_flyaway_unavailable)
            return
        }
        if (app.lumen.editor.engine.RetouchMath.hiddenByRestore(history.current.restore)) {
            error = Strings.t(R.string.core_retouch_under_restore)
            return
        }
        if (!requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return
        if (flyawayBusy) return
        flyawayBusy = true
        viewModelScope.launch {
            try {
                val current = history.current
                val mask = hairMaskCache?.takeIf { it.first == id }?.second
                    ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { hairMaskCache = id to it }
                if (mask == null) {
                    error = Strings.t(R.string.hs_flyaway_unavailable)
                    return@launch
                }
                val faceList = faces?.filter { !it.tooSmall }.orEmpty()
                val (photo, hole) = withContext(Dispatchers.Default) {
                    val others = current.removal.patches.filter { it.kind != FLYAWAY }
                    val photo = ObjectRemoval.applyPatches(ClonePatch.apply(denoisedBase(base, current.adjust.denoise), current.clone), others) { store.load(it) }
                    val a = mask.alpha.copyOf()
                    for (st in hair.strokes) MaskRefine.stamp(a, mask.width, mask.height, st)
                    val small = app.lumen.editor.engine.FlyawayMath.hole(a, lumaGrid(photo, mask.width, mask.height), mask.width, mask.height, faceList)
                    photo to small?.let { app.lumen.editor.engine.RemovalMath.holeFromMask(Mask(mask.width, mask.height, it), photo.width, photo.height) }
                }
                if (hole == null) {
                    error = Strings.t(R.string.hs_flyaway_none)
                    return@launch
                }
                val result = ObjectRemoval.inpaint(runner, photo, hole)
                if (result == null) {
                    error = Strings.t(R.string.hs_flyaway_none)
                    return@launch
                }
                val (bmp, rect) = result
                val added = withContext(Dispatchers.IO) {
                    val w = photo.width
                    val h = photo.height
                    val box = intArrayOf((rect[0] * w).roundToInt(), (rect[1] * h).roundToInt(), (rect[2] * w).roundToInt(), (rect[3] * h).roundToInt())
                    val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
                    bmp.recycle()
                    // Only the flyaways themselves: the rest of the inpainted box would soften detail around them.
                    val kept = app.lumen.editor.engine.FlyawayMath.keepHole(px, box, hole, w)
                    val out = Bitmap.createBitmap(kept, box[2] - box[0], box[3] - box[1], Bitmap.Config.ARGB_8888)
                    val pid = store.save(out).also { out.recycle() }
                    app.lumen.editor.model.RemovalPatch(pid, rect[0], rect[1], rect[2], rect[3], kind = FLYAWAY)
                }
                applyStep { it.copy(removal = it.removal.copy(patches = app.lumen.editor.engine.RetouchMath.replaceKind(it.removal.patches, FLYAWAY, listOf(added)))) }
                error = Strings.t(R.string.hs_flyaway_done)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.hs_flyaway_failed, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.hs_flyaway_failed, "OOM")
            } finally {
                flyawayBusy = false
            }
        }
    }

    /**
     * Grow hair (13 B12): measures the colour and strand direction of the hair next to the painted area ([points] source uv,
     * [width] fraction of the source short side) and adds it as a "hair" clone stroke with a fresh seed, as one step.
     */
    fun growHair(points: List<Float>, width: Float) {
        val photo = preview ?: return
        if (points.size < 2) return
        val id = state.hair.maskId
        val strokes = state.hair.strokes
        viewModelScope.launch {
            val mask = if (id == null) null else hairMaskCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { hairMaskCache = id to it }
            val sample = withContext(Dispatchers.Default) {
                val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
                val w = src.width
                val h = src.height
                val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
                if (src !== photo) src.recycle()
                val hair = mask?.let { m ->
                    val a = m.alpha.copyOf()
                    for (st in strokes) MaskRefine.stamp(a, m.width, m.height, st)
                    val b = app.lumen.editor.engine.RemovalMath.holeFromMask(Mask(m.width, m.height, a), w, h)
                    FloatArray(b.size) { if (b[it].toInt() != 0) 1f else 0f }
                }
                app.lumen.editor.engine.HairGrow.analyse(px, w, h, hair, points, width)
            }
            if (sample == null) {
                error = Strings.t(R.string.hs_grow_no_hair)
                return@launch
            }
            val stroke = app.lumen.editor.model.CloneStroke(
                mode = "hair", width = width, points = points, seed = kotlin.random.Random.nextInt(), color = sample.color, angle = sample.angle,
            )
            applyStep { it.copy(clone = it.clone.copy(strokes = it.clone.strokes + stroke)) }
        }
    }

    // ---- Batch 31: text (13 C3), colourise (A5), dust and scratches (A6), glasses glare (A7), body extras (B13) ----

    /** One busy flag for the repairs below: they all run MI-GAN or an OCR / colour model, one at a time. */
    var repairBusy by mutableStateOf(false); private set

    /** Lines found by "Sửa chữ" on the current preview (source uv, reading order); the overlay draws them for a tap. */
    var textLines by mutableStateOf<List<app.lumen.editor.engine.ai.OcrMath.TextLine>?>(null); private set

    /** Text "Trích chữ" read from the photo, shown in a dialog with Copy; null = no dialog. */
    var extractedText by mutableStateOf<String?>(null); private set

    /** Line being replaced (index into [textLines]) and the text read from it, for the edit dialog; null = no dialog. */
    var textEdit by mutableStateOf<Pair<Int, String>?>(null); private set

    private var ocrDict: List<String>? = null

    fun dismissExtractedText() { extractedText = null }
    fun dismissTextEdit() { textEdit = null }
    fun clearTextLines() { textLines = null; textEdit = null }

    /** Busy flag, error messages and OOM for one repair; [block] gets the runner. */
    private fun launchRepair(failMsg: Int, block: suspend (ModelRunner) -> Unit) {
        val runner = models
        if (runner == null || preview == null) {
            error = Strings.t(R.string.tx_unavailable)
            return
        }
        if (repairBusy) return
        repairBusy = true
        error = null
        viewModelScope.launch {
            try {
                block(runner)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(failMsg, e.message ?: "?")
            } catch (e: OutOfMemoryError) {
                error = Strings.t(failMsg, "OOM")
            } finally {
                repairBusy = false
            }
        }
    }

    /** Original + clone strokes + removal patches of every kind but [kind]: what a replace-on-rerun repair works on. Off the main thread. */
    private fun repairBase(base: Bitmap, current: EditState, kind: String): Bitmap =
        ObjectRemoval.applyPatches(ClonePatch.apply(denoisedBase(base, current.adjust.denoise), current.clone), current.removal.patches.filter { it.kind != kind }) {
            patchStore?.load(it)
        }

    /**
     * Inpaints [hole] (photo size, ≠ 0 = repaint) with MI-GAN and saves a patch of [kind] that keeps only the hole grown by a
     * small feather, its rim blended inward (no halo). Null when the hole is empty.
     */
    private suspend fun holePatch(runner: ModelRunner, store: app.lumen.editor.data.PatchStore, photo: Bitmap, hole: ByteArray, kind: String): app.lumen.editor.model.RemovalPatch? {
        val w = photo.width
        val h = photo.height
        val feather = max(1, (REPAIR_FEATHER * kotlin.math.min(w, h)).roundToInt())
        val grown = withContext(Dispatchers.Default) { app.lumen.editor.engine.RepairMath.dilate(hole, w, h, feather) }
        val (bmp, rect) = ObjectRemoval.inpaint(runner, photo, grown) ?: return null
        return withContext(Dispatchers.IO) {
            val box = intArrayOf((rect[0] * w).roundToInt(), (rect[1] * h).roundToInt(), (rect[2] * w).roundToInt(), (rect[3] * h).roundToInt())
            val px = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            bmp.recycle()
            val kept = app.lumen.editor.engine.RepairMath.keepSoft(px, box, grown, w, h, feather)
            val out = Bitmap.createBitmap(kept, box[2] - box[0], box[3] - box[1], Bitmap.Config.ARGB_8888)
            val id = store.save(out).also { out.recycle() }
            app.lumen.editor.model.RemovalPatch(id, rect[0], rect[1], rect[2], rect[3], kind = kind)
        }
    }

    private fun refusedUnderRestore(): Boolean {
        // Restoration patches are drawn above removal patches, so the repair would not show; say so instead.
        if (!app.lumen.editor.engine.RetouchMath.hiddenByRestore(history.current.restore)) return false
        error = Strings.t(R.string.core_retouch_under_restore)
        return true
    }

    /** "Xoá chữ" (13 C3): every text line found on the photo → one MI-GAN patch of kind "text", replacing an earlier one. */
    fun removeAllText() {
        val store = patchStore
        val base = original
        if (store == null || base == null) { error = Strings.t(R.string.tx_unavailable); return }
        if (refusedUnderRestore()) return
        if (!requirePack(app.lumen.editor.data.ModelPacks.TEXT) || !requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return
        launchRepair(R.string.tx_failed) { runner ->
            val current = history.current
            // Found on the photo without the earlier text patch, so a rerun replaces it instead of finding nothing.
            val photo = withContext(Dispatchers.Default) { repairBase(base, current, TEXT_KIND) }
            val lines = app.lumen.editor.engine.ai.TextOcr.lines(runner, photo, TEXT_HOLE_PAD)
            if (lines.isEmpty()) { error = Strings.t(R.string.tx_none); return@launchRepair }
            // One inpaint per group of nearby lines: MI-GAN fills a 512 px crop around its hole, so far-apart text stays sharp.
            val patches = app.lumen.editor.engine.ai.OcrMath.clusters(lines).mapNotNull { group ->
                val hole = withContext(Dispatchers.Default) { app.lumen.editor.engine.ai.OcrMath.hole(group, photo.width, photo.height) }
                holePatch(runner, store, photo, hole, TEXT_KIND)
            }
            if (patches.isEmpty()) { error = Strings.t(R.string.tx_none); return@launchRepair }
            applyStep { it.copy(removal = it.removal.copy(patches = app.lumen.editor.engine.RetouchMath.replaceKind(it.removal.patches, TEXT_KIND, patches))) }
            error = Strings.t(R.string.tx_removed, lines.size)
        }
    }

    private fun dictionary(): List<String>? = ocrDict ?: modelStore?.let { app.lumen.editor.engine.ai.TextOcr.dictionary(it) }?.also { ocrDict = it }

    /** "Trích chữ" (13 C3): reads every line of the preview (Latin only) for the copy dialog. */
    fun extractText() {
        if (!requirePack(app.lumen.editor.data.ModelPacks.TEXT) || !requirePack(app.lumen.editor.data.ModelPacks.TEXT_READ)) return
        val photo = preview ?: return
        launchRepair(R.string.tx_failed) { runner ->
            val dict = withContext(Dispatchers.IO) { dictionary() } ?: return@launchRepair
            val lines = app.lumen.editor.engine.ai.TextOcr.lines(runner, photo)
            val read = lines.map { app.lumen.editor.engine.ai.TextOcr.read(runner, photo, it, dict) }.filter { it.isNotBlank() }
            if (read.isEmpty()) { error = Strings.t(R.string.tx_none); return@launchRepair }
            extractedText = read.joinToString("\n")
        }
    }

    /** "Sửa chữ" step 1: finds the lines of the preview so the user can tap one. */
    fun findTextLines() {
        if (!requirePack(app.lumen.editor.data.ModelPacks.TEXT) || !requirePack(app.lumen.editor.data.ModelPacks.TEXT_READ)) return
        val photo = preview ?: return
        launchRepair(R.string.tx_failed) { runner ->
            val lines = app.lumen.editor.engine.ai.TextOcr.lines(runner, photo)
            textLines = lines
            error = if (lines.isEmpty()) Strings.t(R.string.tx_none) else Strings.t(R.string.tx_lines_found, lines.size)
        }
    }

    /** "Sửa chữ" step 2: reads line [index] and opens the edit dialog with its text. */
    fun pickTextLine(index: Int) {
        val line = textLines?.getOrNull(index) ?: return
        val photo = preview ?: return
        launchRepair(R.string.tx_failed) { runner ->
            val dict = withContext(Dispatchers.IO) { dictionary() } ?: return@launchRepair
            textEdit = index to app.lumen.editor.engine.ai.TextOcr.read(runner, photo, line, dict)
        }
    }

    /**
     * "Sửa chữ" step 3: removes line [index] (MI-GAN patch "textedit", appended) and adds a text layer with [text] at the
     * same place, in the line's ink colour, sized to its height and then fitted to its width, as one step.
     */
    fun replaceTextLine(index: Int, text: String) {
        val line = textLines?.getOrNull(index) ?: return
        val store = patchStore
        val photo = preview
        textEdit = null
        if (store == null || photo == null) return
        if (!requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return
        launchRepair(R.string.tx_failed) { runner ->
            val w = photo.width
            val h = photo.height
            val (hole, ink) = withContext(Dispatchers.Default) {
                val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
                val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
                if (src !== photo) src.recycle()
                val rect = intArrayOf((line.left * w).toInt(), (line.top * h).toInt(), kotlin.math.ceil(line.right * w).toInt(), kotlin.math.ceil(line.bottom * h).toInt())
                app.lumen.editor.engine.ai.OcrMath.hole(listOf(line), w, h) to app.lumen.editor.engine.ai.OcrMath.inkColor(px, w, h, rect)
            }
            val patch = holePatch(runner, store, photo, hole, TEXT_EDIT_KIND) ?: return@launchRepair
            val layer = if (text.isBlank()) null else textLayerFor(line, text.trim(), ink, w, h)
            applyStep { s -> s.copy(removal = s.removal.copy(patches = s.removal.patches + patch), layers = s.layers + listOfNotNull(layer)) }
            textLines = textLines?.filterIndexed { i, _ -> i != index }
            error = Strings.t(if (layer != null) R.string.tx_replaced else R.string.tx_removed_one)
        }
    }

    /** A text layer covering [line] (source uv) on a [srcW] × [srcH] preview: centre mapped through the crop, size fitted. */
    private fun textLayerFor(line: app.lumen.editor.engine.ai.OcrMath.TextLine, text: String, ink: Int, srcW: Int, srcH: Int): app.lumen.editor.model.TextLayer {
        val crop = state.crop
        val (cx, cy) = app.lumen.editor.engine.Geometry.sourceToOutput((line.left + line.right) / 2f, (line.top + line.bottom) / 2f, srcW, srcH, crop)
        val (ow, oh) = app.lumen.editor.engine.Geometry.outputSize(srcW, srcH, crop)
        val short = kotlin.math.min(ow, oh).toFloat()
        // Output px per source px (crop zoom); the line's size is measured in source px.
        val zoom = ow.toFloat() / kotlin.math.max(1f, crop.width * (if (crop.quarterTurns % 2 == 0) srcW else srcH))
        val core = line.core * srcH * zoom
        val boxW = ((line.right - line.left) * srcW - 2f * app.lumen.editor.engine.ai.OcrMath.UNCLIP * line.core * srcH) * zoom
        val probe = app.lumen.editor.model.TextLayer(id = "probe", text = text, color = ink.toLong() and 0xFFFFFFFFL, scale = 1.25f * core / short)
        val measured = 2f * app.lumen.editor.engine.LayerRenderer.measure(probe, ow.toFloat(), oh.toFloat()) { null }.hw * ow
        val font = app.lumen.editor.engine.ai.OcrMath.fitFont(core, boxW, measured)
        return probe.copy(id = UUID.randomUUID().toString(), cx = cx, cy = cy, scale = (font / short).coerceIn(0.02f, 0.5f))
    }

    /** The preview before colourising (what DDColor sees; "hold to compare" in Old photo); null when nothing is patched. */
    var uncoloredPreview by mutableStateOf<Bitmap?>(null); private set

    /** "Tô màu" (13 A5): DDColor on the photo → ab map in PatchStore, recombined with the full-resolution L on preview and export. */
    fun colorizePhoto() {
        val store = patchStore ?: return
        if (!requirePack(app.lumen.editor.data.ModelPacks.COLOR)) return
        val photo = uncoloredPreview ?: preview ?: return
        launchRepair(R.string.op_failed) { runner ->
            try {
                val map = app.lumen.editor.engine.ai.Colorizer.abMap(runner, photo)
                val id = withContext(Dispatchers.IO) { store.save(map).also { map.recycle() } }
                applyStep { it.copy(colorize = it.colorize.copy(mapId = id)) }
                error = Strings.t(R.string.op_colorized)
            } finally {
                // ~135 MB of weights: do not keep the session.
                withContext(kotlinx.coroutines.NonCancellable) { runner.unload(app.lumen.editor.engine.ai.Colorizer.MODEL) }
            }
        }
    }

    fun clearColorize() = applyStep { it.copy(colorize = app.lumen.editor.model.ColorizeState()) }

    /**
     * "Xoá bụi, vết xước" (13 A6): specks anywhere → heal strokes; long bright scratches → one MI-GAN patch of kind "scratch"
     * (replaced on rerun), as one step. Eyes are excluded when faces are known (catch-lights).
     */
    fun removeDust() {
        val store = patchStore
        val base = original
        if (store == null || base == null) { error = Strings.t(R.string.tx_unavailable); return }
        if (refusedUnderRestore()) return
        if (!requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return
        launchRepair(R.string.op_failed) { runner ->
            val current = history.current
            val photo = withContext(Dispatchers.Default) { repairBase(base, current, SCRATCH_KIND) }
            // Faces only shield the eyes' catch-lights; MediaPipe gets its own copy so the base photo is never recycled.
            val faceList = (faces ?: runCatching {
                val copy = photo.copy(Bitmap.Config.ARGB_8888, false)
                try { faceDetector?.detect(copy) } finally { copy.recycle() }
            }.getOrNull()).orEmpty()
            val (gw, gh) = gridSize(photo.width, photo.height)
            val found = withContext(Dispatchers.Default) {
                val r = app.lumen.editor.engine.DustMath.detect(lumaGrid(photo, gw, gh), gw, gh, faceList)
                val strokes = app.lumen.editor.engine.DustMath.healStrokes(r.specks, gw, gh, current.clone.strokes)
                strokes to r.scratch?.let { app.lumen.editor.engine.RemovalMath.holeFromMask(Mask(gw, gh, it), photo.width, photo.height) }
            }
            val (strokes, hole) = found
            val patch = hole?.let { holePatch(runner, store, photo, it, SCRATCH_KIND) }
            if (strokes.isEmpty() && patch == null) { error = Strings.t(R.string.op_dust_none); return@launchRepair }
            applyStep { s ->
                s.copy(
                    clone = s.clone.copy(strokes = s.clone.strokes + strokes),
                    removal = s.removal.copy(patches = app.lumen.editor.engine.RetouchMath.replaceKind(s.removal.patches, SCRATCH_KIND, listOfNotNull(patch))),
                )
            }
            error = Strings.t(if (patch != null) R.string.op_dust_done_scratch else R.string.op_dust_done, strokes.size)
        }
    }

    /** "Bỏ loá kính" (13 A7): glare on the glasses of the detected faces → one MI-GAN patch of kind "glare", replaced on rerun. */
    fun removeGlare() {
        val store = patchStore
        val base = original
        val list = faces?.filter { !it.tooSmall }
        if (store == null || base == null || list.isNullOrEmpty()) { error = Strings.t(R.string.core_err_find_face_first); return }
        if (refusedUnderRestore()) return
        if (!requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return
        launchRepair(R.string.op_failed) { runner ->
            val current = history.current
            val (photo, hole) = withContext(Dispatchers.Default) {
                val photo = repairBase(base, current, GLARE_KIND)
                val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
                val px = IntArray(photo.width * photo.height).also { src.getPixels(it, 0, photo.width, 0, 0, photo.width, photo.height) }
                if (src !== photo) src.recycle()
                photo to app.lumen.editor.engine.GlareMath.hole(px, photo.width, photo.height, list)
            }
            val patch = hole?.let { holePatch(runner, store, photo, it, GLARE_KIND) }
            if (patch == null) { error = Strings.t(R.string.fc_glare_none); return@launchRepair }
            applyStep { it.copy(removal = it.removal.copy(patches = app.lumen.editor.engine.RetouchMath.replaceKind(it.removal.patches, GLARE_KIND, listOf(patch)))) }
            error = Strings.t(R.string.fc_glare_done)
        }
    }

    /**
     * "Mịn da thân" (13 B13): body skin (Multiclass Selfie class 2, pack "hair") smoothed as one "bodyskin" patch (replaced on
     * rerun) plus dark specks on it as heal strokes, in one step.
     */
    fun smoothBodySkin() {
        val store = patchStore
        val base = original
        val seg = hairSegmenter
        if (store == null || base == null || seg == null) { error = Strings.t(R.string.tx_unavailable); return }
        if (refusedUnderRestore()) return
        if (!requirePack(app.lumen.editor.data.ModelPacks.HAIR)) return
        launchRepair(R.string.op_failed) { _ ->
            val current = history.current
            val photo = withContext(Dispatchers.Default) { repairBase(base, current, BODY_SKIN_KIND) }
            val mask = seg.bodySkin(photo)
            if (SegmenterMath.coverage(mask.alpha) < MIN_BODY_SKIN_COVERAGE) { error = Strings.t(R.string.bd_skin_none); return@launchRepair }
            val faceList = faces.orEmpty()
            val result = withContext(Dispatchers.Default) {
                val w = photo.width
                val h = photo.height
                val bin = app.lumen.editor.engine.RemovalMath.holeFromMask(mask, w, h)
                val box = app.lumen.editor.engine.RemovalMath.bounds(bin, w, h, 0) ?: return@withContext null
                val src = if (photo.config == Bitmap.Config.HARDWARE) photo.copy(Bitmap.Config.ARGB_8888, false) else photo
                val px = IntArray(w * h).also { src.getPixels(it, 0, w, 0, 0, w, h) }
                if (src !== photo) src.recycle()
                val short = kotlin.math.min(w, h)
                val sub = crop(px, w, box)
                val bw = box[2] - box[0]
                val bh = box[3] - box[1]
                val subMask = ByteArray(bw * bh) { i -> bin[(box[1] + i / bw) * w + box[0] + i % bw] }
                val weight = app.lumen.editor.engine.BodySkinMath.weight(subMask, bw, bh, max(1, (0.004f * short).roundToInt()))
                val before = sub.copyOf()
                app.lumen.editor.engine.BodySkinMath.smooth(sub, bw, bh, weight, BODY_SKIN_AMOUNT, max(1, (0.006f * short).roundToInt()))
                val changed = app.lumen.editor.engine.RetouchMath.changedOnly(before, sub)
                // Dark specks on the body skin, healed like A6 dust (the face has its own blemish tool).
                val allow = ByteArray(mask.alpha.size) { if ((mask.alpha[it].toInt() and 255) > 127) 1 else 0 }
                val r = app.lumen.editor.engine.DustMath.detect(lumaGrid(photo, mask.width, mask.height), mask.width, mask.height, faceList, allow = allow, darkOnly = true)
                Triple(box, changed, app.lumen.editor.engine.DustMath.healStrokes(r.specks, mask.width, mask.height, current.clone.strokes))
            }
            if (result == null) { error = Strings.t(R.string.bd_skin_none); return@launchRepair }
            val (box, changed, strokes) = result
            val patch = withContext(Dispatchers.IO) {
                val bmp = Bitmap.createBitmap(changed, box[2] - box[0], box[3] - box[1], Bitmap.Config.ARGB_8888)
                val id = store.save(bmp).also { bmp.recycle() }
                val w = photo.width.toFloat()
                val h = photo.height.toFloat()
                app.lumen.editor.model.RemovalPatch(id, box[0] / w, box[1] / h, box[2] / w, box[3] / h, kind = BODY_SKIN_KIND)
            }
            applyStep { s ->
                s.copy(
                    clone = s.clone.copy(strokes = s.clone.strokes + strokes),
                    removal = s.removal.copy(patches = app.lumen.editor.engine.RetouchMath.replaceKind(s.removal.patches, BODY_SKIN_KIND, listOf(patch))),
                )
            }
            error = Strings.t(R.string.bd_skin_done, strokes.size)
        }
    }

    /** "Xoá xăm" (13 B13): what [strokes] (source uv) cover → MI-GAN patch of kind "tattoo", appended. False when it did not start. */
    fun removeTattoo(strokes: List<app.lumen.editor.model.Stroke>): Boolean {
        val store = patchStore
        val photo = preview
        if (store == null || photo == null || strokes.isEmpty() || repairBusy) return false
        if (!requirePack(app.lumen.editor.data.ModelPacks.INPAINT)) return false
        launchRepair(R.string.op_failed) { runner ->
            val hole = withContext(Dispatchers.Default) {
                val a = ByteArray(photo.width * photo.height)
                for (st in strokes) MaskRefine.stamp(a, photo.width, photo.height, st.copy(brush = "solid"))
                a
            }
            val patch = holePatch(runner, store, photo, hole, TATTOO_KIND)
            if (patch == null) { error = Strings.t(R.string.core_remove_nothing); return@launchRepair }
            applyStep { it.copy(removal = it.removal.copy(patches = it.removal.patches + patch)) }
        }
        return true
    }

    /** Analysis grid for a w × h photo: long side ≤ 1024, same aspect. */
    private fun gridSize(w: Int, h: Int): Pair<Int, Int> {
        val s = kotlin.math.min(1f, GRID_SIDE.toFloat() / max(w, h))
        return max(1, (w * s).roundToInt()) to max(1, (h * s).roundToInt())
    }

    // The 512² ab map of the current colourise state, decoded once.
    private var colorMapCache: Pair<String, Bitmap>? = null

    /** [photo] colourised by [c] (a new bitmap), or [photo] itself when colourise is off or its map is missing. Off the main thread. */
    private fun colorized(photo: Bitmap, c: app.lumen.editor.model.ColorizeState): Bitmap {
        val id = c.mapId ?: return photo
        if (c.strength <= 0f) return photo
        val map = synchronized(this) { colorMapCache?.takeIf { it.first == id }?.second }
            ?: patchStore?.load(id)?.also { synchronized(this) { colorMapCache = id to it } } ?: return photo
        return app.lumen.editor.engine.ai.Colorizer.apply(photo, map, c.strength)
    }

    /** Luma 0..1 of [photo] scaled to w × h (the hair-mask grid). Off the main thread. */
    private fun lumaGrid(photo: Bitmap, w: Int, h: Int): FloatArray {
        val small = if (photo.width == w && photo.height == h) photo else Bitmap.createScaledBitmap(photo, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        if (small !== photo) small.recycle()
        return FloatArray(px.size) { i ->
            val p = px[i]
            (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
        }
    }

    /** Recomposes [hairField] when the mask, the brush or the faces change; colour, amount and gloss are shader-only. */
    private fun refreshHair() {
        val h = state.hair
        val key = listOf(h.maskId, h.strokes, state.face.dataId)
        if (key == hairFor) return
        hairFor = key
        hairJob?.cancel()
        val id = h.maskId
        if (id == null) { hairField = null; return }
        hairJob = viewModelScope.launch {
            val mask = hairMaskCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { hairMaskCache = id to it }
            val photo = preview
            if (mask == null || photo == null) { hairField = null; return@launch }
            val faceId = state.face.dataId
            val faceList = if (faceId == null) emptyList() else faceCache?.takeIf { it.first == faceId }?.second
                ?: withContext(Dispatchers.IO) { faceStore?.load(faceId) }?.also { faceCache = faceId to it } ?: emptyList()
            hairField = withContext(Dispatchers.Default) {
                val small = Bitmap.createScaledBitmap(photo, mask.width, mask.height, true)
                val px = IntArray(mask.width * mask.height)
                small.getPixels(px, 0, mask.width, 0, 0, mask.width, mask.height)
                if (small !== photo) small.recycle()
                val luma = FloatArray(px.size) { i ->
                    val p = px[i]
                    (0.2126f * ((p shr 16) and 255) + 0.7152f * ((p shr 8) and 255) + 0.0722f * (p and 255)) / 255f
                }
                HairFieldMath.compose(mask, h, faceList, luma, photo.width.toFloat() / max(1, photo.height))
            }
        }
    }

    /** What the makeup block of the shader reads (per-face makeup + pen strokes); null when there is nothing to draw. */
    var makeupRender by mutableStateOf<MakeupRender?>(null); private set
    private var makeupFor: Pair<String?, Any>? = null
    // True between a slider's first update and its commit: makeup bakes a coarser grid so dragging stays responsive.
    private var makeupDraft = false
    private var makeupJob: Job? = null

    /** Rebakes [makeupRender] when per-face makeup or pen strokes change; cancels a stale bake like the face refresh. */
    private fun refreshMakeup() {
        val s = state
        val draft = makeupDraft
        val key: Pair<String?, Any> = s.face.dataId to listOf(s.face.edits.map { it.index to app.lumen.editor.engine.BeautyLook.visibleMakeup(it) }, s.makeup, draft)
        if (key == makeupFor) return
        makeupFor = key
        makeupJob?.cancel()
        if (!MakeupLook.isActive(s)) {
            makeupRender = null
            return
        }
        makeupJob = viewModelScope.launch {
            val id = s.face.dataId
            val list = if (id == null) emptyList() else faceCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { faceStore?.load(id) }?.also { faceCache = id to it } ?: emptyList()
            val photo = preview
            if (photo == null) {
                makeupRender = null
                return@launch
            }
            makeupRender = withContext(Dispatchers.Default) {
                MakeupBake.bake(list, s.face.edits, s.makeup.strokes, photo.width, photo.height, if (draft) 0.5f else 1f)
            }
        }
    }

    // Foundation is the only makeup the masks read (isIdentity looks at it); the rest has its own bake.
    private fun isFaceEditNeutral(e: FaceEdit) = app.lumen.editor.engine.BeautyLook.isNeutral(e)

    /** Bokeh field (BokehFieldMath.compose of the stored depth + subject masks) for the renderer; null until the model has run. */
    var bokehField by mutableStateOf<app.lumen.editor.engine.BokehField?>(null); private set
    var bokehBusy by mutableStateOf(false); private set

    /** Runs the models for [mode] ("dslr": depth + subject, "classic": subject) on the preview, saves the masks, records them in state.bokeh as one step (Task 1). */
    fun runBokeh(mode: String) {
        if (mode == "dslr" && !requirePack(app.lumen.editor.data.ModelPacks.DEPTH)) return
        val runner = models
        val store = masks
        val photo = preview
        if (runner == null || store == null || photo == null) {
            error = Strings.t(R.string.core_err_bokeh_unavailable)
            return
        }
        if (bokehBusy) return
        bokehBusy = true
        viewModelScope.launch {
            try {
                val subject = Segmenter.segment(runner, photo, "subject")
                    .takeIf { SegmenterMath.coverage(it.alpha) >= MIN_SUBJECT_COVERAGE }
                if (mode == "classic" && subject == null) {
                    error = Strings.t(R.string.core_err_no_subject)
                    return@launch
                }
                val depth = if (mode == "dslr") DepthEstimator.estimate(runner, photo) else null
                val depthId = depth?.let { d -> withContext(Dispatchers.IO) { store.save(d) }.also { bokehMaskCache[it] = d } }
                val maskId = subject?.let { m -> withContext(Dispatchers.IO) { store.save(m) }.also { bokehMaskCache[it] = m } }
                applyStep {
                    val b = it.bokeh
                    it.copy(bokeh = b.copy(
                        mode = mode, depthId = depthId, maskId = maskId, focusX = null, focusY = null,
                        strokes = emptyList(), amount = if (b.amount == 0f) 0.5f else b.amount,
                    ))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_bokeh_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_err_bokeh_oom)
            } finally {
                bokehBusy = false
            }
        }
    }

    // Stored depth/subject masks by id, so slider drags and taps only redo the cheap compose.
    private val bokehMaskCache = HashMap<String, Mask>()
    private var bokehFor: BokehState? = null
    private var bokehJob: Job? = null

    /** Recomputes [bokehField] when the parts of state.bokeh that shape it change; shader-only sliders do not rebuild it. */
    private fun refreshBokeh() {
        val b = state.bokeh
        val key = b.copy(amount = 0f, range = 0f, shape = "", highlight = 0f)
        if (key == bokehFor) return
        bokehFor = key
        bokehJob?.cancel()
        val depthId = b.depthId
        val maskId = b.maskId
        if (depthId == null && maskId == null) { bokehField = null; return }
        bokehJob = viewModelScope.launch {
            // A missing file (lost draft mask) just drops that part; compose copes with either being null.
            suspend fun load(id: String?): Mask? {
                if (id == null) return null
                bokehMaskCache[id]?.let { return it }
                return withContext(Dispatchers.IO) { masks?.load(id) }?.also { bokehMaskCache[id] = it }
            }
            val depth = load(depthId)
            val subject = load(maskId)
            val photo = preview
            val aspect = photo?.let { it.width.toFloat() / max(1, it.height) } ?: 1f
            bokehField = withContext(Dispatchers.Default) {
                val field = BokehFieldMath.compose(depth, subject, b, aspect) ?: return@withContext null
                val (lights, fill) = bokehExtras(photo, subject, maskId, field.width, field.height)
                field.withExtras(BokehExtras.attachDepth(lights, field), fill)
            }
        }
    }

    // Lights and the subject-free fill depend only on the photo, the subject mask and the grid, not on any slider.
    private var bokehExtrasCache: Pair<List<Any?>, Pair<FloatArray, IntArray?>>? = null

    private fun bokehExtras(photo: Bitmap?, subject: Mask?, maskId: String?, w: Int, h: Int): Pair<FloatArray, IntArray?> {
        if (photo == null) return FloatArray(0) to null
        val key = listOf(System.identityHashCode(photo), maskId, w, h)
        bokehExtrasCache?.takeIf { it.first == key }?.let { return it.second }
        val scaled = Bitmap.createScaledBitmap(photo, w, h, true)
        val px = IntArray(w * h)
        try {
            scaled.getPixels(px, 0, w, 0, 0, w, h)
        } finally {
            if (scaled !== photo) scaled.recycle()
        }
        val subj = subject?.let { if (it.width == w && it.height == h) it.alpha else DepthMath.resize(it.alpha, it.width, it.height, w, h) }
        val result = BokehExtras.detectLights(px, w, h) to BokehExtras.pullPushFill(px, w, h, subj)
        bokehExtrasCache = key to result
        return result
    }

    /** Flash field (FlashMath.compose of the stored person mask + depth) for the renderer; null until the masks exist. */
    var flashField by mutableStateOf<app.lumen.editor.engine.FlashField?>(null); private set
    var flashBusy by mutableStateOf(false); private set

    /**
     * AI flash (13 A3) as one step: reuses the body tool's person mask and the bokeh depth map when they exist, otherwise
     * runs MODNet (pack PORTRAIT) and Depth Anything (pack DEPTH) on the preview; a missing pack is asked for first.
     */
    fun runFlash() {
        val runner = models
        val store = masks
        val photo = preview
        if (runner == null || store == null || photo == null) {
            error = Strings.t(R.string.core_err_flash_unavailable)
            return
        }
        val current = history.current
        val knownDepth = current.bokeh.depthId
        val knownPerson = current.body.maskId
        if (knownDepth == null && !requirePack(app.lumen.editor.data.ModelPacks.DEPTH)) return
        if (knownPerson == null && !requirePack(app.lumen.editor.data.ModelPacks.PORTRAIT)) return
        if (flashBusy) return
        flashBusy = true
        viewModelScope.launch {
            try {
                val personId = knownPerson ?: run {
                    val m = Segmenter.segment(runner, photo, "portrait")
                    if (SegmenterMath.coverage(m.alpha) < MIN_SUBJECT_COVERAGE) {
                        error = Strings.t(R.string.core_err_no_person)
                        return@launch
                    }
                    withContext(Dispatchers.IO) { store.save(m) }.also { flashMaskCache[it] = m }
                }
                val depthId = knownDepth ?: DepthEstimator.estimate(runner, photo).let { d ->
                    withContext(Dispatchers.IO) { store.save(d) }.also { flashMaskCache[it] = d }
                }
                applyStep { it.copy(flash = it.flash.copy(personId = personId, depthId = depthId)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_flash_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.core_err_flash_failed, "OOM")
            } finally {
                flashBusy = false
            }
        }
    }

    private val flashMaskCache = HashMap<String, Mask>()
    private var flashFor: Pair<String?, String?>? = null
    private var flashJob: Job? = null

    /** Sky masks of the state's sky regions (by MaskStore id) for the renderer. */
    var skyMasks by mutableStateOf<Map<String, Mask>>(emptyMap()); private set
    var skyBusy by mutableStateOf(false); private set
    private val skyCache = HashMap<String, Mask>()
    private var skyJob: kotlinx.coroutines.Job? = null

    private fun refreshSky() {
        val ids = state.regions.filter { it.kind == "sky" }.mapNotNull { it.maskId }.toSet()
        if (ids == skyMasks.keys) return
        skyJob?.cancel()
        skyJob = viewModelScope.launch {
            skyMasks = ids.mapNotNull { id ->
                (skyCache[id] ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { skyCache[id] = it })?.let { id to it }
            }.toMap()
        }
    }

    /**
     * Bầu trời: finds the sky once (depth model → SkyMask, kept as a "sky" region's mask) and gives it the [presetId] look as
     * one step; night adds a star field picture layer limited to the sky. The region stays editable in "Theo vùng".
     */
    fun applySky(presetId: String) {
        val preset = app.lumen.editor.engine.SkyPresets.byId(presetId) ?: return
        val existing = state.regions.firstOrNull { it.kind == "sky" && it.maskId != null }?.maskId
        if (existing == null && !requirePack(app.lumen.editor.data.ModelPacks.DEPTH)) return
        val runner = models
        val maskStore = masks
        val photo = preview
        if (runner == null || maskStore == null || photo == null) {
            error = Strings.t(R.string.core_err_bokeh_unavailable)
            return
        }
        if (skyBusy) return
        skyBusy = true
        viewModelScope.launch {
            try {
                val maskId = existing ?: run {
                    val depth = DepthEstimator.estimate(runner, photo)
                    val sky = withContext(Dispatchers.Default) { app.lumen.editor.engine.SkyMask.fromDepth(depth) }
                    if (sky == null) {
                        error = Strings.t(R.string.tb_sky_none)
                        return@launch
                    }
                    withContext(Dispatchers.IO) { maskStore.save(sky) }.also { skyCache[it] = sky }
                }
                val sky = skyCache[maskId] ?: withContext(Dispatchers.IO) { maskStore.load(maskId) }?.also { skyCache[maskId] = it }
                val starsLayer = if (preset.stars && sky != null) starsLayer(sky, photo) else null
                applyStep { s ->
                    val sky = listOfNotNull(preset.region.copy(maskId = maskId), preset.ground?.copy(maskId = maskId))
                    val others = s.regions.filter { it.kind != "sky" }.take(app.lumen.editor.model.MaskedRegion.MAX - sky.size)
                    val layers = s.layers.filterNot { it.id.startsWith(app.lumen.editor.engine.SkyPresets.STARS_LAYER) } + listOfNotNull(starsLayer)
                    s.copy(regions = others + sky, layers = layers)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.core_err_bokeh_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } finally {
                skyBusy = false
            }
        }
    }

    // ---- Sky replacement (Bầu trời → thay trời; docs/superpowers/specs/2026-12-02-sky-replacement-design.md) ----

    var skyReplaceBusy by mutableStateOf(false); private set
    private var skyAlphaCache: Pair<Pair<String, List<app.lumen.editor.model.Stroke>>, Bitmap>? = null
    private var oldSkyCache: Pair<String, app.lumen.editor.engine.SkyMath.Profile>? = null

    /**
     * Sets [source] ("builtin:<id>" or a draft source path) as the new sky, finding the sky first (bundled model) when
     * this photo has no sky mask yet; one undo step. Null turns the replacement off (the mask is kept for next time).
     */
    fun setSkySource(source: String?) {
        if (source == null) {
            applyStep { it.copy(sky = it.sky.copy(source = null)) }
            return
        }
        if (state.sky.maskId != null) {
            applyStep { it.copy(sky = it.sky.copy(source = source)) }
            return
        }
        val runner = models
        val maskStore = masks
        val photo = preview
        if (runner == null || maskStore == null || photo == null) {
            error = Strings.t(R.string.skyr_unavailable)
            return
        }
        if (skyReplaceBusy) return
        skyReplaceBusy = true
        viewModelScope.launch {
            try {
                val mask = app.lumen.editor.engine.ai.SkySegmenter.find(runner, photo)
                if (mask == null) {
                    error = Strings.t(R.string.tb_sky_none)
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { maskStore.save(mask) }
                skyCache[id] = mask
                applyStep { it.copy(sky = it.sky.copy(source = source, maskId = id)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = Strings.t(R.string.skyr_failed, e.message ?: Strings.t(R.string.core_err_unknown))
            } catch (e: OutOfMemoryError) {
                error = Strings.t(R.string.skyr_failed, "OOM")
            } finally {
                skyReplaceBusy = false
            }
        }
    }

    /** "Ảnh của bạn": imports a sky photo from the gallery into the draft and uses it. */
    suspend fun setSkyFromGallery(uri: Uri) {
        val path = store.importSource(uri)
        setSkySource(path)
    }

    private suspend fun skyMask(id: String): Mask? =
        skyCache[id] ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { skyCache[id] = it }

    /**
     * The sky mask of [s] with its brush fixes, as a grey ARGB image at the mask's size (white = sky), for the geometry
     * render pass. Cached until the mask or the strokes change.
     */
    suspend fun skyMaskBitmap(s: EditState): Bitmap? {
        val id = s.sky.maskId ?: return null
        val key = id to s.sky.strokes
        skyAlphaCache?.takeIf { it.first == key }?.let { return it.second }
        val mask = skyMask(id) ?: return null
        val bmp = withContext(Dispatchers.Default) {
            val a = mask.alpha.copyOf()
            for (st in s.sky.strokes) app.lumen.editor.engine.ai.MaskRefine.stamp(a, mask.width, mask.height, st)
            val px = IntArray(a.size) { val v = a[it].toInt() and 255; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }
            Bitmap.createBitmap(px, mask.width, mask.height, Bitmap.Config.ARGB_8888)
        }
        skyAlphaCache = key to bmp
        return bmp
    }

    /** Light of this photo's own sky (for the exposure part of the colour match), measured once per mask. */
    suspend fun oldSkyProfile(s: EditState): app.lumen.editor.engine.SkyMath.Profile? {
        val id = s.sky.maskId ?: return null
        oldSkyCache?.takeIf { it.first == id }?.let { return it.second }
        val mask = skyMask(id) ?: return null
        val photo = original ?: preview ?: return null
        val p = withContext(Dispatchers.Default) { app.lumen.editor.engine.SkyComposite.oldSkyProfile(photo, mask) }
        oldSkyCache = id to p
        return p
    }

    /** Removes the sky look (its region and stars). */
    fun removeSky() = applyStep { s ->
        s.copy(regions = s.regions.filter { it.kind != "sky" }, layers = s.layers.filterNot { it.id.startsWith(app.lumen.editor.engine.SkyPresets.STARS_LAYER) })
    }

    /** A star field as a full-frame picture layer in output space (≤ 2048 px), only where the sky is. */
    private suspend fun starsLayer(sky: Mask, photo: Bitmap): app.lumen.editor.model.ImageLayer? = withContext(Dispatchers.Default) {
        val srcW = photo.width
        val srcH = photo.height
        val crop = state.crop
        val (ow, oh) = app.lumen.editor.engine.Geometry.outputSize(srcW, srcH, crop, 2048)
        if (ow <= 0 || oh <= 0) return@withContext null
        // The sky mask seen through the crop: output pixel -> source uv -> mask.
        val gw = minOf(512, ow)
        val gh = maxOf(1, gw * oh / ow)
        val grid = ByteArray(gw * gh)
        for (y in 0 until gh) for (x in 0 until gw) {
            val (u, v) = app.lumen.editor.engine.Geometry.outputToSource((x + 0.5f) / gw, (y + 0.5f) / gh, srcW, srcH, crop)
            // Stars show through clear sky only, not through clouds (bright, grey pixels of the photo).
            val c = photo.getPixel((u * srcW).toInt().coerceIn(0, srcW - 1), (v * srcH).toInt().coerceIn(0, srcH - 1))
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            val clear = ((b - maxOf(r, g)) / 40f).coerceIn(0f, 1f)
            grid[y * gw + x] = (app.lumen.editor.engine.SkyMask.sample(sky, u, v) * clear * 255f).toInt().coerceIn(0, 255).toByte()
        }
        val px = app.lumen.editor.engine.SkyMask.stars(Mask(gw, gh, grid), ow, oh, seed = 7)
        val bmp = Bitmap.createBitmap(px, ow, oh, Bitmap.Config.ARGB_8888)
        val bytes = java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bmp.recycle()
        val path = store.importBytes(bytes)
        app.lumen.editor.model.ImageLayer(id = app.lumen.editor.engine.SkyPresets.STARS_LAYER + java.util.UUID.randomUUID(), source = path, cx = 0.5f, cy = 0.5f, scale = 1f)
    }

    /** Rebuilds [flashField] when the mask ids change; the two sliders are shader uniforms only. */
    private fun refreshFlash() {
        val f = state.flash
        val key = f.personId to f.depthId
        if (key == flashFor) return
        flashFor = key
        flashJob?.cancel()
        val personId = f.personId
        if (personId == null) { flashField = null; return }
        flashJob = viewModelScope.launch {
            suspend fun load(id: String?): Mask? {
                if (id == null) return null
                flashMaskCache[id]?.let { return it }
                return withContext(Dispatchers.IO) { masks?.load(id) }?.also { flashMaskCache[id] = it }
            }
            // A lost person mask turns the flash off; a lost depth map only drops the falloff.
            val person = load(personId) ?: run { flashField = null; return@launch }
            val depth = load(f.depthId)
            flashField = withContext(Dispatchers.Default) { app.lumen.editor.engine.FlashMath.compose(person, depth) }
        }
    }

    // Stored AI mask for the current maskId, so slider drags only redo the cheap refine.
    private var baseCache: Pair<String, Mask>? = null
    private var cutoutFor: CutoutState? = null
    private var cutoutJob: Job? = null

    /** Subject matte on the OUTPUT grid (alpha only, SubjectMatte) for layers drawn behind the subject; null when none needs it. */
    var subjectMatte by mutableStateOf<Bitmap?>(null); private set
    private var matteFor: Triple<Mask, app.lumen.editor.model.CropState, Pair<Int, Int>>? = null
    private var matteJob: Job? = null

    /** Rebuilds [subjectMatte] when the mask, the crop or the photo size changes, only while some layer is behind the subject. */
    private fun refreshMatte() {
        val mask = cutoutMask
        val photo = preview
        if (mask == null || photo == null || state.layers.none { it.behindSubject }) {
            matteJob?.cancel()
            matteFor = null
            subjectMatte = null
            return
        }
        val crop = state.crop
        val key = Triple(mask, crop, photo.width to photo.height)
        if (key == matteFor) return
        matteFor = key
        matteJob?.cancel()
        matteJob = viewModelScope.launch {
            subjectMatte = withContext(Dispatchers.Default) {
                val (ow, oh) = app.lumen.editor.engine.Geometry.outputSize(photo.width, photo.height, crop)
                val (gw, gh) = app.lumen.editor.engine.SubjectMatte.gridSize(ow, oh)
                val a = app.lumen.editor.engine.SubjectMatte.toOutput(mask, photo.width, photo.height, crop, gw, gh)
                // ARGB, not ALPHA_8: the software canvas (export, thumbnails) ignored xfermodes for A8 bitmaps.
                val px = IntArray(gw * gh) { (a[it].toInt() and 255) shl 24 }
                Bitmap.createBitmap(px, gw, gh, Bitmap.Config.ARGB_8888)
            }
        }
    }

    /** "Sau chủ thể" for layer [id]; with no cutout yet, runs the automatic one (background kept, so nothing else changes). */
    fun setBehindSubject(id: String, on: Boolean) {
        applyStep { s -> s.copy(layers = s.layers.map { if (it.id == id) app.lumen.editor.engine.LayerMath.withBehind(it, on) else it }) }
        if (on && state.cutout.maskId == null && !cutoutBusy) runCutout("auto")
    }

    /** Recomputes [cutoutMask] whenever the live cutout state differs from what is shown; cancels a stale job like the clone re-patch. */
    private fun refreshCutout() {
        refreshMatte()
        val c = state.cutout
        if (c == cutoutFor) return
        cutoutFor = c
        cutoutJob?.cancel()
        val id = c.maskId
        if (id == null) { cutoutMask = null; refreshMatte(); return }
        cutoutJob = viewModelScope.launch {
            val base = baseCache?.takeIf { it.first == id }?.second
                ?: withContext(Dispatchers.IO) { masks?.load(id) }?.also { baseCache = id to it }
            if (base == null) { cutoutMask = null; refreshMatte(); return@launch }
            val photo = preview
            val aspect = photo?.let { it.width.toFloat() / max(1, it.height) } ?: 1f
            cutoutMask = withContext(Dispatchers.Default) {
                // The photo on the mask grid, only when a step needs it (quick brush, edge smoothing, hair refine).
                val needsPhoto = c.strokes.any { it.brush == "quick" } || c.edgeSmooth > 0f || c.hairRefine > 0f
                val px = if (needsPhoto && photo != null) {
                    val small = Bitmap.createScaledBitmap(photo, base.width, base.height, true)
                    IntArray(base.width * base.height).also { small.getPixels(it, 0, base.width, 0, 0, base.width, base.height); if (small !== photo) small.recycle() }
                } else null
                MaskRefine.compose(base, c, aspect, px)
            }
            refreshMatte()
        }
    }

    // Unpatched decode; never mutated so undo is just re-patching from it.
    private var original: Bitmap? = null
    private var patchedFor: CloneState? = null
    private var patchJob: Job? = null

    init {
        viewModelScope.launch {
            val d = store.load(draftId)
            if (d == null) {
                error = Strings.t(R.string.core_err_draft_missing)
                return@launch
            }
            draft = d
            history = History(d.edit ?: EditState())
            state = history.current
            original = runCatching { ImageIO.decode(d.sources.first(), PREVIEW_MAX_SIDE) }
                .onFailure { error = Strings.t(R.string.core_err_image_read, it.message ?: "") }
                .getOrNull()
            preview = original
            refreshPreview()
            refreshCutout()
            refreshBokeh()
            refreshFlash()
            refreshSky()
            refreshFace()
            refreshMakeup()
            refreshHair()
            refreshHairWarp()
            refreshBody()
        }
    }

    fun update(transform: (EditState) -> EditState) {
        state = transform(state)
        makeupDraft = true
        refreshCutout()
        refreshBokeh()
        refreshFlash()
        refreshSky()
        refreshFace()
        refreshMakeup()
        refreshHair()
        refreshHairWarp()
        refreshBody()
    }

    fun commit() {
        makeupDraft = false
        if (history.commit(state)) afterChange()
        refreshMakeup()
        refreshHair()
        refreshHairWarp()
        refreshBody()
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
        makeupDraft = false
        refreshCutout()
        refreshBokeh()
        refreshFlash()
        refreshSky()
        refreshFace()
        refreshMakeup()
        refreshHair()
        refreshHairWarp()
        refreshBody()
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

    /** Imports a picked photo into the draft and makes it the cutout background ("Nền: Ảnh"), centred, as one step. */
    suspend fun setBackgroundImage(uri: Uri) {
        val path = store.importSource(uri)
        applyStep { it.copy(cutout = it.cutout.copy(background = "image", bgImage = path, bgScale = 1f, bgX = 0f, bgY = 0f)) }
    }

    /** The photo behind the cutout when its background is "image" (decoded once, like layer images). */
    fun backgroundPlate(): Bitmap? = state.cutout.bgImage?.let { layerBitmap(it) }

    /** Imports a picked image into the draft and adds it as a layer; returns the new layer id. */
    suspend fun addImageLayer(uri: Uri): String {
        val path = store.importSource(uri)
        val id = UUID.randomUUID().toString()
        applyStep { it.copy(layers = it.layers + ImageLayer(id = id, source = path)) }
        return id
    }

    /**
     * Inserts a saved watermark (13 D5) as layers placed against its corner of the current output, as one step. The logo is
     * copied into the draft like any image layer. False when there is nothing to insert.
     */
    suspend fun insertWatermark(w: app.lumen.editor.model.Watermark, logo: java.io.File?): Boolean {
        val photo = preview ?: return false
        val (ow, oh) = app.lumen.editor.engine.Geometry.outputSize(photo.width, photo.height, state.crop)
        if (ow <= 0 || oh <= 0) return false
        val logoPath = logo?.let { store.importSource(Uri.fromFile(it)) }
        // Only the logo's aspect is needed to place it; read its header off the main thread.
        val logoAspect = logoPath?.let { path ->
            withContext(Dispatchers.IO) {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, o)
                if (o.outWidth > 0 && o.outHeight > 0) o.outHeight.toFloat() / o.outWidth else null
            }
        }
        // Normalised extents do not depend on the pixel size, so a nominal 1000 px tall output is enough.
        val h = 1000f
        val wPx = h * ow / oh
        val layers = app.lumen.editor.engine.WatermarkMath.layers(w, logoPath.takeIf { logoAspect != null }, ow.toFloat() / oh, { UUID.randomUUID().toString() }) { l ->
            if (l is ImageLayer) {
                app.lumen.editor.engine.LayerMath.Extent(l.scale / 2f, l.scale * wPx * (logoAspect ?: 1f) / 2f / h)
            } else {
                app.lumen.editor.engine.LayerRenderer.measure(l, wPx, h) { null }
            }
        }
        if (layers.isEmpty()) return false
        applyStep { it.copy(layers = it.layers + layers) }
        return true
    }

    /** Full-resolution source with committed clone strokes applied. */
    suspend fun loadFullRes(maxSide: Int): Bitmap {
        val decoded = ImageIO.decode(draft!!.sources.first(), maxSide)
        // Denoise runs here at export resolution (same relative radii as the preview), never as a stretched preview patch.
        val full = withContext(Dispatchers.Default) { app.lumen.editor.engine.DenoiseBitmap.apply(decoded, history.current.adjust.denoise) }
        if (full !== decoded) decoded.recycle()
        val clone = history.current.clone
        val removal = history.current.removal
        val restore = history.current.restore
        val colorize = history.current.colorize
        if (clone.strokes.isEmpty() && removal.patches.isEmpty() && restore.patches.isEmpty() && colorize.mapId == null) return full
        val cloned = withContext(Dispatchers.Default) { ClonePatch.apply(full, clone) }
        if (cloned !== full) full.recycle()
        val patched = withContext(Dispatchers.Default) { ObjectRemoval.applyPatches(cloned, removal.patches) { patchStore?.load(it) } }
        if (patched !== cloned) cloned.recycle()
        val restored = withContext(Dispatchers.Default) { ObjectRemoval.applyPatches(patched, restore.patches, restore.strength) { patchStore?.load(it) } }
        if (restored !== patched) patched.recycle()
        // Colourise last, with this resolution's own L and the same ab map as the preview (13 A5).
        val colored = withContext(Dispatchers.Default) { colorized(restored, colorize) }
        if (colored !== restored) restored.recycle()
        return colored
    }

    suspend fun saveThumbnail(bitmap: Bitmap) = store.saveThumbnail(draftId, bitmap)

    private fun afterChange() {
        canUndo = history.canUndo
        canRedo = history.canRedo
        refreshPreview()
        refreshCutout()
        refreshBokeh()
        refreshFlash()
        refreshSky()
        refreshFace()
        refreshMakeup()
        refreshHair()
        refreshHairWarp()
        refreshBody()
        val d = draft ?: return
        // Keep every image a layer still uses next to the base photo so the draft stays self-contained.
        // The cutout's background photo is a draft source too, so the draft stays self-contained.
        val layerSources = history.current.layers.filterIsInstance<ImageLayer>().map { it.source } + listOfNotNull(history.current.cutout.bgImage) +
            listOfNotNull(history.current.sky.source?.takeUnless { it.startsWith("builtin:") })
        val updated = d.copy(edit = history.current, sources = (listOf(d.sources.first()) + layerSources).distinct())
        draft = updated
        viewModelScope.launch { store.save(updated) }
    }

    /** Re-patches the preview from the original whenever the committed clone strokes differ from what is shown. */
    private fun refreshPreview() {
        val base = original ?: return
        val clone = history.current.clone
        val removal = history.current.removal
        val restore = history.current.restore
        val denoise = history.current.adjust.denoise
        val colorize = history.current.colorize
        val patchesSame = clone == patchedFor && removal == removalFor && restore == restoreFor && denoise == denoiseFor
        if (patchesSame && colorize == colorizeFor) return
        patchedFor = clone
        removalFor = removal
        restoreFor = restore
        denoiseFor = denoise
        colorizeFor = colorize
        patchJob?.cancel()
        val plain = clone.strokes.isEmpty() && removal.patches.isEmpty() && restore.patches.isEmpty() && app.lumen.editor.engine.DenoiseMath.level(denoise) == null
        if (plain && colorize.mapId == null) {
            preview = base
            previewBeforeRestore = null
            uncoloredPreview = null
            patchedCache = null
            return
        }
        // A colour-strength change reuses the patched photo instead of re-patching.
        val cached = patchedCache.takeIf { patchesSame }
        patchJob = viewModelScope.launch {
            val (removed, patched) = cached ?: withContext(Dispatchers.Default) {
                if (plain) {
                    base to base
                } else {
                    val removed = ObjectRemoval.applyPatches(ClonePatch.apply(denoisedBase(base, denoise), clone), removal.patches) { patchStore?.load(it) }
                    removed to ObjectRemoval.applyPatches(removed, restore.patches, restore.strength) { patchStore?.load(it) }
                }
            }
            patchedCache = removed to patched
            val (colored, before) = withContext(Dispatchers.Default) {
                colorized(patched, colorize) to (if (patched !== removed) colorized(removed, colorize) else null)
            }
            uncoloredPreview = patched
            previewBeforeRestore = before
            preview = colored
        }
    }

    private var colorizeFor: app.lumen.editor.model.ColorizeState? = null
    // (photo without restoration, photo with it) for the current patch state, before colourising.
    private var patchedCache: Pair<Bitmap, Bitmap>? = null

    private var removalFor: app.lumen.editor.model.RemovalState? = null
    private var denoiseFor = 0

    // The denoised preview decode for one level; the base every patch and retouch is computed on.
    private var denoiseCache: Triple<Bitmap, Int, Bitmap>? = null

    /** [base] denoised at [level] (DenoiseBitmap at preview resolution), cached; [base] itself when denoise is off. Off the main thread. */
    private fun denoisedBase(base: Bitmap, level: Int): Bitmap {
        if (app.lumen.editor.engine.DenoiseMath.level(level) == null) return base
        synchronized(this) { denoiseCache?.takeIf { it.first === base && it.second == level }?.let { return it.third } }
        val out = app.lumen.editor.engine.DenoiseBitmap.apply(base, level)
        synchronized(this) { denoiseCache = Triple(base, level, out) }
        return out
    }
    private var restoreFor: app.lumen.editor.model.RestoreState? = null

    companion object {
        const val PREVIEW_MAX_SIDE = 2048
        /** Removal patch kind of the flyaway fix (13 B11), replaced as a group when run again. */
        private const val FLYAWAY = "flyaway"
        // Removal patch kinds of batch 31 (13 C3, A6, A7, B13); the one-tap ones are replaced as a group when run again.
        private const val TEXT_KIND = "text"
        private const val TEXT_EDIT_KIND = "textedit"
        private const val SCRATCH_KIND = "scratch"
        private const val GLARE_KIND = "glare"
        private const val BODY_SKIN_KIND = "bodyskin"
        private const val TATTOO_KIND = "tattoo"
        /** "Xoá chữ" hole: the detected text core grown by this × its height (a little under the 0.6 used for reading). */
        private const val TEXT_HOLE_PAD = 0.5f
        /** Soft rim of the repair patches, fraction of the short side (~6 px on the 2048 px preview). */
        private const val REPAIR_FEATHER = 0.003f
        private const val GRID_SIDE = 1024
        private const val MIN_BODY_SKIN_COVERAGE = 0.003f
        private const val BODY_SKIN_AMOUNT = 0.7f
        // Colour match starts a little under full so skin keeps some of its own warmth (13 A4).
        private const val MATCH_STRENGTH = 0.8f
        // A pasted picture matched fully often takes on the background tint on skin; 70 % looks natural, the slider goes to 100.
        private const val TONE_STRENGTH = 0.7f
        // Review focus: under 0.5 % of pixels is "no subject", not worth saving.
        private const val MIN_SUBJECT_COVERAGE = 0.005f
        private const val MIN_HAIR_COVERAGE = 0.002f
        private const val MIN_TAP_COVERAGE = 0.0002f
        private const val FACE_MASK_SIDE = 1024
        private const val LAYER_MAX_SIDE = 1024
    }
}
