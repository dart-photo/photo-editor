package app.lumen.editor

import android.app.Application
import app.lumen.editor.data.CollageTemplateStore
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.FaceStore
import app.lumen.editor.data.LutStore
import app.lumen.editor.data.MaskStore
import app.lumen.editor.data.PresetStore
import app.lumen.editor.data.SettingsStore
import app.lumen.editor.engine.Looks
import app.lumen.editor.engine.ai.FaceDetector
import app.lumen.editor.engine.ai.ModelRunner
import java.io.File

class LumenApp : Application() {
    val drafts: DraftStore by lazy { DraftStore(this) }
    val luts: LutStore by lazy { LutStore(File(filesDir, "luts")) }
    val settings: SettingsStore by lazy { SettingsStore(File(filesDir, "settings")) }
    val presets: PresetStore by lazy { PresetStore(File(filesDir, "presets")) }
    val slideshowPresets: app.lumen.editor.data.SlideshowPresetStore by lazy { app.lumen.editor.data.SlideshowPresetStore(File(filesDir, "slideshow_presets")) }
    val collageTemplates: CollageTemplateStore by lazy { CollageTemplateStore(File(filesDir, "collage-templates")) }
    val posterTemplates: app.lumen.editor.data.PosterTemplateStore by lazy { app.lumen.editor.data.PosterTemplateStore(File(filesDir, "poster-templates")) }
    val masks: MaskStore by lazy { MaskStore(File(filesDir, "masks")) }
    // App-wide so the loaded model survives screen changes; it holds at most one session.
    /** Imported AI model packs (05 / 11: big models are not in the APK, see data/ModelPacks). */
    val modelStore: app.lumen.editor.data.ModelStore by lazy { app.lumen.editor.data.ModelStore(File(filesDir, "models"), assets) }
    val models: ModelRunner by lazy { ModelRunner(this, modelStore) }
    // Lives as long as the process, so a pack download continues across screens.
    private val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
    val modelDownloads: app.lumen.editor.data.ModelDownloader by lazy { app.lumen.editor.data.ModelDownloader(modelStore, appScope) }
    val patches: app.lumen.editor.data.PatchStore by lazy { app.lumen.editor.data.PatchStore(File(filesDir, "patches")) }
    val faces: FaceStore by lazy { FaceStore(File(filesDir, "faces")) }
    val faceDetector: FaceDetector by lazy { FaceDetector(this) }
    val hairSegmenter: app.lumen.editor.engine.ai.HairSegmenter by lazy { app.lumen.editor.engine.ai.HairSegmenter(this, modelStore) }
    val poseDetector: app.lumen.editor.engine.ai.PoseDetector by lazy { app.lumen.editor.engine.ai.PoseDetector(this, modelStore) }

    override fun onCreate() {
        super.onCreate()
        // View-model messages need strings before any activity exists (e.g. a restore after process death).
        app.lumen.editor.ui.i18n.Strings.init(app.lumen.editor.ui.i18n.AppLocale.wrap(this, settings.load().language))
        // Bundled text fonts (FontCatalog) are read from assets on first use.
        app.lumen.editor.engine.FontTypefaces.init(assets)
        // Imported LUTs must be in the look cache before the first render.
        for (e in luts.list()) luts.load(e.id)?.let { Looks.registerCustom(e.id, it.toLooksTexture()) }
    }
}
