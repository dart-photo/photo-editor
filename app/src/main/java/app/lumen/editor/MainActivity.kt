package app.lumen.editor

import android.os.Bundle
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
import app.lumen.editor.ui.home.HomeScreen
import app.lumen.editor.ui.batch.BatchScreen
import app.lumen.editor.ui.batch.BatchViewModel
import app.lumen.editor.ui.settings.SettingsScreen
import app.lumen.editor.ui.theme.DarkColors
import app.lumen.editor.ui.theme.LightColors

private sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data class Editor(val draftId: String, val tool: String? = null) : Screen
    data class Collage(val draftId: String) : Screen
    data class Batch(val paths: List<String>) : Screen
}

/** Screen <-> a list of strings: kind first, then the screen's arguments. */
private val ScreenSaver = Saver<Screen, List<String>>(
    save = { s ->
        when (s) {
            Screen.Home -> listOf("home")
            Screen.Settings -> listOf("settings")
            is Screen.Editor -> listOf("editor", s.draftId, s.tool ?: "")
            is Screen.Collage -> listOf("collage", s.draftId)
            is Screen.Batch -> listOf("batch") + s.paths
        }
    },
    restore = { l ->
        when (l.firstOrNull()) {
            "settings" -> Screen.Settings
            "editor" -> Screen.Editor(l[1], l.getOrNull(2)?.takeIf { it.isNotEmpty() })
            "collage" -> Screen.Collage(l[1])
            "batch" -> Screen.Batch(l.drop(1))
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
        setContent {
            MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
                // Text and icons without an explicit colour take onBackground, not Compose's default black (unreadable on dark).
                androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
                    AppRoot(store)
                }
            }
        }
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
        )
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
            val vm = viewModel { BatchViewModel(store, app.presets, s.paths) }
            BatchScreen(vm, onClose = { screen = Screen.Home })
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
