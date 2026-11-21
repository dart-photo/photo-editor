package app.lumen.editor.ui.settings

/** What one model-pack row in Settings offers, left to right. */
enum class PackAction { Download, Cancel, Remove }

/**
 * Buttons for one pack row. While downloading only Cancel shows, so a half-written file cannot be removed under the
 * downloader. Remove needs a downloaded file: bundled files cannot be removed, so a bundled-only pack offers nothing.
 * A pack with a file but not complete offers both Download (fetch the rest) and Remove (clear it).
 */
fun packActions(installed: Boolean, downloading: Boolean, hasDownloadedFile: Boolean): List<PackAction> = when {
    downloading -> listOf(PackAction.Cancel)
    else -> buildList {
        if (!installed) add(PackAction.Download)
        if (hasDownloadedFile) add(PackAction.Remove)
    }
}

/** The AI-models group starts collapsed, except while a download runs, so its progress is in view. */
fun packGroupStartsOpen(downloadingCount: Int): Boolean = downloadingCount > 0
