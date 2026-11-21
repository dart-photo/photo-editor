package app.lumen.editor.data

import app.lumen.editor.model.Watermark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WatermarkStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun saveListAndReplace() {
        val store = WatermarkStore(tmp.newFolder("wm"))
        assertTrue(store.list().isEmpty())
        store.save(Watermark(id = "a", text = "Lumen"))
        store.save(Watermark(id = "b", text = "Shop", corner = "tl"))
        // Newest first.
        assertEquals(listOf("b", "a"), store.list().map { it.id })
        store.save(Watermark(id = "a", text = "Lumen 2"))
        assertEquals(listOf("a", "b"), store.list().map { it.id })
        assertEquals("Lumen 2", store.list().first().text)
        // A fresh store on the same folder reads the same list.
        assertEquals(2, WatermarkStore(store.dir).list().size)
    }

    @Test fun deleteRemovesTheLogoToo() {
        val store = WatermarkStore(tmp.newFolder("wm"))
        val logo = store.newLogoFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }
        store.save(Watermark(id = "a", text = "", logo = logo.name))
        assertEquals(logo, store.logoFile(store.list().single()))
        store.delete("a")
        assertTrue(store.list().isEmpty())
        assertFalse(logo.exists())
    }

    @Test fun logoNamesCannotLeaveTheFolder() {
        val store = WatermarkStore(tmp.newFolder("wm"))
        val outside = File(tmp.root, "secret.png").apply { writeText("x") }
        val w = Watermark(id = "x", logo = "../secret.png")
        assertNull(store.logoFile(w))
        store.save(w)
        store.delete("x")
        assertTrue(outside.exists())
        assertNull(store.logoFile(Watermark(id = "y", logo = "missing.png")))
    }

    @Test fun corruptFileReadsAsEmpty() {
        val dir = tmp.newFolder("wm")
        File(dir, WatermarkStore.FILE).writeText("{not json")
        assertTrue(WatermarkStore(dir).list().isEmpty())
    }

    @Test fun emptyWatermarkIsNotSaved() {
        val store = WatermarkStore(tmp.newFolder("wm"))
        store.save(Watermark(id = "a", text = "  "))
        assertTrue(store.list().isEmpty())
    }
}
