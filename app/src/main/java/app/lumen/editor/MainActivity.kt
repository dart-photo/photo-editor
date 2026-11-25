package app.lumen.editor

import app.lumen.editor.data.StickerAssets
import app.lumen.editor.ui.camera.CameraScreen
import app.lumen.editor.ui.camera.CameraViewModel

import app.lumen.editor.data.WatermarkStore
import java.io.File
import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import android.content.Context
import app.lumen.editor.ui.i18n.AppLocale
import app.lumen.editor.ui.i18n.Strings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import app.lumen.editor.data.DraftStore
import app.lumen.editor.ui.collage.CollageScreen
import app.lumen.editor.ui.collage.CollageViewModel
import app.lumen.editor.ui.editor.EditorScreen
import app.lumen.editor.ui.editor.EditorViewModel
import app.lumen.editor.ui.home.DraftsScreen
import app.lumen.editor.ui.home.HomeScreen
import app.lumen.editor.ui.idphoto.IdPhotoScreen
import app.lumen.editor.ui.idphoto.IdPhotoViewModel
import app.lumen.editor.ui.batch.BatchScreen
import app.lumen.editor.ui.batch.BatchViewModel
import app.lumen.editor.ui.settings.SettingsScreen
import app.lumen.editor.ui.slideshow.SlideshowScreen
import app.lumen.editor.ui.slideshow.SlideshowViewModel
import app.lumen.editor.ui.theme.DarkColors
import app.lumen.editor.ui.theme.LightColors

private sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data object Drafts : Screen
    data class Editor(val draftId: String, val tool: String? = null) : Screen
    data class Collage(val draftId: String) : Screen
    data class Batch(val paths: List<String>) : Screen
    data class IdPhoto(val path: String) : Screen
    data class Slideshow(val paths: List<String>) : Screen
    data object Camera : Screen
}

/** Screen <-> a list of strings: kind first, then the screen's arguments. */
private val ScreenSaver = Saver<Screen, List<String>>(
    save = { s ->
        when (s) {
            Screen.Home -> listOf("home")
            Screen.Settings -> listOf("settings")
            Screen.Drafts -> listOf("drafts")
            is Screen.Editor -> listOf("editor", s.draftId, s.tool ?: "")
            is Screen.Collage -> listOf("collage", s.draftId)
            is Screen.Batch -> listOf("batch") + s.paths
            is Screen.IdPhoto -> listOf("idphoto", s.path)
            is Screen.Slideshow -> listOf("slideshow") + s.paths
            Screen.Camera -> listOf("camera")
        }
    },
    restore = { l ->
        when (l.firstOrNull()) {
            "settings" -> Screen.Settings
            "drafts" -> Screen.Drafts
            "editor" -> Screen.Editor(l[1], l.getOrNull(2)?.takeIf { it.isNotEmpty() })
            "collage" -> Screen.Collage(l[1])
            "batch" -> Screen.Batch(l.drop(1))
            "idphoto" -> Screen.IdPhoto(l[1])
            "slideshow" -> Screen.Slideshow(l.drop(1))
            "camera" -> Screen.Camera
            else -> Screen.Home
        }
    },
)

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        // Language and theme are read once per activity; the settings screen recreates the activity after a change.
        val settings = (newBase.applicationContext as LumenApp).settings.load()
        val wrapped = AppLocale.wrap(newBase, settings.language)
        Strings.init(wrapped)
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LumenApp
        val store = app.drafts
        val theme = app.settings.load().theme
        val systemDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        val dark = when (theme) {
            "dark" -> true
            "light" -> false
            else -> systemDark
        }
        // Status / navigation bar icons follow the app's theme, not the system's (dark app on a light system).
        val bars = if (dark) {
            androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        readIncomingPreset(intent)
        setContent {
            MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
                // Text and icons without an explicit colour take onBackground, not Compose's default black (unreadable on dark).
                androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    AppRoot(store)
                    IncomingPresetDialog()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIncomingPreset(intent)
    }

    // A preset file opened or shared from another app; shown as an "add this preset?" question.
    private var incomingPreset by mutableStateOf<String?>(null)
    private var incomingError by mutableStateOf<String?>(null)

    private fun readIncomingPreset(intent: Intent?) {
        val uri: android.net.Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)
            else -> null
        }
        if (uri == null) return
        val text = runCatching { app.lumen.editor.ui.common.readPresetText(this, uri) }.getOrNull()
        val app = application as LumenApp
        if (text == null || app.presets.peekName(text) == null) {
            incomingError = getString(R.string.preset_not_preset)
        } else {
            incomingPreset = text
        }
    }

    @Composable
    private fun IncomingPresetDialog() {
        incomingError?.let { msg ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { incomingError = null },
                text = { androidx.compose.material3.Text(msg) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { incomingError = null }) { androidx.compose.material3.Text(getString(android.R.string.ok)) } },
            )
        }
        val text = incomingPreset ?: return
        val app = application as LumenApp
        val name = app.presets.peekName(text).orEmpty()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { incomingPreset = null },
            title = { androidx.compose.material3.Text(getString(R.string.preset_add_title)) },
            text = { androidx.compose.material3.Text(getString(R.string.preset_add_message, name)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    incomingPreset = null
                    val known = app.luts.list().map { it.id }.toSet()
                    val msg = app.presets.importJson(text) { it in known }.fold(
                        { getString(R.string.preset_imported, it.name) },
                        { getString(R.string.preset_import_failed, it.message ?: "") },
                    )
                    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                }) { androidx.compose.material3.Text(getString(R.string.preset_add_confirm)) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { incomingPreset = null }) { androidx.compose.material3.Text(getString(R.string.core_cancel)) } },
        )
    }
}

