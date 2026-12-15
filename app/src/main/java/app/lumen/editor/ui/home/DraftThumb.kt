package app.lumen.editor.ui.home

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import app.lumen.editor.data.DraftStore
import app.lumen.editor.ui.i18n.Strings
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A draft's saved thumbnail (360 px on the long side), decoded off the main thread; null while loading or if missing. */
@Composable
fun rememberDraftThumbnail(store: DraftStore, draft: Draft): ImageBitmap? {
    val thumb by produceState<ImageBitmap?>(null, draft.id, draft.updatedAt) {
        value = withContext(Dispatchers.IO) {
            store.thumbnailFile(draft.id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
        }
    }
    return thumb
}

/** Rounded draft thumbnail with its kind badge, shared by Home's contact sheet and the Drafts grid. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DraftThumb(
    store: DraftStore,
    draft: Draft,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    // Spoken form of a draft's last-edit time for TalkBack, in the chosen language.
    val timeFormat = SimpleDateFormat(stringResource(R.string.home_draft_time_pattern), LocalConfiguration.current.locales[0])
    val kindLabel = stringResource(if (draft.kind == DraftKind.Edit) R.string.home_draft_edit_desc else R.string.home_draft_collage_desc)
    val thumb = rememberDraftThumbnail(store, draft)
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .semantics {
                contentDescription = Strings.t(R.string.home_draft_desc, kindLabel, timeFormat.format(Date(draft.updatedAt)))
                this.selected = selected
            }
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.BottomStart,
    ) {
        thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        if (selected) {
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.25f)))
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(MaterialTheme.colorScheme.onPrimary, CircleShape),
            )
        }
        Text(
            stringResource(if (draft.kind == DraftKind.Edit) R.string.home_badge_edit else R.string.home_badge_collage),
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
