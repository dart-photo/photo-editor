package app.lumen.editor.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lumen.editor.engine.PreviewView
import app.lumen.editor.model.EditState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Demo pictures for looks, effects and presets: the bundled sample photo (CC0 macaw, res/drawable-nodpi/demo_macaw.jpg)
 * rendered by the app's own engine, so a demo always matches what the effect really does and costs no APK size per item.
 */
class DemoThumbs(private val view: PreviewView, private val source: Bitmap) {
    private val cache = mutableStateMapOf<String, ImageBitmap>()
    private val lock = Mutex()

    fun get(key: String): ImageBitmap? = cache[key]

    /** Renders the [items] (key → state) that are not cached yet, in one batch on the GL thread. */
    suspend fun ensure(items: List<Pair<String, EditState>>) {
        lock.withLock {
            val missing = items.filter { it.first !in cache }.distinctBy { it.first }
            if (missing.isEmpty()) return
            // The GL context may not exist yet right after the editor opens; try again shortly.
            repeat(5) { attempt ->
                try {
                    val out = view.renderDemos(source, missing.map { it.second }, SIDE)
                    missing.zip(out).forEach { (item, bmp) -> cache[item.first] = bmp.asImageBitmap() }
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    delay(200L * (attempt + 1))
                }
            }
        }
    }

    private companion object {
        const val SIDE = 192
    }
}

val LocalDemoThumbs = staticCompositionLocalOf<DemoThumbs?> { null }

/** Asks for demo pictures of [items] (key → state); tiles then read them with [DemoTile]. */
@Composable
fun RequestDemos(items: List<Pair<String, EditState>>) {
    val demos = LocalDemoThumbs.current ?: return
    LaunchedEffect(items.map { it.first }) { demos.ensure(items) }
}

/** A look / effect / preset choice: its demo picture with the name underneath. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DemoTile(
    key: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    /** Name colour when not selected; the camera's dark screen passes white. */
    labelColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
) {
    val image = LocalDemoThumbs.current?.get(key)
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .width(72.dp)
            .semantics(mergeDescendants = true) { role = Role.Button; this.selected = selected }
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                    if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape,
                ),
        ) {
            // Decorative: the name below says what it is.
            if (image != null) Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(shape))
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else labelColor.takeOrElse { MaterialTheme.colorScheme.onSurface },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
