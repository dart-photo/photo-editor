package app.lumen.editor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ModelStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private val single = "single-model".toByteArray()
    private val partA = "part-a".toByteArray()
    private val partB = "part-b".toByteArray()

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    private val zip = zipOf("dir/a.bin" to partA, "b-renamed.bin" to partB, "readme.txt" to "x".toByteArray())

    private val one = ModelPack("one", listOf(ModelFile("one.onnx", sha(single), single.size.toLong())), "https://example.test/one", "MIT")
    private val two = ModelPack(
        "two",
        listOf(ModelFile("a.onnx", sha(partA), 6), ModelFile("b.onnx", sha(partB), 6)),
        "https://example.test/two", "MIT", zipSha256 = sha(zip),
    )

    private fun store() = ModelStore(File(tmp.root, "models"), null, listOf(one, two))
    private fun leftovers() = File(tmp.root, "models").listFiles().orEmpty().map { it.name }.filter { it.endsWith(".tmp") || it.endsWith(".part") }

    @Test fun matchingHashInstallsUnderCatalogName() {
        val s = store()
        val r = s.import(single.inputStream())
        assertEquals(ImportResult.Installed(one, listOf("one.onnx")), r)
        assertTrue(s.isInstalled(one))
        assertEquals("single-model", s.file("one.onnx")!!.readText())
        assertTrue(leftovers().isEmpty())
    }

    @Test fun unknownFileLeavesNothingBehind() {
        val s = store()
        assertEquals(ImportResult.Unknown, s.import("something else".toByteArray().inputStream()))
        assertEquals(emptyList<String>(), File(tmp.root, "models").list().orEmpty().toList())
        assertFalse(s.isInstalled(one))
    }

    @Test fun zipInstallsBothEntriesUnderCatalogNames() {
        val s = store()
        val r = s.import(zip.inputStream()) as ImportResult.Installed
        assertEquals(two, r.pack)
        assertEquals(setOf("a.onnx", "b.onnx"), r.files.toSet())
        assertTrue(s.isInstalled(two))
        assertEquals("part-a", s.file("a.onnx")!!.readText())
        assertTrue(leftovers().isEmpty())
    }

    @Test fun unlistedZipIsUnknown() {
        val s = store()
        assertEquals(ImportResult.Unknown, s.import(zipOf("a.onnx" to partA).inputStream()))
        assertFalse(s.isInstalled(two))
    }

    @Test fun singlePartOfAMultiFilePackIsPartial() {
        val s = store()
        assertTrue(s.import(partA.inputStream()) is ImportResult.Installed)
        assertFalse(s.isInstalled(two))
        assertNotNull(s.file("a.onnx"))
        assertNull(s.file("b.onnx"))
    }

    @Test fun deleteRemovesOnlyThatPacksImportedFiles() {
        val s = store()
        s.import(single.inputStream())
        s.import(zip.inputStream())
        s.delete(two)
        assertFalse(s.isInstalled(two))
        assertNull(s.file("a.onnx"))
        assertTrue(s.isInstalled(one))
    }

    @Test fun unreadableInputFailsCleanly() {
        val s = store()
        val broken = object : java.io.InputStream() { override fun read(): Int = throw java.io.IOException("boom") }
        assertTrue(s.import(broken) is ImportResult.Failed)
        assertTrue(leftovers().isEmpty())
    }
}
