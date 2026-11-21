package app.lumen.editor.ui.editor

import app.lumen.editor.data.ModelDownloader.Outcome

/**
 * What the editor shows after a model pack download ends. [error] is the editor's on-canvas message, which stays until
 * something replaces it, so only failures go there. Success is a short [toast]: a "model installed" line in [error] never
 * went away. [downloadError] remembers the failure text, so a later successful download clears it (and nothing else).
 */
internal data class PackOutcomeUi(val error: String?, val downloadError: String?, val toast: String?)

internal fun packOutcomeUi(
    outcome: Outcome,
    error: String?,
    downloadError: String?,
    installedText: String,
    failureText: (Outcome) -> String,
): PackOutcomeUi = when (outcome) {
    is Outcome.Installed -> PackOutcomeUi(
        error = if (error != null && error == downloadError) null else error,
        downloadError = null,
        toast = installedText,
    )
    is Outcome.Corrupt, is Outcome.Failed -> failureText(outcome).let { PackOutcomeUi(error = it, downloadError = it, toast = null) }
    is Outcome.Cancelled -> PackOutcomeUi(error, downloadError, toast = null)
}
