package app.lumen.editor.ui.slideshow

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import app.lumen.editor.engine.MusicDecoder
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.ModelPacks
import app.lumen.editor.engine.BeatFx
import app.lumen.editor.engine.BeatFxPixels
import app.lumen.editor.engine.BeatStyle
import app.lumen.editor.engine.BeatTiming
import app.lumen.editor.engine.MusicTrim
import app.lumen.editor.engine.SlideshowFrame
import app.lumen.editor.engine.Transition
import app.lumen.editor.ui.common.formatPackSize
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.launch
import java.util.Locale

private val TRANSITIONS = listOf(Transition.Fade to R.string.slide_fade, Transition.Slide to R.string.slide_slide, Transition.KenBurns to R.string.slide_kenburns)
private val BEAT_STYLES = listOf(
    BeatStyle.Mix to R.string.slide_beat_mix, BeatStyle.Punch to R.string.slide_beat_punch, BeatStyle.Shake to R.string.slide_beat_shake,
    BeatStyle.Glitch to R.string.slide_beat_glitch, BeatStyle.Flash to R.string.slide_beat_flash, BeatStyle.Cuts to R.string.slide_beat_cuts,
)

@Composable
fun SlideshowScreen(vm: SlideshowViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exporting = vm.progress != null
    var selected by remember { mutableStateOf<Int?>(null) }

    BackHandler { if (exporting) vm.cancel() else onClose() }

    fun save() {
        scope.launch {
            try {
                val size = vm.export(context)
                if (size != null) Toast.makeText(context, Strings.t(R.string.slide_saved, size.first, size.second), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, Strings.t(R.string.slide_failed, e.message.orEmpty()), Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose, enabled = !exporting) { Text("‹ " + stringResource(R.string.core_done)) }
            Text(stringResource(R.string.slide_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = ::save, enabled = !exporting && vm.photos.size >= SlideshowViewModel.MIN_PHOTOS && vm.previews.isNotEmpty()) {
                Text(stringResource(R.string.core_save))
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            if (vm.previews.isEmpty()) CircularProgressIndicator() else app.lumen.editor.ui.common.ZoomFrame(vm.aspect, Modifier.fillMaxSize()) {
                // The output frame fits this area for any ratio; photos are cover-fitted and beat-zoomed, so they are
                // larger than the frame and ZoomFrame clips them.
                SlideshowPreview(vm, Modifier.fillMaxSize())
            }
        }

        if (exporting) {
            Column(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
                Text(stringResource(R.string.slide_exporting, ((vm.progress ?: 0f) * 100).toInt()))
                LinearProgressIndicator(progress = { vm.progress ?: 0f }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                OutlinedButton(onClick = vm::cancel) { Text(stringResource(R.string.core_cancel)) }
            }
            return@Column
        }

        PhotoStrip(vm, selected) { selected = it }

        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            SlideshowPresetSection(vm)
            ChipRow(stringResource(R.string.slide_format)) {
                FilterChip(selected = vm.format == SlideFormat.Mp4, onClick = { vm.format = SlideFormat.Mp4; vm.sizeIndex = 0 }, label = { Text(stringResource(R.string.slide_mp4)) })
                FilterChip(selected = vm.format == SlideFormat.Gif, onClick = { vm.format = SlideFormat.Gif; vm.sizeIndex = 0 }, label = { Text("GIF") })
            }
            ChipRow(stringResource(R.string.slide_length)) {
                app.lumen.editor.data.SlideshowLook.LENGTHS.forEach { len ->
                    FilterChip(selected = vm.length == len, onClick = { vm.setVideoLength(len) }, label = { Text(lengthLabel(len)) })
                }
            }
            MusicSection(vm)
            if (vm.music == null) {
                ChipRow(stringResource(R.string.slide_transition)) {
                    TRANSITIONS.forEach { (t, label) -> FilterChip(selected = vm.transition == t, onClick = { vm.transition = t }, label = { Text(stringResource(label)) }) }
                }
            }
            ChipRow(stringResource(R.string.slide_ratio)) {
                SlideshowViewModel.RATIOS.forEach { r -> FilterChip(selected = vm.ratio == r, onClick = { vm.ratio = r }, label = { Text("${r.first}:${r.second}") }) }
            }
            ChipRow(stringResource(R.string.slide_size)) {
                val sides = if (vm.format == SlideFormat.Gif) SlideshowViewModel.GIF_SIDES else SlideshowViewModel.VIDEO_SIDES
                sides.forEachIndexed { i, side ->
                    val label = if (vm.format == SlideFormat.Gif) "$side px" else if (side >= 1920) "1080p" else "720p"
                    FilterChip(selected = vm.sizeIndex == i, onClick = { vm.sizeIndex = i }, label = { Text(label) })
                }
            }
            if (vm.format == SlideFormat.Gif) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text(stringResource(R.string.slide_dither), modifier = Modifier.weight(1f))
                    Switch(checked = vm.dither, onCheckedChange = { vm.dither = it })
                }
            }
            val total = vm.plan().frameCount.toFloat() / vm.fps
            Text(stringResource(R.string.slide_total, String.format(Locale.ROOT, "%.1f", total)), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun ChipRow(label: String, content: @Composable () -> Unit) {
    Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) { content() }
}

/** "15 giây", "30 giây", "1 phút". */
@Composable
internal fun lengthLabel(seconds: Float): String =
    if (seconds >= 60f) stringResource(R.string.slide_len_min, (seconds / 60f).toInt()) else stringResource(R.string.slide_len_s, seconds.toInt())

/** One song for the show: pick it, download the beat model if needed, choose its part on the beat waveform and the beat effect. */
@Composable
private fun MusicSection(vm: SlideshowViewModel) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) vm.pickMusic(uri, displayName(context, uri))
    }
    Text(stringResource(R.string.slide_music), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    val music = vm.music
    val busy = vm.musicProgress
    val name = music?.name ?: vm.source?.second
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { pick.launch("audio/*") }, enabled = busy == null) { Text(stringResource(R.string.slide_music_pick)) }
        if (name != null || busy != null) {
            Text("♪ " + name.orEmpty(), maxLines = 1, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            TextButton(onClick = vm::removeMusic) { Text(stringResource(R.string.slide_music_remove)) }
        }
    }
    if (name == null && busy == null) Text(stringResource(R.string.slide_music_hint), style = MaterialTheme.typography.bodySmall)
    if (busy != null) {
        Text(stringResource(if (vm.readingSong) R.string.slide_music_reading else R.string.slide_music_analysing, (busy * 100).toInt()), style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(progress = { busy }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
    }
    if (vm.pendingOverview != null && busy == null) {
        val progress by (vm.downloadProgress ?: return).collectAsState()
        val p = progress[ModelPacks.BEAT.id]
        if (p != null) {
            LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        } else {
            OutlinedButton(onClick = vm::downloadBeatModel) { Text(stringResource(R.string.slide_music_download, formatPackSize(ModelPacks.BEAT.bytes))) }
        }
    }
    vm.musicError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    if (music != null) {
        BeatTrimmer(vm, music)
        if (vm.format == SlideFormat.Gif) Text(stringResource(R.string.slide_music_gif), style = MaterialTheme.typography.bodySmall)
        ChipRow(stringResource(R.string.slide_beat_style)) {
            BEAT_STYLES.forEach { (st, label) -> FilterChip(selected = vm.beatStyle == st, onClick = { vm.beatStyle = st }, label = { Text(stringResource(label)) }) }
        }
    }
}

/**
 * CapCut-style music trimmer: a frame as long as the video stays in the middle and the song's waveform slides under it.
 * Dots under the waveform are the beats (bigger on downbeats) and the ticks inside the frame are where photos change.
 */
@Composable
private fun BeatTrimmer(vm: SlideshowViewModel, music: SlideMusic) {
    val o = music.overview
    val w = music.window
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val inset = with(density) { 36.dp.toPx() }
    val cuts = (vm.plan() as? BeatTiming)?.cuts ?: FloatArray(0)
    val loudest = remember(o) { o.peaks.maxOrNull()?.takeIf { it > 0f } ?: 1f }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val cd = stringResource(R.string.slide_trim_cd)
    Canvas(
        Modifier.fillMaxWidth().height(84.dp).padding(top = 6.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            // The waveform reaches the screen edges, where a drag would otherwise be the system Back gesture.
            .systemGestureExclusion()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dx ->
                    change.consume()
                    val frameW = (widthPx - 2 * inset).coerceAtLeast(1f)
                    val len = vm.music?.window?.length ?: return@detectHorizontalDragGestures
                    vm.dragMusic(-dx / (frameW / len))
                }
            }
            .semantics { contentDescription = cd },
    ) {
        val frameL = inset
        val frameR = size.width - inset
        val pxPerSec = (frameR - frameL) / w.length.coerceAtLeast(0.1f)
        fun x(t: Float) = frameL + (t - w.start) * pxPerSec
        val waveTop = 0f
        val waveH = size.height * 0.62f
        val mid = waveTop + waveH / 2f
        // Waveform: one bar per 0.1 s.
        val step = 1f / MusicDecoder.PEAKS_PER_SECOND
        val barW = maxOf(1f, pxPerSec * step * 0.7f)
        val first = maxOf(0, ((w.start - frameL / pxPerSec) / step).toInt())
        val last = minOf(o.peaks.size - 1, ((w.start + (size.width - frameL) / pxPerSec) / step).toInt() + 1)
        for (i in first..last) {
            val t = i * step
            val xx = x(t)
            val inFrame = t >= w.start && t < w.end
            val hgt = maxOf(2f, o.peaks[i] / loudest * waveH)
            drawRect(if (inFrame) colors.primary else colors.outlineVariant, androidx.compose.ui.geometry.Offset(xx, mid - hgt / 2f), androidx.compose.ui.geometry.Size(barW, hgt))
        }
        // Beats as dots under the waveform.
        val dotY = waveH + (size.height - waveH) * 0.45f
        val downs = music.downbeats
        for (b in music.beats) {
            val xx = x(b)
            if (xx < 0f || xx > size.width) continue
            val down = downs.any { kotlin.math.abs(it - b) < 0.03f }
            val inFrame = b >= w.start && b < w.end
            drawCircle(if (inFrame) (if (down) colors.tertiary else colors.primary) else colors.outline, radius = if (down) 5.dp.toPx() else 2.5f.dp.toPx(), center = androidx.compose.ui.geometry.Offset(xx, dotY))
        }
        // Where the photos change.
        for (c in cuts.drop(1)) {
            val xx = x(w.start + c)
            drawLine(colors.tertiary, androidx.compose.ui.geometry.Offset(xx, waveTop), androidx.compose.ui.geometry.Offset(xx, waveH), strokeWidth = 2.dp.toPx())
        }
        // Dim outside the frame, then the frame itself.
        drawRect(colors.surface.copy(alpha = 0.55f), size = androidx.compose.ui.geometry.Size(frameL, size.height))
        drawRect(colors.surface.copy(alpha = 0.55f), topLeft = androidx.compose.ui.geometry.Offset(frameR, 0f), size = androidx.compose.ui.geometry.Size(size.width - frameR, size.height))
        drawRoundRect(colors.primary, topLeft = androidx.compose.ui.geometry.Offset(frameL, 0f), size = androidx.compose.ui.geometry.Size(frameR - frameL, size.height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
    }
    val bpm = music.bpm
    Text(
        stringResource(R.string.slide_trim, MusicTrim.label(w.start), MusicTrim.label(w.end), MusicTrim.label(w.length)) +
            (if (bpm != null) " · $bpm BPM" else ""),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        stringResource(if (bpm == null) R.string.slide_music_nobeat else R.string.slide_trim_drag),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
    )
}

private fun displayName(context: android.content.Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment.orEmpty()

/**
 * Loops the show on the preview photos at the output frame rate, drawn by the same code as the export. With music the
 * song plays and drives the clock, so the cuts land on what you hear.
 */
@Composable
private fun SlideshowPreview(vm: SlideshowViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val music = vm.music
    val exporting = vm.progress != null
    val plan = remember(vm.photos, vm.length, vm.transition, vm.format, music, vm.beatStyle) { vm.plan() }
    var frame by remember { mutableIntStateOf(0) }
    // One player per song: moving the music part only seeks it.
    val songUri = music?.uri
    val player = remember(songUri, exporting) {
        if (songUri == null || exporting) null
        else runCatching { MediaPlayer().apply { setDataSource(context, songUri); prepare(); isLooping = false; start() } }.getOrNull()
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    LaunchedEffect(plan, player) {
        val start = withFrameNanos { it }
        // The clip starts mid-song when trimmed: the player runs from there and loops back to it.
        val startMs = ((music?.window?.start ?: 0f) * 1000).toInt()
        player?.seekTo(startMs)
        while (true) {
            withFrameNanos { now ->
                val f = if (player != null) ((player.currentPosition - startMs) / 1000.0 * vm.fps).toInt()
                else ((now - start) / 1_000_000_000.0 * vm.fps).toInt()
                if (player != null && (f >= plan.frameCount || f < -vm.fps || !player.isPlaying)) { player.seekTo(startMs); if (!player.isPlaying) player.start() }
                frame = if (plan.frameCount > 0) f.coerceAtLeast(0) % plan.frameCount else 0
            }
        }
    }
    val previews = vm.previews
    val photos = vm.photos
    val fxBuffer = remember { arrayOfNulls<Any>(2) }
    Canvas(modifier) {
        val f = frame
        val fx = plan.fxAt(f)
        val photo = { i: Int -> photos.getOrNull(i)?.let(previews::get) }
        if (fx == BeatFx()) {
            drawIntoCanvas { c -> SlideshowFrame.draw(c.nativeCanvas, size.width, size.height, plan.layersAt(f), photo) }
        } else {
            // Effects work on pixels: draw at half size off screen, apply them, then scale up.
            val w = (size.width / 2).toInt().coerceAtLeast(2)
            val h = (size.height / 2).toInt().coerceAtLeast(2)
            val bmp = (fxBuffer[0] as? Bitmap)?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { fxBuffer[0] = it; fxBuffer[1] = IntArray(w * h) }
            val px = fxBuffer[1] as IntArray
            SlideshowFrame.draw(android.graphics.Canvas(bmp), w.toFloat(), h.toFloat(), plan.layersAt(f), photo)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            BeatFxPixels.apply(px, w, h, fx)
            bmp.setPixels(px, 0, w, 0, 0, w, h)
            drawIntoCanvas { c -> c.nativeCanvas.drawBitmap(bmp, null, android.graphics.RectF(0f, 0f, size.width, size.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        }
    }
}

/** Photos in show order; tap one to move it or take it out. */
@Composable
private fun PhotoStrip(vm: SlideshowViewModel, selected: Int?, onSelect: (Int?) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        itemsIndexed(vm.photos, key = { i, p -> "$i:$p" }) { i, path ->
            val on = selected == i
            val cd = stringResource(R.string.slide_photo_cd, i + 1)
            val bmp = vm.previews[path]
            Box(
                Modifier.size(56.dp)
                    .border(if (on) 2.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Gray)
                    .semantics { contentDescription = cd; role = Role.Button; this.selected = on }
                    .clickable { onSelect(if (on) null else i) },
            ) {
                if (bmp != null) Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
    val sel = selected?.takeIf { it in vm.photos.indices } ?: return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp, 4.dp)) {
        OutlinedButton(enabled = sel > 0, onClick = { vm.move(sel, -1); onSelect(sel - 1) }) { Text(stringResource(R.string.slide_earlier)) }
        OutlinedButton(enabled = sel < vm.photos.lastIndex, onClick = { vm.move(sel, 1); onSelect(sel + 1) }) { Text(stringResource(R.string.slide_later)) }
        OutlinedButton(enabled = vm.photos.size > SlideshowViewModel.MIN_PHOTOS, onClick = { vm.remove(sel); onSelect(null) }) { Text(stringResource(R.string.slide_remove)) }
        Spacer(Modifier.size(1.dp))
    }
}