@Composable
private fun AppRoot(store: DraftStore) {
    // Saveable so a language / theme change (activity recreate) or process restore returns to the same screen.
    var screen by rememberSaveable(stateSaver = ScreenSaver) { mutableStateOf<Screen>(Screen.Home) }
    when (val s = screen) {
        Screen.Home -> HomeScreen(
            store = store,
            onOpenEditor = { id, tool -> screen = Screen.Editor(id, tool) },
            onOpenSettings = { screen = Screen.Settings },
            onOpenCollage = { screen = Screen.Collage(it) },
            onOpenBatch = { screen = Screen.Batch(it) },
            onOpenIdPhoto = { screen = Screen.IdPhoto(it) },
            onOpenDrafts = { screen = Screen.Drafts },
            onOpenSlideshow = { screen = Screen.Slideshow(it) },
            onOpenCamera = { screen = Screen.Camera },
        )
        Screen.Drafts -> {
            BackHandler { screen = Screen.Home }
            DraftsScreen(
                store = store,
                onOpenEditor = { id, tool -> screen = Screen.Editor(id, tool) },
                onOpenCollage = { screen = Screen.Collage(it) },
                onClose = { screen = Screen.Home },
            )
        }
        Screen.Settings -> {
            BackHandler { screen = Screen.Home }
            SettingsScreen(onClose = { screen = Screen.Home })
        }
        is Screen.Editor -> ScreenScope(s) {
            val app = LocalContext.current.applicationContext as LumenApp
            val vm = viewModel { EditorViewModel(store, s.draftId, app.masks, app.models, app.faceDetector, app.faces, app.hairSegmenter, app.poseDetector, app.modelStore, app.patches, app.modelDownloads) }
            EditorScreen(vm, onClose = { screen = Screen.Home }, initialTool = s.tool)
        }
        is Screen.Batch -> ScreenScope(s) {
            val app = LocalContext.current.applicationContext as LumenApp
            val vm = viewModel { BatchViewModel(store, app.presets, s.paths, app.models, WatermarkStore(File(app.filesDir, WatermarkStore.DIR))) }
            BatchScreen(vm, onClose = { screen = Screen.Home })
        }
        is Screen.IdPhoto -> ScreenScope(s) {
            val app = LocalContext.current.applicationContext as LumenApp
            val vm = viewModel { IdPhotoViewModel(s.path, app.models, app.modelStore, app.faceDetector, app.modelDownloads) }
            IdPhotoScreen(vm, onClose = { screen = Screen.Home })
        }
        is Screen.Slideshow -> ScreenScope(s) {
            val app = LocalContext.current.applicationContext as LumenApp
            val vm = viewModel { SlideshowViewModel(s.paths, app, app.models, app.modelStore, app.modelDownloads, app.slideshowPresets) }
            SlideshowScreen(vm, onClose = { screen = Screen.Home })
        }
        Screen.Camera -> ScreenScope(s) {
            BackHandler { screen = Screen.Home }
            val app = LocalContext.current.applicationContext as LumenApp
            val vm = viewModel { CameraViewModel(store, app.faceDetector, app.faces, StickerAssets(app.modelStore), app.modelDownloads, app.modelStore, app.presets, app.luts) }
            CameraScreen(vm, onClose = { screen = Screen.Home }, onCaptured = { id -> screen = Screen.Editor(id, null) }, onBooth = { id -> screen = Screen.Collage(id) })
        }
        is Screen.Collage -> ScreenScope(s) {
            val vm = viewModel { CollageViewModel(store, s.draftId) }
            CollageScreen(vm, onClose = { screen = Screen.Home })
        }
    }
}

/**
 * Gives each screen its own ViewModelStore, cleared when the screen leaves composition,
 * so preview bitmaps are released when you go back to Home. Committed edits are already
 * autosaved, so a recreated activity simply reloads the draft.
 */
@Composable
private fun ScreenScope(key: Any, content: @Composable () -> Unit) {
    val owner = remember(key) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content() }
}
