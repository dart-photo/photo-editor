package app.lumen.editor

import android.app.Application
import app.lumen.editor.data.CollageTemplateStore
import app.lumen.editor.data.DraftStore
import app.lumen.editor.data.LutStore
import app.lumen.editor.data.PresetStore
import app.lumen.editor.data.SettingsStore
import app.lumen.editor.engine.Looks
import java.io.File

class LumenApp : Application() {
    val drafts: DraftStore by lazy { DraftStore(this) }
    val luts: LutStore by lazy { LutStore(File(filesDir, "luts")) }
    val settings: SettingsStore by lazy { SettingsStore(File(filesDir, "settings")) }
    val presets: PresetStore by lazy { PresetStore(File(filesDir, "presets")) }
    val collageTemplates: CollageTemplateStore by lazy { CollageTemplateStore(File(filesDir, "collage-templates")) }

    override fun onCreate() {
        super.onCreate()
        // Imported LUTs must be in the look cache before the first render.
        for (e in luts.list()) luts.load(e.id)?.let { Looks.registerCustom(e.id, it.toLooksTexture()) }
    }
}
