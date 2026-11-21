package app.lumen.editor.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackActionsTest {
    @Test fun missingPackOffersDownloadOnly() {
        assertEquals(listOf(PackAction.Download), packActions(installed = false, downloading = false, hasDownloadedFile = false))
    }

    @Test fun downloadingPackOffersCancelOnly() {
        // A half-downloaded file must not be removable mid-download.
        assertEquals(listOf(PackAction.Cancel), packActions(installed = false, downloading = true, hasDownloadedFile = true))
    }

    @Test fun downloadedPackOffersRemove() {
        assertEquals(listOf(PackAction.Remove), packActions(installed = true, downloading = false, hasDownloadedFile = true))
    }

    @Test fun bundledPackOffersNothing() {
        assertEquals(emptyList<PackAction>(), packActions(installed = true, downloading = false, hasDownloadedFile = false))
    }

    @Test fun brokenPackOffersDownloadAndRemove() {
        // A file is present but the pack is not complete (e.g. MobileSAM missing its decoder): fetch again, or clear it.
        assertEquals(listOf(PackAction.Download, PackAction.Remove), packActions(installed = false, downloading = false, hasDownloadedFile = true))
    }

    @Test fun groupOpensWhileDownloading() {
        assertTrue(packGroupStartsOpen(downloadingCount = 1))
        assertFalse(packGroupStartsOpen(downloadingCount = 0))
    }
}
