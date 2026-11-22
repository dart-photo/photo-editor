package app.lumen.editor.engine

import androidx.annotation.StringRes
import app.lumen.editor.R

/**
 * Text fonts: the three system families (the ids drafts used before) and SIL Open Font License fonts from google/fonts
 * (commit 06bfe0d6), bundled in assets/fonts with their licences; every bundled font has the full Vietnamese set
 * (ă â đ ê ô ơ ư and all tone marks), checked when they were added. Pure data; FontTypefaces loads them on Android.
 */
object FontCatalog {
    enum class Group(@param:StringRes val labelRes: Int) {
        System(R.string.font_group_system),
        Modern(R.string.font_group_modern),
        Elegant(R.string.font_group_elegant),
        Display(R.string.font_group_display),
        Script(R.string.font_group_script),
    }

    /** How bold is drawn: a separate bold file, the variable font's weight axis, or Android's synthetic bold. */
    enum class Bold { File, Axis, Synthetic }

    /** [regular] / [bold] are asset paths (null for a system family); [variable] = has a `wght` axis. */
    data class Font(
        val id: String,
        val name: String,
        val group: Group,
        val regular: String? = null,
        val bold: String? = null,
        val variable: Boolean = false,
        val licence: String? = null,
    )

    private fun ofl(id: String, name: String, group: Group, bold: Boolean = false, variable: Boolean = false, licence: String = id) = Font(
        id, name, group,
        regular = "fonts/$id.ttf",
        bold = if (bold) "fonts/$id-bold.ttf" else null,
        variable = variable,
        licence = "fonts/licenses/OFL-$licence.txt",
    )

    val ALL: List<Font> = listOf(
        Font("sans", "Sans", Group.System),
        Font("serif", "Serif", Group.System),
        Font("mono", "Mono", Group.System),
        ofl("bevietnampro", "Be Vietnam Pro", Group.Modern, bold = true),
        ofl("montserrat", "Montserrat", Group.Modern, variable = true),
        ofl("nunito", "Nunito", Group.Modern, variable = true),
        ofl("lexend", "Lexend", Group.Modern, variable = true),
        ofl("quicksand", "Quicksand", Group.Modern, variable = true),
        ofl("chakrapetch", "Chakra Petch", Group.Modern, bold = true),
        ofl("playfairdisplay", "Playfair Display", Group.Elegant, variable = true),
        ofl("lora", "Lora", Group.Elegant, variable = true),
        ofl("charm", "Charm", Group.Elegant, bold = true),
        ofl("oswald", "Oswald", Group.Display, variable = true),
        ofl("anton", "Anton", Group.Display),
        ofl("bungee", "Bungee", Group.Display),
        ofl("lobster", "Lobster", Group.Display),
        ofl("pattaya", "Pattaya", Group.Display),
        ofl("pacifico", "Pacifico", Group.Script),
        ofl("dancingscript", "Dancing Script", Group.Script, variable = true),
        ofl("itim", "Itim", Group.Script),
        ofl("mali", "Mali", Group.Script, bold = true),
        ofl("sriracha", "Sriracha", Group.Script),
    )

    fun byId(id: String): Font? = ALL.firstOrNull { it.id == id }

    /** The font for a layer's id; an unknown id (a font removed in a later version) falls back to Sans. */
    fun resolve(id: String): Font = byId(id) ?: ALL.first()

    fun boldMode(f: Font): Bold = when {
        f.bold != null -> Bold.File
        f.variable -> Bold.Axis
        else -> Bold.Synthetic
    }
}
