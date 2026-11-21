package app.lumen.editor.ui.idphoto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.R
import app.lumen.editor.data.ImageIO
import app.lumen.editor.data.ModelDownloader
import app.lumen.editor.data.ModelPack
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.data.ModelStore
import app.lumen.editor.engine.FaceMasks
import app.lumen.editor.engine.FaceRender
import app.lumen.editor.engine.FaceWarp
import app.lumen.editor.engine.IdCheck
import app.lumen.editor.engine.IdHead
import app.lumen.editor.engine.IdPhotoChecks
import app.lumen.editor.engine.IdPhotoFrame
import app.lumen.editor.engine.IdPhotoRender
import app.lumen.editor.engine.IdPhotoSpec
import app.lumen.editor.engine.IdPhotoSpecs
import app.lumen.editor.engine.IdPrintSheet
import app.lumen.editor.engine.JpegDpi
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceDetector
import app.lumen.editor.engine.ai.ModelRunner
import app.lumen.editor.engine.ai.Segmenter
import app.lumen.editor.engine.ai.SegmenterMath
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FaceState
import app.lumen.editor.ui.editor.tools.autoBeauty
import app.lumen.editor.ui.i18n.Strings
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Ảnh thẻ" (13 E5). Holds the decoded photo, the face, the person matte and the user's choices; every change recomposes
 * the final photo at the spec's exact pixel size with [IdPhotoRender], and that one bitmap is shown, saved and tiled.
 */
