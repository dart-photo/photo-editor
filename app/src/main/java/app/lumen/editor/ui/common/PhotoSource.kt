package app.lumen.editor.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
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

/**
 * The phone's own Gallery app among the apps that answer an image pick: Samsung, Xiaomi, Oppo / Realme / OnePlus, Vivo,
 * Huawei, Honor, Asus, Motorola, Tecno / Infinix, AOSP. Google Photos (cloud), file pickers and chat apps are never
 * chosen: they show cloud items and other apps' junk images. Pure so it can be unit tested.
 */
object GalleryApps {
    val KNOWN = listOf(
        "com.sec.android.gallery3d", "com.miui.gallery", "com.coloros.gallery3d", "com.oppo.gallery3d", "com.oneplus.gallery",
        "com.vivo.gallery", "com.huawei.photos", "com.hihonor.photos", "com.asus.gallery", "com.motorola.gallery",
        "com.transsion.gallery", "com.android.gallery3d", "com.android.gallery",
    )

    fun pick(handlers: Collection<String>): String? = KNOWN.firstOrNull { it in handlers }
}

/** Opens the photo pick of a [rememberPhotoPicker]. */
class PhotoPickerHandle internal constructor(private val open: () -> Unit) {
    fun launch() = open()
}

/**
 * Photo pick from the phone's **Gallery** app ([GalleryApps]); on a phone without one (Pixel, emulator) the system Photo
 * Picker. [onPicked] gets 0…[max] image URIs; an empty list means the user backed out. The URIs are temporary read
 * grants: copy or decode them right away and never store them.
 */
@Composable
fun rememberPhotoPicker(max: Int = 1, onPicked: (List<Uri>) -> Unit): PhotoPickerHandle {
    val context = LocalContext.current
    val deliver by rememberUpdatedState(onPicked)

    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        deliver(listOfNotNull(uri))
    }
    // PickMultipleVisualMedia needs a limit above 1; it is only launched when max > 1.
    val multiple = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(max.coerceAtLeast(2))) { uris ->
        deliver(uris.take(max))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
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

    fun openSystemPicker() {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (max > 1) multiple.launch(request) else single.launch(request)
    }

    return remember {
        PhotoPickerHandle {
            // Looked up on each launch: the user may install or disable apps meanwhile.
            val intent = galleryIntent(context, max)
            if (intent == null) {
                openSystemPicker()
            } else {
                try {
                    gallery.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    openSystemPicker()
                }
            }
        }
    }
}

private fun getContentIntent(max: Int): Intent = Intent(Intent.ACTION_GET_CONTENT)
    .setType("image/*")
    .addCategory(Intent.CATEGORY_OPENABLE)
    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, max > 1)

private fun pickIntent(max: Int): Intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, max > 1)

private fun handlers(context: Context, intent: Intent): Set<String> = runCatching {
    context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.toSet()
}.getOrDefault(emptySet())

/** The Gallery app's pick, preferring GET_CONTENT (it allows several photos) and else ACTION_PICK; null without one. */
private fun galleryIntent(context: Context, max: Int): Intent? {
    val content = handlers(context, getContentIntent(max))
    val pick = handlers(context, pickIntent(max))
    val pkg = GalleryApps.pick(content + pick) ?: return null
    return if (pkg in content) getContentIntent(max).setPackage(pkg) else pickIntent(max).setPackage(pkg)
}

/** Text for a picked photo that could not be copied in: a revoked grant or an unreadable cloud item gets a plain message. */
fun photoImportError(e: Throwable): String = when (e) {
    is SecurityException, is FileNotFoundException -> Strings.t(R.string.photo_source_unreadable)
    else -> Strings.t(R.string.home_import_failed, e.message.orEmpty())
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
