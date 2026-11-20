package app.lumen.editor.ui.i18n

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import java.util.Locale

/** UI language (10 §10.7): "system" follows the phone, "vi" / "en" force one. Resources: values/ = Vietnamese, values-en/ = English. */
object AppLocale {
    val LANGUAGES = listOf("system", "vi", "en")

    /** [base] with its configuration switched to [language]; [base] itself for "system" or an unknown value. */
    fun wrap(base: Context, language: String): Context {
        val locale = when (language) {
            "vi" -> Locale.forLanguageTag("vi")
            "en" -> Locale.ENGLISH
            else -> return base
        }
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return base.createConfigurationContext(config)
    }
}

/**
 * Localised strings for code without a Compose context (view models, engine messages). [init] is called with the
 * language-wrapped context at start-up and after a language change; before that, ids come back as an empty string.
 */
object Strings {
    @Volatile private var ctx: Context? = null

    fun init(context: Context) {
        ctx = context
    }

    fun t(@StringRes id: Int, vararg args: Any): String {
        val c = ctx ?: return ""
        return if (args.isEmpty()) c.getString(id) else c.getString(id, *args)
    }
}
