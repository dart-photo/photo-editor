package app.lumen.editor.data

import app.lumen.editor.R
import app.lumen.editor.engine.BeatStyle
import app.lumen.editor.engine.Transition
import app.lumen.editor.ui.i18n.Strings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.UUID

/** What a slideshow preset sets: the transition (without music), seconds per photo, the beat effect (with music) and the frame ratio. */
data class SlideshowLook(val transition: Transition, val seconds: Float, val beatStyle: BeatStyle, val ratio: Pair<Int, Int>) {
    companion object {
        const val MIN_SECONDS = 1f
        const val MAX_SECONDS = 6f
        val RATIOS = listOf(16 to 9, 9 to 16, 1 to 1, 4 to 5)
    }
}

data class SlideshowPreset(val id: String, val name: String, val look: SlideshowLook)

/**
 * Saved slideshow presets ("Của tôi"), one small JSON file each in app-private storage, shareable as a file like the
 * photo presets. Unknown values in a file fall back to defaults so an edited or newer file still imports.
 */
class SlideshowPresetStore(private val dir: File) {
    private val json = Json { ignoreUnknownKeys = true }

    init {
        dir.mkdirs()
    }

    fun list(): List<SlideshowPreset> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
            .mapNotNull { f -> runCatching { decode(f.nameWithoutExtension, json.parseToJsonElement(f.readText()).jsonObject) }.getOrNull() }

    fun save(name: String, look: SlideshowLook): SlideshowPreset {
        val clean = name.trim().take(40).ifEmpty { Strings.t(R.string.core_default_preset_name) }
        val safe = clean.replace(Regex("[^A-Za-z0-9_-]"), "").take(40).ifEmpty { "show" }
        val p = SlideshowPreset("$safe-${UUID.randomUUID().toString().take(6)}", clean, look)
        writeAtomic(File(dir, "${p.id}.json"), exportJson(p))
        return p
    }

    fun delete(id: String) {
        if (id.contains('/') || id.contains('\\') || id.contains("..")) return
        File(dir, "$id.json").delete()
    }

    fun exportJson(p: SlideshowPreset): String = json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put(FORMAT_KEY, JsonPrimitive(FORMAT_VERSION))
            put("name", JsonPrimitive(p.name))
            put("transition", JsonPrimitive(p.look.transition.name))
            put("seconds", JsonPrimitive(p.look.seconds))
            put("beatStyle", JsonPrimitive(p.look.beatStyle.name))
            put("ratio", JsonPrimitive("${p.look.ratio.first}:${p.look.ratio.second}"))
        },
    )

    /** The name a slideshow preset file carries; null when it is not one. */
    fun peekName(text: String): String? = runCatching {
        val root = json.parseToJsonElement(text).jsonObject
        if (root[FORMAT_KEY] == null) null else root["name"]?.jsonPrimitive?.content?.trim()?.take(40)
    }.getOrNull()

    /** Parses a shared file and saves it under a new id (a taken name gets " (2)"…); never throws. */
    fun importJson(text: String): Result<SlideshowPreset> = runCatching {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES) { Strings.t(R.string.core_preset_too_big) }
        require(text.isNotBlank()) { Strings.t(R.string.core_preset_empty) }
        val root = json.parseToJsonElement(text).jsonObject
        val version = root[FORMAT_KEY] ?: error(Strings.t(R.string.core_preset_not_preset))
        require(version.jsonPrimitive.int == FORMAT_VERSION) { Strings.t(R.string.core_preset_version) }
        val p = decode("", root)
        val base = p.name.ifEmpty { Strings.t(R.string.core_default_preset_name) }
        val taken = list().map { it.name }.toSet()
        var name = base
        var n = 2
        while (name in taken) name = "$base ($n)".also { n++ }
        save(name, p.look)
    }.recoverCatching { e -> throw IllegalArgumentException(e.message?.takeIf { it.length < 80 } ?: Strings.t(R.string.core_preset_invalid)) }

    private fun decode(id: String, root: JsonObject): SlideshowPreset {
        require(root[FORMAT_KEY] != null)
        fun str(k: String) = root[k]?.jsonPrimitive?.content
        val transition = Transition.entries.firstOrNull { it.name == str("transition") } ?: Transition.Fade
        val style = BeatStyle.entries.firstOrNull { it.name == str("beatStyle") } ?: BeatStyle.Mix
        val seconds = (root["seconds"]?.jsonPrimitive?.floatOrNull ?: 2.5f).coerceIn(SlideshowLook.MIN_SECONDS, SlideshowLook.MAX_SECONDS)
        val ratio = str("ratio")?.split(':')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 }?.let { it[0] to it[1] }
            ?.takeIf { it in SlideshowLook.RATIOS } ?: SlideshowLook.RATIOS[0]
        return SlideshowPreset(id, str("name")?.trim()?.take(40).orEmpty(), SlideshowLook(transition, seconds, style, ratio))
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            tmp.delete()
            throw java.io.IOException("cannot write ${target.name}")
        }
    }

    companion object {
        const val BUILTIN_PREFIX = "builtin:"
        private const val FORMAT_KEY = "lumenSlideshowPreset"
        private const val FORMAT_VERSION = 1
    }
}

/** Slideshow presets that ship with the app ("Có sẵn"); display names come from string resources by id. */
object BuiltinSlideshowPresets {
    private fun p(id: String, t: Transition, s: Float, b: BeatStyle, r: Pair<Int, Int>) =
        SlideshowPreset(SlideshowPresetStore.BUILTIN_PREFIX + id, id, SlideshowLook(t, s, b, r))

    val ALL: List<SlideshowPreset> = listOf(
        p("beat_drop", Transition.Fade, 1f, BeatStyle.Mix, 9 to 16),
        p("hype", Transition.Fade, 1f, BeatStyle.Shake, 9 to 16),
        p("glitch", Transition.Fade, 1.5f, BeatStyle.Glitch, 9 to 16),
        p("flash", Transition.Fade, 2f, BeatStyle.Flash, 1 to 1),
        p("story", Transition.Slide, 2.5f, BeatStyle.Punch, 4 to 5),
        p("travel", Transition.Slide, 2f, BeatStyle.Mix, 16 to 9),
        p("memories", Transition.KenBurns, 4f, BeatStyle.Punch, 16 to 9),
        p("cinematic", Transition.KenBurns, 5f, BeatStyle.Cuts, 16 to 9),
        p("gentle", Transition.Fade, 3f, BeatStyle.Cuts, 16 to 9),
    )
}
