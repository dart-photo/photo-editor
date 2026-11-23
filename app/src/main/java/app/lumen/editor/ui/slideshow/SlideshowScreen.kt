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
            MusicSection(vm)
            if (vm.music == null) {
                ChipRow(stringResource(R.string.slide_transition)) {
                    TRANSITIONS.forEach { (t, label) -> FilterChip(selected = vm.transition == t, onClick = { vm.transition = t }, label = { Text(stringResource(label)) }) }
                }
            }
            Text(stringResource(R.string.slide_seconds, String.format(Locale.ROOT, "%.1f", vm.seconds)), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
            Slider(value = vm.seconds, onValueChange = { vm.seconds = (Math.round(it * 2f) / 2f) }, valueRange = 1f..6f, steps = 9)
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

/** One song for the show: pick it, download the beat model if needed, see the tempo and choose the beat effect. */
@Composable
private fun MusicSection(vm: SlideshowViewModel) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) vm.pickMusic(uri, displayName(context, uri))
    }
    Text(stringResource(R.string.slide_music), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    val music = vm.music
    val pending = vm.pendingMusic
    val busy = vm.musicProgress
    val name = vm.source?.second ?: vm.analysingName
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
    TrimSection(vm, enabled = busy == null)
    if (pending != null && busy == null) {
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
        val plan = vm.plan() as BeatTiming
        val bpm = music.bpm
        Text(
            if (bpm == null || plan.beatsPerPhoto == 0) stringResource(R.string.slide_music_nobeat) else stringResource(R.string.slide_music_bpm, bpm, plan.beatsPerPhoto),
            style = MaterialTheme.typography.bodySmall,
        )
        if (vm.format == SlideFormat.Gif) Text(stringResource(R.string.slide_music_gif), style = MaterialTheme.typography.bodySmall)
        ChipRow(stringResource(R.string.slide_beat_style)) {
            BEAT_STYLES.forEach { (st, label) -> FilterChip(selected = vm.beatStyle == st, onClick = { vm.beatStyle = st }, label = { Text(stringResource(label)) }) }
        }
    }
}

/** Waveform of the whole song with the chosen part lit, a two-handle slider for it, and "find the beat" after a change. */
@Composable
private fun TrimSection(vm: SlideshowViewModel, enabled: Boolean) {
    val o = vm.overview ?: return
    val t = vm.trim ?: return
    val accent = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.outlineVariant
    val bars = remember(o) { MusicTrim.bars(o.peaks, 80) }
    val cd = stringResource(R.string.slide_trim_cd)
    Canvas(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 10.dp).semantics { contentDescription = cd }) {
        val bw = size.width / bars.size
        bars.forEachIndexed { i, v ->
            val at = (i + 0.5f) / bars.size * o.seconds
            val on = at >= t.start && at <= t.end
            val hgt = maxOf(2f, v * size.height)
            drawRect(if (on) accent else dim, androidx.compose.ui.geometry.Offset(i * bw + bw * 0.15f, (size.height - hgt) / 2f), androidx.compose.ui.geometry.Size(bw * 0.7f, hgt))
        }
    }
    androidx.compose.material3.RangeSlider(
        value = t.start..t.end,
        onValueChange = { r -> vm.setTrimRange(r.start, r.endInclusive, movedEnd = kotlin.math.abs(r.start - t.start) < 1e-3f) },
        valueRange = 0f..maxOf(o.seconds, 0.1f),
        enabled = enabled,
        // The handles reach the screen edges, where a drag would otherwise be taken as the system Back gesture.
        modifier = Modifier.systemGestureExclusion(),
    )
    Text(stringResource(R.string.slide_trim, MusicTrim.label(t.start), MusicTrim.label(t.end), MusicTrim.label(t.length)), style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.slide_trim_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (vm.trimChanged && enabled) {
        androidx.compose.material3.Button(onClick = vm::applyTrim, modifier = Modifier.padding(top = 4.dp)) { Text(stringResource(R.string.slide_trim_apply)) }
    }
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
    val plan = remember(vm.photos, vm.seconds, vm.transition, vm.format, music, vm.beatStyle) { vm.plan() }
    var frame by remember { mutableIntStateOf(0) }
    val player = remember(music, exporting) {
        if (music == null || exporting) null
        else runCatching { MediaPlayer().apply { setDataSource(context, music.uri); prepare(); isLooping = false; seekTo((music.decoded.startSeconds * 1000).toInt()); start() } }.getOrNull()
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    LaunchedEffect(plan, player) {
        val start = withFrameNanos { it }
        // The clip starts mid-song when trimmed: the player runs from there and loops back to it.
        val startMs = ((music?.decoded?.startSeconds ?: 0f) * 1000).toInt()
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

