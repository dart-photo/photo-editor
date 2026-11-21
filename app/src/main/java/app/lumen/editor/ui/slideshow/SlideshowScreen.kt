package app.lumen.editor.ui.slideshow

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.LaunchedEffect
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
import app.lumen.editor.engine.SlideshowFrame
import app.lumen.editor.engine.Transition
import app.lumen.editor.ui.i18n.Strings
import kotlinx.coroutines.launch
import java.util.Locale

private val TRANSITIONS = listOf(Transition.Fade to R.string.slide_fade, Transition.Slide to R.string.slide_slide, Transition.KenBurns to R.string.slide_kenburns)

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
            if (vm.previews.isEmpty()) CircularProgressIndicator() else SlideshowPreview(vm, Modifier.aspectRatio(vm.aspect))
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

        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            ChipRow(stringResource(R.string.slide_format)) {
                FilterChip(selected = vm.format == SlideFormat.Mp4, onClick = { vm.format = SlideFormat.Mp4; vm.sizeIndex = 0 }, label = { Text(stringResource(R.string.slide_mp4)) })
                FilterChip(selected = vm.format == SlideFormat.Gif, onClick = { vm.format = SlideFormat.Gif; vm.sizeIndex = 0 }, label = { Text("GIF") })
            }
            ChipRow(stringResource(R.string.slide_transition)) {
                TRANSITIONS.forEach { (t, label) -> FilterChip(selected = vm.transition == t, onClick = { vm.transition = t }, label = { Text(stringResource(label)) }) }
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
            val total = vm.photos.size * vm.seconds
            Text(stringResource(R.string.slide_total, String.format(Locale.ROOT, "%.1f", total)), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
}

@Composable
private fun ChipRow(label: String, content: @Composable () -> Unit) {
    Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Loops the show on the preview photos at the output frame rate, drawn by the same code as the export. */
@Composable
private fun SlideshowPreview(vm: SlideshowViewModel, modifier: Modifier) {
    val timing = remember(vm.photos, vm.seconds, vm.transition, vm.format) { vm.timing() }
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(timing) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val f = ((now - start) / 1_000_000_000.0 * vm.fps).toInt()
                frame = if (timing.frameCount > 0) f % timing.frameCount else 0
            }
        }
    }
    val previews = vm.previews
    val photos = vm.photos
    Canvas(modifier) {
        val f = frame
        drawIntoCanvas { c -> SlideshowFrame.draw(c.nativeCanvas, size.width, size.height, timing.layersAt(f)) { i -> photos.getOrNull(i)?.let(previews::get) } }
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
