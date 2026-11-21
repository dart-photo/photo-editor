package app.lumen.editor.ui.common

/** Photos accepted from another app's result; [tooMany] when more images came back than allowed, [skipped] = non-images dropped. */
data class PickResult<T>(val accepted: List<T>, val tooMany: Boolean, val skipped: Int)

/**
 * Reads what an `ACTION_GET_CONTENT` app (Google Photos, a file manager…) returned. Such apps ignore any count limit and
 * may hand back videos, so the result is filtered and capped here. Pure: the URI type is generic for unit tests.
 */
object PhotoResultParser {
    /**
     * [single] is `Intent.data`, [clip] the `ClipData` items (some apps set both, with the first item repeated).
     * Items whose MIME type is known and not `image/…` are skipped; an unknown type is kept, the import reports it if
     * it cannot be decoded. The first [max] images are accepted.
     */
    fun <T> parse(single: T?, clip: List<T>, max: Int, mimeOf: (T) -> String?): PickResult<T> {
        val candidates = LinkedHashSet<T>()
        if (single != null && single !in clip) candidates += single
        candidates += clip
        val images = candidates.filter { uri -> mimeOf(uri)?.lowercase()?.startsWith("image/") ?: true }
        val limit = max.coerceAtLeast(1)
        return PickResult(images.take(limit), images.size > limit, candidates.size - images.size)
    }
}
