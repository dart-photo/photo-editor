package app.lumen.editor.engine

import android.content.res.AssetManager
import android.graphics.Typeface
import java.util.concurrent.ConcurrentHashMap

/**
 * Android typefaces for FontCatalog ids, shared by the layer renderer (preview and export) and the font picker. Assets
 * are read once per (font, bold, italic); [init] is called from the Application before anything is drawn.
 */
object FontTypefaces {
    @Volatile private var assets: AssetManager? = null
    private val cache = ConcurrentHashMap<String, Typeface>()

    fun init(assets: AssetManager) {
        this.assets = assets
    }

    fun get(id: String, bold: Boolean = false, italic: Boolean = false): Typeface =
        cache.getOrPut("$id|$bold|$italic") { load(FontCatalog.resolve(id), bold, italic) }

    private fun load(f: FontCatalog.Font, bold: Boolean, italic: Boolean): Typeface {
        val am = assets
        val regular = f.regular
        if (regular == null || am == null) {
            val base = when (f.id) {
                "serif" -> Typeface.SERIF
                "mono" -> Typeface.MONOSPACE
                else -> Typeface.SANS_SERIF
            }
            return Typeface.create(base, style(bold, italic))
        }
        return runCatching {
            if (!bold) return@runCatching Typeface.create(Typeface.createFromAsset(am, regular), style(false, italic))
            when (FontCatalog.boldMode(f)) {
                FontCatalog.Bold.File -> Typeface.create(Typeface.createFromAsset(am, f.bold!!), style(false, italic))
                FontCatalog.Bold.Axis -> Typeface.create(
                    Typeface.Builder(am, regular).setFontVariationSettings("'wght' 700").build(),
                    style(false, italic),
                )
                FontCatalog.Bold.Synthetic -> Typeface.create(Typeface.createFromAsset(am, regular), style(true, italic))
            }
        }.getOrElse { Typeface.create(Typeface.SANS_SERIF, style(bold, italic)) }
    }

    private fun style(bold: Boolean, italic: Boolean) = when {
        bold && italic -> Typeface.BOLD_ITALIC
        bold -> Typeface.BOLD
        italic -> Typeface.ITALIC
        else -> Typeface.NORMAL
    }
}
