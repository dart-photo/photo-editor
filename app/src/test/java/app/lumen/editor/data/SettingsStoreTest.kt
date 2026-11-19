package app.lumen.editor.data

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun dir(): File = File(tmp.root, "settings")

    @Test fun roundTrips() {
        val store = SettingsStore(dir())
        val s = AppSettings(exportFormat = ExportFormat.Png, exportQuality = 80, editorExportSize = 2048, collageExportSize = 4000)
        store.save(s)
        assertEquals(s, SettingsStore(dir()).load())
    }

    @Test fun emptyDirGivesDefaults() {
        assertEquals(AppSettings(), SettingsStore(dir()).load())
    }

    @Test fun corruptFileGivesDefaults() { // Review Focus 4
        val d = dir().apply { mkdirs() }
        File(d, "settings.json").writeText("{")
        assertEquals(AppSettings(), SettingsStore(d).load())
    }

    @Test fun missingFieldsGetDefaults() {
        val d = dir().apply { mkdirs() }
        File(d, "settings.json").writeText("""{"exportQuality":80}""")
        assertEquals(AppSettings(exportQuality = 80), SettingsStore(d).load())
    }

    @Test fun qualityIsClampedOnSave() {
        val store = SettingsStore(dir())
        store.save(AppSettings(exportQuality = 10))
        assertEquals(70, store.load().exportQuality)
        store.save(AppSettings(exportQuality = 500))
        assertEquals(100, store.load().exportQuality)
    }
}
