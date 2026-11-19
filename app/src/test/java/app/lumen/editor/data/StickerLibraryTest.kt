package app.lumen.editor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StickerLibraryTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun newFilesAreUniqueAndInsideDir() {
        val dir = File(tmp.root, "s")
        val lib = StickerLibrary(dir)
        val a = lib.newFile()
        val b = lib.newFile()
        assertNotEquals(a.name, b.name)
        assertEquals(dir.canonicalPath, a.parentFile!!.canonicalPath)
        assertTrue(a.name.endsWith(".png"))
    }

    @Test fun listsNewestFirstAndSkipsNonPng() {
        val dir = tmp.newFolder("s2")
        val lib = StickerLibrary(dir)
        val old = lib.newFile().apply { writeText("a"); setLastModified(1_000) }
        val new = lib.newFile().apply { writeText("b"); setLastModified(5_000) }
        File(dir, "note.txt").writeText("x")
        assertEquals(listOf(new, old), lib.list())
    }

    @Test fun deleteRemovesFile() {
        val lib = StickerLibrary(tmp.newFolder("s3"))
        val f = lib.newFile().apply { writeText("a") }
        assertTrue(lib.delete(f))
        assertFalse(f.exists())
        assertTrue(lib.list().isEmpty())
    }
}
