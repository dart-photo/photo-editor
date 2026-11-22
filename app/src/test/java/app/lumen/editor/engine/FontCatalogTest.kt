package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FontCatalogTest {
    // Unit tests run from the app module directory.
    private val assets = File("src/main/assets")

    @Test fun idsAreUniqueAndSystemFontsStayFirst() {
        val ids = FontCatalog.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        // Drafts saved before the bundled fonts used these ids; they must keep working.
        assertEquals(listOf("sans", "serif", "mono"), ids.take(3))
        assertTrue(FontCatalog.ALL.take(3).all { it.regular == null })
    }

    @Test fun manyBundledVietnameseFontsInEveryGroup() {
        val bundled = FontCatalog.ALL.filter { it.regular != null }
        assertTrue(bundled.size >= 18)
        for (g in FontCatalog.Group.entries.filter { it != FontCatalog.Group.System }) {
            assertTrue("$g", bundled.count { it.group == g } >= 3)
        }
    }

    @Test fun everyFileIsBundledWithItsLicence() {
        for (f in FontCatalog.ALL) {
            for (path in listOfNotNull(f.regular, f.bold)) assertTrue(path, File(assets, path).isFile)
            f.licence?.let { assertTrue(it, File(assets, it).isFile) }
            if (f.regular != null) assertTrue(f.id, f.licence != null)
        }
    }

    @Test fun unknownIdFallsBackToSans() {
        assertNull(FontCatalog.byId("gone"))
        assertEquals("sans", FontCatalog.resolve("gone").id)
        assertEquals("lora", FontCatalog.resolve("lora").id)
    }

    @Test fun boldUsesTheRealBoldFileOrTheWeightAxis() {
        assertEquals(FontCatalog.Bold.File, FontCatalog.boldMode(FontCatalog.resolve("bevietnampro")))
        assertEquals(FontCatalog.Bold.Axis, FontCatalog.boldMode(FontCatalog.resolve("montserrat")))
        assertEquals(FontCatalog.Bold.Synthetic, FontCatalog.boldMode(FontCatalog.resolve("pacifico")))
    }
}