class IdPhotoViewModel(
    private val path: String,
    private val models: ModelRunner?,
    private val modelStore: ModelStore?,
    private val detector: FaceDetector?,
    val downloads: ModelDownloader?,
) : ViewModel() {

    /** loading → ready, or noface / failed. */
    var status by mutableStateOf("loading"); private set
    var message by mutableStateOf<String?>(null); private set
    var specId by mutableStateOf(IdPhotoSpecs.ALL[1].id); private set
    var customW by mutableFloatStateOf(30f); private set
    var customH by mutableFloatStateOf(40f); private set
    var background by mutableIntStateOf(IdPhotoSpecs.ALL[1].background); private set
    var beauty by mutableStateOf(false); private set
    var male by mutableStateOf(false); private set
    var sizeAdjust by mutableFloatStateOf(0f); private set
    var heightAdjust by mutableFloatStateOf(0f); private set
    var result by mutableStateOf<Bitmap?>(null); private set
    var checks by mutableStateOf<List<IdCheck>>(emptyList()); private set
    var saving by mutableStateOf(false); private set
    /** Portrait pack offered before the cutout; "Later" falls back to the bundled subject model. */
    var missingPack by mutableStateOf<ModelPack?>(null); private set

    val spec: IdPhotoSpec get() = if (specId == IdPhotoSpecs.CUSTOM) IdPhotoSpecs.custom(customW, customH) else IdPhotoSpecs.byId(specId) ?: IdPhotoSpecs.ALL[1]

    private var source: Bitmap? = null
    private var srcPx: IntArray? = null
    private var face: Face? = null
    private var faceCount = 0
    private var head: IdHead? = null
    private var matte: ByteArray? = null
    private var matteW = 0
    private var matteH = 0
    // Beautified pixels for (male) — re-rendered only when beauty settings change.
    private var beautyPx: Pair<Boolean, IntArray>? = null
    private var composeJob: Job? = null

    init {
        downloads?.let { d ->
            viewModelScope.launch {
                d.outcomes.collect { o ->
                    when (o) {
                        is ModelDownloader.Outcome.Installed -> if (missingPack?.id == o.pack.id) {
                            missingPack = null
                            cutout("portrait")
                        }
                        is ModelDownloader.Outcome.Corrupt -> message = Strings.t(R.string.pack_download_corrupt)
                        is ModelDownloader.Outcome.Failed -> message = app.lumen.editor.ui.common.downloadFailureMessage(o)
                        is ModelDownloader.Outcome.Cancelled -> Unit
                    }
                }
            }
        }
        load()
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val bmp = ImageIO.decode(path, DECODE_SIDE)
                source = bmp
                srcPx = withContext(Dispatchers.Default) { IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) } }
                // MediaPipe gets its own copy: closing its image may recycle the bitmap it wraps.
                val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                val faces = try {
                    detector?.detect(copy).orEmpty()
                } finally {
                    copy.recycle()
                }
                val usable = faces.filter { !it.tooSmall }
                if (usable.isEmpty()) {
                    status = "noface"
                    return@launch
                }
                faceCount = faces.size
                face = usable.maxBy { (it.right - it.left) * (it.bottom - it.top) }
                if (modelStore?.isInstalled(ModelPacks.PORTRAIT) == false) missingPack = ModelPacks.PORTRAIT else cutout("portrait")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                status = "failed"
                message = Strings.t(R.string.id_failed, e.message ?: "?")
            }
        }
    }

    fun downloadPack() {
        missingPack?.let { downloads?.start(it) }
    }

    fun cancelPackDownload() {
        missingPack?.let { downloads?.cancel(it.id) }
    }

    /** "Later" on the pack dialog: cut out with the bundled subject model instead. */
    fun declinePack() {
        if (missingPack == null) return
        missingPack = null
        cutout("subject")
    }

    private fun cutout(mode: String) {
        val bmp = source ?: return
        val f = face ?: return
        val runner = models
        viewModelScope.launch {
            try {
                if (runner == null) error("cutout unavailable")
                val mask = Segmenter.segment(runner, bmp, mode)
                check(SegmenterMath.coverage(mask.alpha) >= MIN_SUBJECT_COVERAGE) { Strings.t(R.string.core_err_no_subject) }
                withContext(Dispatchers.Default) {
                    matte = IdPhotoRender.insetMatte(mask.alpha, mask.width, mask.height)
                    matteW = mask.width
                    matteH = mask.height
                    head = IdPhotoFrame.measure(f, bmp.width, bmp.height, mask)
                }
                status = "ready"
                recompose()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                status = "failed"
                message = Strings.t(R.string.id_failed, e.message ?: "?")
            }
        }
    }

    fun chooseSpec(id: String) {
        specId = id
        background = spec.background
        recompose()
    }

    fun setCustom(widthMm: Float?, heightMm: Float?) {
        widthMm?.let { customW = it.coerceIn(IdPhotoSpecs.MIN_MM, IdPhotoSpecs.MAX_MM) }
        heightMm?.let { customH = it.coerceIn(IdPhotoSpecs.MIN_MM, IdPhotoSpecs.MAX_MM) }
        if (specId == IdPhotoSpecs.CUSTOM) recompose()
    }

    fun chooseBackground(argb: Int) {
        background = argb
        recompose()
    }

    fun setSize(v: Float) {
        sizeAdjust = v
        recompose()
    }

    fun setHeight(v: Float) {
        heightAdjust = v
        recompose()
    }

    fun toggleBeauty() {
        beauty = !beauty
        if (!beauty) recompose()
    }

    fun toggleMale() {
        male = !male
    }

    fun clearMessage() {
        message = null
    }

    /**
     * Light beauty (13 E5 / B8): the face Auto look at [BEAUTY_LEVEL], skin only — reshaping (slim, eye size) is dropped,
     * an ID photo must still look like the person. Rendered once per male setting with the editor's shader on [view].
     */
    suspend fun applyBeauty(view: PreviewView) {
        val bmp = source ?: return
        val f = face ?: return
        if (!beauty || status != "ready") return
        if (beautyPx?.first != male) {
            val edit = autoBeauty(FaceEdit(index = 0, male = male), BEAUTY_LEVEL).copy(slim = 0f, eyeSize = 0f)
            try {
                val faces = listOf(f)
                val render = withContext(Dispatchers.Default) {
                    val scale = min(1f, FACE_MASK_SIDE.toFloat() / max(bmp.width, bmp.height))
                    val gw = max(1, (bmp.width * scale).roundToInt())
                    val gh = max(1, (bmp.height * scale).roundToInt())
                    val (a, b, c) = FaceMasks.bake(faces, listOf(edit), gw, gh)
                    FaceRender(gw, gh, a, b, c, FaceWarp.primitives(faces, listOf(edit), bmp.width.toFloat() / bmp.height))
                }
                view.setFaceRender(render)
                view.setState(EditState(face = FaceState(edits = listOf(edit))), false)
                val out = renderWhenReady(view, bmp)
                beautyPx = male to withContext(Dispatchers.Default) {
                    val sized = if (out.width == bmp.width && out.height == bmp.height) out else out.scale(bmp.width, bmp.height)
                    val px = IntArray(bmp.width * bmp.height)
                    sized.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                    if (sized !== out) sized.recycle()
                    out.recycle()
                    px
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = Strings.t(R.string.id_beauty_failed)
                return
            }
        }
        recompose()
    }

    /** The GL surface of the hidden view appears a moment after composition, so retry until it is ready. */
    private suspend fun renderWhenReady(view: PreviewView, full: Bitmap): Bitmap {
        var waited = 0L
        while (true) {
            try {
                return view.render(full, max(full.width, full.height))
            } catch (e: IllegalStateException) {
                if (e.message?.contains("not ready") != true || waited >= READY_TIMEOUT_MS) throw e
                delay(READY_POLL_MS)
                waited += READY_POLL_MS
            }
        }
    }

    private fun recompose() {
        val bmp = source ?: return
        val px = srcPx ?: return
        val f = face ?: return
        val h = head ?: return
        val m = matte ?: return
        val s = spec
        val pixels = if (beauty) beautyPx?.takeIf { it.first == male }?.second ?: px else px
        val bg = background
        val size = sizeAdjust
        val height = heightAdjust
        composeJob?.cancel()
        composeJob = viewModelScope.launch {
            val (bitmap, list) = withContext(Dispatchers.Default) {
                val framing = IdPhotoFrame.frame(h, s, size, height)
                val out = IdPhotoRender.compose(pixels, bmp.width, bmp.height, m, matteW, matteH, framing.transform, s.widthPx, s.heightPx, bg)
                // Light is judged on the photo as taken, not on the beautified one.
                Bitmap.createBitmap(out, s.widthPx, s.heightPx, Bitmap.Config.ARGB_8888) to
                    IdPhotoChecks.evaluate(f, faceCount, px, bmp.width, bmp.height, h, framing, s)
            }
            result = bitmap
            checks = list
        }
    }

    /** Number of copies on the 4 × 6 in sheet for the current spec. */
    val sheetCopies: Int get() = spec.let { IdPrintSheet.layout(it.widthPx, it.heightPx, it.dpi).cells.size }

    fun savePhoto(context: Context) = save(context) { photo, s -> photo to "lumen_id_${s.id}_${System.currentTimeMillis()}" }

    fun saveSheet(context: Context) = save(context) { photo, s ->
        val layout = IdPrintSheet.layout(photo.width, photo.height, s.dpi)
        check(layout.cells.isNotEmpty()) { Strings.t(R.string.id_sheet_too_big) }
        val sheet = createBitmap(layout.width, layout.height)
        val canvas = Canvas(sheet)
        canvas.drawColor(android.graphics.Color.WHITE)
        for (c in layout.cells) canvas.drawBitmap(photo, c[0].toFloat(), c[1].toFloat(), null)
        // Cut guides: 1 px light grey lines on the pixel just outside each photo edge.
        val guide = Paint().apply { color = GUIDE_COLOR; strokeWidth = 1f }
        for (x in layout.cutsX) canvas.drawLine(x + 0.5f, 0f, x + 0.5f, layout.height.toFloat(), guide)
        for (y in layout.cutsY) canvas.drawLine(0f, y + 0.5f, layout.width.toFloat(), y + 0.5f, guide)
        sheet to "lumen_id_sheet_${s.id}_${System.currentTimeMillis()}"
    }

    private fun save(context: Context, build: (Bitmap, IdPhotoSpec) -> Pair<Bitmap, String>) {
        val photo = result ?: return
        if (saving) return
        val s = spec
        val app = context.applicationContext
        saving = true
        viewModelScope.launch {
            try {
                val (bitmap, name) = withContext(Dispatchers.Default) { build(photo, s) }
                val bytes = withContext(Dispatchers.Default) {
                    val stream = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
                    if (bitmap !== photo) bitmap.recycle()
                    JpegDpi.withDpi(stream.toByteArray(), s.dpi)
                }
                ImageIO.saveBytesToGallery(app, bytes, name, "image/jpeg", "jpg")
                message = Strings.t(R.string.id_saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = Strings.t(R.string.id_save_failed, e.message ?: "?")
            } finally {
                saving = false
            }
        }
    }

    override fun onCleared() {
        source?.recycle()
        source = null
    }

    private companion object {
        const val DECODE_SIDE = 2048
        const val FACE_MASK_SIDE = 1024
        const val BEAUTY_LEVEL = 0.3f
        const val MIN_SUBJECT_COVERAGE = 0.005f
        const val JPEG_QUALITY = 95
        const val READY_POLL_MS = 100L
        const val READY_TIMEOUT_MS = 5_000L
        const val GUIDE_COLOR = 0xFFB0B0B0.toInt()
    }
}
