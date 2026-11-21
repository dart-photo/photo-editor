package app.lumen.editor.ui.editor

import app.lumen.editor.data.ModelDownloader.Outcome
import app.lumen.editor.data.ModelDownloader.Reason
import app.lumen.editor.data.ModelPacks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PackOutcomeUiTest {
    private val pack = ModelPacks.SAM
    private fun ui(o: Outcome, error: String?, downloadError: String?) =
        packOutcomeUi(o, error, downloadError, installedText = "Đã cài model", failureText = { "fail:" + it.pack.id })

    // The bug: "Đã cài model" went into the editor's persistent error text and never went away.
    @Test fun installedIsAToastNotAPersistentMessage() {
        val r = ui(Outcome.Installed(pack), error = null, downloadError = null)
        assertEquals("Đã cài model", r.toast)
        assertNull(r.error)
    }

    @Test fun installedClearsTheEarlierDownloadFailure() {
        val r = ui(Outcome.Installed(pack), error = "fail:sam", downloadError = "fail:sam")
        assertNull(r.error)
        assertNull(r.downloadError)
    }

    @Test fun installedKeepsAnUnrelatedError() {
        val r = ui(Outcome.Installed(pack), error = "Không tách được nền", downloadError = "fail:sam")
        assertEquals("Không tách được nền", r.error)
    }

    @Test fun failureStaysOnScreenAndIsRemembered() {
        val r = ui(Outcome.Failed(pack, "x", Reason.OFFLINE), error = null, downloadError = null)
        assertEquals("fail:sam", r.error)
        assertEquals("fail:sam", r.downloadError)
        assertNull(r.toast)
    }

    @Test fun corruptStaysOnScreen() {
        val r = ui(Outcome.Corrupt(pack), error = null, downloadError = null)
        assertEquals("fail:sam", r.error)
    }

    @Test fun cancelLeavesEverythingAsItWas() {
        val r = ui(Outcome.Cancelled(pack), error = "e", downloadError = "d")
        assertEquals(PackOutcomeUi(error = "e", downloadError = "d", toast = null), r)
    }
}
