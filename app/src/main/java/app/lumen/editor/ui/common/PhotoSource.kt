package app.lumen.editor.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.lumen.editor.R
import app.lumen.editor.ui.i18n.Strings
import java.io.FileNotFoundException

/** Package of the Google Photos app; it answers `ACTION_GET_CONTENT` for images and downloads cloud items itself. */
const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"

/** Opens the "Chọn ảnh từ" sheet of a [rememberPhotoPicker]. */
class PhotoPickerHandle internal constructor(private val open: () -> Unit) {
    fun launch() = open()
}

/**
 * Photo pick with a choice of source: **Thư viện ảnh** (the system Photo Picker) or **Google Photos** ("Ứng dụng khác…",
 * the system chooser, when Google Photos is not installed). [onPicked] gets 0…[max] image URIs; an empty list means the
 * user backed out. The URIs are temporary read grants: copy or decode them right away and never store them.
 * Lumen makes no network call here; Google Photos downloads a cloud-only photo before returning it.
 */
@Composable
fun rememberPhotoPicker(max: Int = 1, onPicked: (List<Uri>) -> Unit): PhotoPickerHandle {
    val context = LocalContext.current
    val deliver by rememberUpdatedState(onPicked)
    var sheet by remember { mutableStateOf(false) }
    var googlePhotos by remember { mutableStateOf(false) }

    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        deliver(listOfNotNull(uri))
    }
    // PickMultipleVisualMedia needs a limit above 1; it is only launched when max > 1.
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max.coerceAtLeast(2))) { uris ->
        deliver(uris.take(max))
    }
    val external = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (data == null) {
            deliver(emptyList())
            return@rememberLauncherForActivityResult
        }
        val clip = data.clipData?.let { c -> (0 until c.itemCount).mapNotNull { c.getItemAt(it).uri } }.orEmpty()
        val parsed = PhotoResultParser.parse(data.data, clip, max) { uri ->
            runCatching { context.contentResolver.getType(uri) }.getOrNull()
        }
        when {
            parsed.tooMany -> toast(context, Strings.t(R.string.photo_source_too_many, max))
            parsed.skipped > 0 -> toast(context, Strings.t(R.string.photo_source_skipped))
        }
        deliver(parsed.accepted)
    }

    fun openGallery() {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (max > 1) multiple.launch(request) else single.launch(request)
    }

    fun openOtherApp() {
        val intent = getContentIntent(max)
        val target = if (resolvesGooglePhotos(context)) {
            intent.setPackage(GOOGLE_PHOTOS_PACKAGE)
        } else {
            Intent.createChooser(intent, Strings.t(R.string.photo_source_title))
        }
        try {
            external.launch(target)
        } catch (_: ActivityNotFoundException) {
            toast(context, Strings.t(R.string.photo_source_no_app))
            deliver(emptyList())
        }
    }

    if (sheet) {
        PhotoSourceSheet(
            googlePhotos = googlePhotos,
            onGallery = { sheet = false; openGallery() },
            onOther = { sheet = false; openOtherApp() },
            onDismiss = { sheet = false; deliver(emptyList()) },
        )
    }

    return remember {
        PhotoPickerHandle {
            // Checked on each launch: Google Photos may have been installed or removed meanwhile.
            googlePhotos = resolvesGooglePhotos(context)
            sheet = true
        }
    }
}

/** Text for a picked photo that could not be copied in: a revoked grant or an unreadable cloud item gets a plain message. */
fun photoImportError(e: Throwable): String = when (e) {
    is SecurityException, is FileNotFoundException -> Strings.t(R.string.photo_source_unreadable)
    else -> Strings.t(R.string.home_import_failed, e.message.orEmpty())
}

private fun getContentIntent(max: Int): Intent = Intent(Intent.ACTION_GET_CONTENT)
    .setType("image/*")
    .addCategory(Intent.CATEGORY_OPENABLE)
    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, max > 1)

/** Google Photos can be queried thanks to the manifest's `<queries>` entry (package visibility, not a permission). */
private fun resolvesGooglePhotos(context: Context): Boolean = runCatching {
    val intent = getContentIntent(1).setPackage(GOOGLE_PHOTOS_PACKAGE)
    context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
}.getOrDefault(false)

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhotoSourceSheet(googlePhotos: Boolean, onGallery: () -> Unit, onOther: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.photo_source_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
            )
            SourceRow(Icons.Outlined.PhotoLibrary, stringResource(R.string.photo_source_gallery), onGallery)
            SourceRow(
                if (googlePhotos) Icons.Outlined.Cloud else Icons.Outlined.Apps,
                stringResource(if (googlePhotos) R.string.photo_source_google else R.string.photo_source_other),
                onOther,
            )
        }
    }
}

@Composable
private fun SourceRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
    )
}
