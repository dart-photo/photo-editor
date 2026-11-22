package app.lumen.editor.ui.collage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.lumen.editor.collage.CollageBackground
import app.lumen.editor.collage.CollageLayout
import android.graphics.RectF
import androidx.core.graphics.scale
import app.lumen.editor.collage.CollageRenderer
import app.lumen.editor.collage.CollageTemplates
import app.lumen.editor.collage.Divider
import app.lumen.editor.collage.FreeLayout
import app.lumen.editor.collage.GrayImage
import app.lumen.editor.collage.ScreenshotStitch
import app.lumen.editor.collage.MemeLayouts
import app.lumen.editor.R
import app.lumen.editor.model.MemeCaption
import app.lumen.editor.model.PosterTemplate
import app.lumen.editor.collage.PosterTemplates
import app.lumen.editor.ui.i18n.Strings
import app.lumen.editor.collage.PolyLayouts
import app.lumen.editor.collage.TemplateRanking
import app.lumen.editor.model.CollageMode
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.ExportOptions
import app.lumen.editor.data.ImageIO
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.History
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class CollageViewModel(private val store: DraftStore, private val draftId: String) : ViewModel() {

    private var draft: Draft? = null
    private var history: History<CollageState>? = null

    var state by mutableStateOf<CollageState?>(null); private set
    var bitmaps by mutableStateOf<List<Bitmap?>>(emptyList()); private set
    var selected by mutableStateOf<Int?>(null)
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    init {
        viewModelScope.launch {
            val d = store.load(draftId) ?: return@launch
            val s = d.collage?.let(CollageBackground::clamp) ?: return@launch
            draft = d
            history = History(s)
            state = s
            bitmaps = loadPreviews(s)
            // A Home screenshot stitch arrives with trimming on but nothing computed yet.
            ensureShotCrops()
        }
    }

    /** Measures the screenshot crops when trimming is on but none match the photos (Home stitch, applied template). */
    fun ensureShotCrops() {
        val s = state ?: return
        if (s.shotTrim && s.shotCrops.size != s.images.size) refreshShotCrops()
    }

    var analysing by mutableStateOf(false); private set

    /** Vertical stitch screenshot trimming (13 E2) on / off; turning it on measures the photos and removes the gaps. */
    fun setShotTrim(on: Boolean) {
        if (!on) { applyStep { it.copy(shotTrim = false) }; return }
        applyStep { it.copy(shotTrim = true, spacing = 0f, cornerRadius = 0f) }
        refreshShotCrops()
    }

    /** Recomputes the crops for the current photo order and orientation, as its own undo step. */
    private fun refreshShotCrops() {
        val s = state ?: return
        if (!s.shotTrim) return
        analysing = true
        viewModelScope.launch {
            val crops = runCatching { withContext(Dispatchers.Default) { ScreenshotStitch.plan(s.images.map { grayOf(it) }) } }.getOrNull()
            analysing = false
            if (crops != null && state?.images == s.images) applyStep { it.copy(shotCrops = crops) }
        }
    }

    /** Grey rows of one photo at a shared 540 px width, 96 sampled columns, so shots of any resolution compare. */
    private suspend fun grayOf(img: CellImage): GrayImage {
        val decoded = ImageIO.decode(img.source, SHOT_ANALYSIS_SIDE)
        val oriented = if (img.quarterTurns % 4 == 0 && !img.flipH) decoded else {
            val m = android.graphics.Matrix().apply { if (img.flipH) postScale(-1f, 1f); postRotate(img.quarterTurns * 90f) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
        }
        val h = (oriented.height * SHOT_WIDTH.toFloat() / oriented.width).toInt().coerceAtLeast(1)
        val scaled = oriented.scale(SHOT_WIDTH, h)
        val row = IntArray(SHOT_WIDTH)
        val data = IntArray(SHOT_COLUMNS * h)
        for (y in 0 until h) {
            scaled.getPixels(row, 0, SHOT_WIDTH, 0, y, SHOT_WIDTH, 1)
            for (c in 0 until SHOT_COLUMNS) {
                val p = row[(c * SHOT_WIDTH + SHOT_WIDTH / 2) / SHOT_COLUMNS]
                data[y * SHOT_COLUMNS + c] = (((p shr 16) and 255) * 77 + ((p shr 8) and 255) * 150 + (p and 255) * 29) shr 8
            }
        }
        return GrayImage(SHOT_COLUMNS, h, data)
    }

    fun update(transform: (CollageState) -> CollageState) {
        state = state?.let(transform)
    }

    fun commit() {
        val h = history ?: return
        val s = state ?: return
        if (h.commit(s)) afterChange()
    }

    fun applyStep(transform: (CollageState) -> CollageState) {
        update(transform)
        commit()
    }

    fun undo() {
        history?.undo()?.let { alignBitmaps(it); state = it; afterChange() }
    }

    fun redo() {
        history?.redo()?.let { alignBitmaps(it); state = it; afterChange() }
    }

    fun setTemplate(template: CollageTemplates.Template) = applyStep { it.copy(templateId = template.id, root = template.root, poly = template.poly) }

    /** Moves polygon handle [handle] by ([dx], [dy]) canvas fractions along its own axis. */
    fun movePolyHandle(handle: Int, dx: Float, dy: Float) = update { s ->
        val poly = s.poly ?: return@update s
        val axisX = poly.handles.getOrNull(handle)?.axis == "x"
        val cur = PolyLayouts.handleValue(poly, handle) ?: return@update s
        s.copy(poly = PolyLayouts.drag(poly, handle, cur + if (axisX) dx else dy))
    }

    fun moveDivider(divider: Divider, delta: Float) = update { it.copy(root = CollageLayout.moveDivider(it.root, divider, delta)) }

    /** Pan/zoom one slot; [cellW]/[cellH] are the cell size in screen pixels. */
    fun transformSlot(slot: Int, panX: Float, panY: Float, zoom: Float, cellW: Float, cellH: Float) {
        val bmp = bitmaps.getOrNull(slot) ?: return
        update { s ->
            if (s.mode != CollageMode.Grid && s.mode != CollageMode.Meme && s.mode != CollageMode.Poster) return@update s     // stitch/free cells show the whole photo, nothing to pan
            val img = s.images[slot]
            val moved = img.copy(zoom = img.zoom * zoom, offsetX = img.offsetX + panX / cellW, offsetY = img.offsetY + panY / cellH)
            val (ow, oh) = CollageRenderer.orientedSize(bmp, img)
            val clamped = CollageRenderer.clampPan(moved, cellW, cellH, ow, oh)
            s.copy(images = s.images.toMutableList().also { it[slot] = clamped })
        }
    }

    fun setMode(mode: CollageMode) = applyStep { s ->
        // First visit to Free: photos still sit at the defaults, so spread them out.
        val untouched = s.images.all { it.cx == 0.5f && it.cy == 0.5f && it.size == 0.45f && it.rotation == 0f }
        when {
            mode == CollageMode.Free && untouched -> s.copy(mode = mode, images = FreeLayout.arrange(s.images, s.aspect))
            // Fill any missing captions with this template's localised defaults; typed ones are kept.
            mode == CollageMode.Meme -> s.copy(mode = mode, memeCaptions = MemeLayouts.captionsFor(s.memeCaptions, memeDefaults(s.memeTemplate)))
            // First visit to Poster starts on the first template; its ratio becomes the canvas ratio.
            mode == CollageMode.Poster -> {
                val t = s.poster ?: PosterTemplates.BUILT_IN.first()
                s.copy(mode = mode, poster = t, aspectW = t.aspectW, aspectH = t.aspectH, posterCaptions = MemeLayouts.captionsFor(s.posterCaptions, posterDefaults(t)))
            }
            else -> s.copy(mode = mode)
        }
    }

    /** Switches meme template; captions restart from the new template's defaults (undo brings the old ones back). */
    fun setMemeTemplate(id: String) = applyStep {
        // Tapping the current template again must not wipe the typed captions.
        if (it.memeTemplate == id && it.memeCaptions.isNotEmpty()) return@applyStep it
        it.copy(memeTemplate = id, memeCaptions = MemeLayouts.captionsFor(emptyList(), memeDefaults(id)))
    }

    /** Live caption edit; call [commit] when the edit is finished. */
    fun updateCaption(index: Int, transform: (MemeCaption) -> MemeCaption) = update { s ->
        val caps = MemeLayouts.captionsFor(s.memeCaptions, memeDefaults(s.memeTemplate))
        if (index !in caps.indices) return@update s
        s.copy(memeCaptions = caps.toMutableList().also { it[index] = transform(it[index]) })
    }

    /** Switches poster template (built-in or saved); texts restart from its defaults, undo brings the old ones back. */
    fun setPosterTemplate(t: PosterTemplate) = applyStep {
        if (it.poster?.id == t.id && it.posterCaptions.isNotEmpty()) return@applyStep it
        it.copy(poster = t, aspectW = t.aspectW, aspectH = t.aspectH, posterCaptions = posterDefaults(t).map { d -> MemeCaption(d) })
    }

    /** Live poster text edit; call [commit] when the edit is finished. */
    fun updatePosterCaption(index: Int, transform: (MemeCaption) -> MemeCaption) = update { s ->
        val t = s.poster ?: return@update s
        val caps = MemeLayouts.captionsFor(s.posterCaptions, posterDefaults(t))
        if (index !in caps.indices) return@update s
        s.copy(posterCaptions = caps.toMutableList().also { it[index] = transform(it[index]) })
    }

    private fun posterDefaults(t: PosterTemplate): List<String> = PosterTemplates.defaults(t) { key -> POSTER_LABELS[key]?.let { Strings.t(it) } ?: "" }

    private fun memeDefaults(id: String): List<String> = (MEME_DEFAULTS[id] ?: MEME_DEFAULTS.getValue("meme_classic")).map { Strings.t(it) }

    /** Free mode: scatter the photos again from a clean grid. */
    fun rearrangeFree() = applyStep { it.copy(images = FreeLayout.arrange(it.images, it.aspect)) }

    /** Free mode "Nổi lên": the selected photo one step up; previews stay index-aligned and the selection follows it. */
    fun raiseFree(index: Int) {
        reorderFree(index, FreeLayout.raise(state?.images ?: return, index))
    }

    /** Free mode "Chìm xuống": one step down. */
    fun lowerFree(index: Int) {
        reorderFree(index, FreeLayout.lower(state?.images ?: return, index))
    }

    private fun reorderFree(index: Int, result: Pair<List<app.lumen.editor.model.CellImage>, Int>) {
        val (images, to) = result
        if (to == index) return
        applyStep { it.copy(images = images) }
        bitmaps = bitmaps.toMutableList().also { list -> if (index in list.indices && to in list.indices) java.util.Collections.swap(list, index, to) }
        selected = to
    }

    /** Free mode: drag by ([dx], [dy]) canvas fractions, scale by [zoom], turn by [degrees]. */
    fun transformFree(index: Int, dx: Float, dy: Float, zoom: Float, degrees: Float) = update { s ->
        val img = s.images.getOrNull(index) ?: return@update s
        val moved = img.copy(cx = img.cx + dx, cy = img.cy + dy, size = img.size * zoom, rotation = img.rotation + degrees)
        s.copy(images = s.images.toMutableList().also { it[index] = FreeLayout.clamp(moved) })
    }

    /** Undo/redo can change the photo order; reorder the decoded previews to match by source. */
    private fun alignBitmaps(target: CollageState) {
        val old = state ?: return
        if (old.images.map { it.source } == target.images.map { it.source }) return
        val pool = old.images.indices.toMutableList()
        bitmaps = target.images.map { img ->
            val k = pool.firstOrNull { old.images[it].source == img.source }
            if (k != null) pool.remove(k)
            k?.let { bitmaps.getOrNull(it) }
        }
    }

    fun rotateSlot(slot: Int) {
        rotateSlotStep(slot)
        refreshShotCrops()
    }

    fun flipSlot(slot: Int) {
        flipSlotStep(slot)
        refreshShotCrops()
    }

    private fun rotateSlotStep(slot: Int) = applyStep { s ->
        val img = s.images.getOrNull(slot) ?: return@applyStep s
        // Pan limits depend on orientation, so reset them with the turn.
        s.copy(images = s.images.toMutableList().also { it[slot] = img.copy(quarterTurns = (img.quarterTurns + 1) % 4, zoom = 1f, offsetX = 0f, offsetY = 0f) })
    }

    private fun flipSlotStep(slot: Int) = applyStep { s ->
        val img = s.images.getOrNull(slot) ?: return@applyStep s
        s.copy(images = s.images.toMutableList().also { it[slot] = img.copy(flipH = !img.flipH) })
    }

    /** Built-in layouts for this photo count, best match for the photos' shapes first. */
    fun suggestedTemplates(): List<CollageTemplates.Template> {
        val s = state ?: return emptyList()
        val aspects = s.images.indices.map { i ->
            bitmaps.getOrNull(i)?.let { CollageRenderer.orientedSize(it, s.images[i]).let { (w, h) -> w.toFloat() / h } } ?: 1f
        }
        // Polygon templates follow the ranked split trees; the ranking only understands trees.
        return TemplateRanking.rank(CollageTemplates.treeFor(s.images.size), aspects, s.aspect) + CollageTemplates.polyFor(s.images.size)
    }

    fun swap(a: Int, b: Int) {
        if (a == b) return
        applyStep { s ->
            val imgs = s.images.toMutableList()
            val t = imgs[a]; imgs[a] = imgs[b].copy(zoom = 1f, offsetX = 0f, offsetY = 0f); imgs[b] = t.copy(zoom = 1f, offsetX = 0f, offsetY = 0f)
            s.copy(images = imgs)
        }
        bitmaps = bitmaps.toMutableList().also { val t = it[a]; it[a] = it[b]; it[b] = t }
        refreshShotCrops()
    }

    /** Copies the picked photo in right away (the URI is a temporary grant); [onFailed] when it cannot be read. */
    fun replace(slot: Int, uri: Uri, onFailed: () -> Unit = {}) {
        viewModelScope.launch {
            val path = try {
                store.importSource(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onFailed()
                return@launch
            }
            val bmp = runCatching { ImageIO.decode(path, PREVIEW_MAX_SIDE) }.getOrNull()
            applyStep { s -> s.copy(images = s.images.toMutableList().also { it[slot] = CellImage(path) }) }
            bitmaps = bitmaps.toMutableList().also { it[slot] = bmp }
            draft = draft?.copy(sources = state?.images?.map { it.source }.orEmpty())
            refreshShotCrops()
        }
    }

    /** Full-quality export: each photo is decoded at the size its cell actually needs. */
    suspend fun export(context: Context, options: ExportOptions = ExportOptions(maxSide = EXPORT_LONG_SIDE)): Bitmap = withContext(Dispatchers.Default) {
        val longSide = options.maxSide
        val s = state ?: error("No collage")
        val w: Int
        val h: Int
        // Each cell of a stitched strip is decoded at its own size.
        val rects: Map<Int, RectF>
        if (s.mode == CollageMode.Free) {
            if (s.aspect >= 1f) { w = longSide; h = (longSide / s.aspect).toInt() } else { h = longSide; w = (longSide * s.aspect).toInt() }
            rects = s.images.indices.associateWith { CollageRenderer.freeRect(s, it, CollageRenderer.aspectOf(s, bitmaps, it), w.toFloat(), h.toFloat()) }
        } else if (s.mode == CollageMode.StitchVertical || s.mode == CollageMode.StitchHorizontal) {
            val sizes = CollageRenderer.slotSizes(s, bitmaps)
            var cross = min(longSide, STITCH_MAX_CROSS_SIDE)
            var plan = CollageRenderer.stitchLayout(s, sizes, cross)
            // A 30,000 px strip at full width would not fit in memory, so shrink it to a pixel budget.
            val pixels = plan.width.toLong() * plan.height
            if (pixels > STITCH_MAX_PIXELS) {
                cross = (cross * sqrt(STITCH_MAX_PIXELS.toDouble() / pixels)).toInt().coerceAtLeast(1)
                plan = CollageRenderer.stitchLayout(s, sizes, cross)
            }
            w = plan.width; h = plan.height
            // A cropped photo (subtitle band, trimmed screenshot) is drawn whole, so it is decoded for its full height.
            rects = plan.cells.mapIndexed { i, c ->
                val shown = (plan.sourceBottom[i] - plan.sourceTop[i]).coerceAtLeast(1e-3f)
                i to RectF(c.left.toFloat(), c.top.toFloat(), c.right.toFloat(), c.top + (c.bottom - c.top) / shown)
            }.toMap()
        } else {
            if (s.aspect >= 1f) { w = longSide; h = (longSide / s.aspect).toInt() } else { h = longSide; w = (longSide * s.aspect).toInt() }
            // Meme cells can repeat a photo; decode it for its largest cell.
            rects = CollageRenderer.slotRects(s, bitmaps, w.toFloat(), h.toFloat())
                .groupBy({ it.first }, { it.second }).mapValues { (_, list) -> list.maxBy { it.width() * it.height() } }
        }
        val full = coroutineScope {
            s.images.mapIndexed { slot, img ->
                async {
                    val r = rects[slot] ?: return@async null
                    val zoom = if (s.mode == CollageMode.Grid || s.mode == CollageMode.Meme || s.mode == CollageMode.Poster) img.zoom * 1.25f else 1f
                    val need = ceil(max(r.width(), r.height()) * zoom).toInt().coerceIn(256, 6000)
                    runCatching { ImageIO.decode(img.source, need) }.getOrNull()
                }
            }.awaitAll()
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        CollageRenderer.draw(Canvas(out), w.toFloat(), h.toFloat(), s, full)
        ImageIO.saveToGallery(context, out, "lumen_collage_${System.currentTimeMillis()}", options.format, options.quality)
        saveThumbnail()
        out
    }

    suspend fun saveThumbnail() {
        val s = state ?: return
        val w = 360
        val h = (w / s.aspect).toInt().coerceAtLeast(1)
        val thumb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        CollageRenderer.draw(Canvas(thumb), w.toFloat(), h.toFloat(), s, bitmaps)
        store.saveThumbnail(draftId, thumb)
    }

    private suspend fun loadPreviews(s: CollageState): List<Bitmap?> = coroutineScope {
        s.images.map { img -> async { runCatching { ImageIO.decode(img.source, PREVIEW_MAX_SIDE) }.getOrNull() } }.awaitAll()
    }

    private fun afterChange() {
        val h = history ?: return
        canUndo = h.canUndo
        canRedo = h.canRedo
        val d = draft ?: return
        val updated = d.copy(collage = h.current, sources = h.current.images.map { it.source }.distinct())
        draft = updated
        viewModelScope.launch { store.save(updated) }
    }

    companion object {
        const val PREVIEW_MAX_SIDE = 1024
        const val EXPORT_LONG_SIDE = 3000
        const val STITCH_MAX_CROSS_SIDE = 4000
        const val STITCH_MAX_PIXELS = 50_000_000L
        private const val SHOT_ANALYSIS_SIDE = 1280
        private const val SHOT_WIDTH = 540
        private const val SHOT_COLUMNS = 96

        /** Localised default text per poster text key (PosterText.key). */
        val POSTER_LABELS: Map<String, Int> = mapOf(
            "title" to R.string.poster_def_title, "subtitle" to R.string.poster_def_subtitle, "date" to R.string.poster_def_date,
            "birthday" to R.string.poster_def_birthday, "name" to R.string.poster_def_name, "sale_badge" to R.string.poster_def_sale_badge,
            "sale" to R.string.poster_def_sale, "sale_sub" to R.string.poster_def_sale_sub, "quote" to R.string.poster_def_quote,
            "author" to R.string.poster_def_author, "couple" to R.string.poster_def_couple, "save_date" to R.string.poster_def_save_date,
            "story" to R.string.poster_def_story, "event_tag" to R.string.poster_def_event_tag, "event" to R.string.poster_def_event,
            "place" to R.string.poster_def_place, "time" to R.string.poster_def_time, "headline" to R.string.poster_def_headline,
            "body" to R.string.poster_def_body, "dish" to R.string.poster_def_dish, "price" to R.string.poster_def_price,
            "shop" to R.string.poster_def_shop, "mag" to R.string.poster_def_mag, "cover" to R.string.poster_def_cover,
            "issue" to R.string.poster_def_issue,
        )

        /** Default caption text per meme template box, in box order. */
        val MEME_DEFAULTS: Map<String, List<Int>> = mapOf(
            "meme_classic" to listOf(R.string.meme_def_top, R.string.meme_def_bottom),
            "meme_caption" to listOf(R.string.meme_def_caption),
            "meme_poster" to listOf(R.string.meme_def_poster_title, R.string.meme_def_poster_sub),
            "meme_choice" to listOf(R.string.meme_def_choice_no, R.string.meme_def_choice_yes),
            "meme_compare" to listOf(R.string.meme_def_expect, R.string.meme_def_reality),
            "meme_four" to listOf(R.string.meme_def_four_1, R.string.meme_def_four_2, R.string.meme_def_four_3, R.string.meme_def_four_4),
            "meme_buttons" to listOf(R.string.meme_def_button_1, R.string.meme_def_button_2),
            "meme_levels" to listOf(R.string.meme_def_levels_1, R.string.meme_def_levels_2, R.string.meme_def_levels_3, R.string.meme_def_levels_4),
            "meme_labels" to listOf(R.string.meme_def_label_1, R.string.meme_def_label_2, R.string.meme_def_label_3),
            "meme_post" to listOf(R.string.meme_def_post_name, R.string.meme_def_post_handle, R.string.meme_def_post_body),
            "meme_vs" to listOf(R.string.meme_def_vs_1, R.string.meme_def_vs_2, R.string.meme_def_vs_badge),
            "meme_strip" to listOf(R.string.meme_def_strip_1, R.string.meme_def_strip_2, R.string.meme_def_strip_3),
            "meme_nobody" to listOf(R.string.meme_def_nobody_1, R.string.meme_def_nobody_2),
            "meme_chart" to listOf(
                R.string.meme_def_chart_1, R.string.meme_def_chart_2, R.string.meme_def_chart_3, R.string.meme_def_chart_4, R.string.meme_def_chart_5,
                R.string.meme_def_chart_6, R.string.meme_def_chart_7, R.string.meme_def_chart_8, R.string.meme_def_chart_9,
            ),
        )
    }
}
