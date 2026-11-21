package app.lumen.editor.data

import app.lumen.editor.model.EditState
import app.lumen.editor.model.ImageLayer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DraftStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var drafts: File
    private lateinit var sources: File
    private lateinit var store: DraftStore

    @Before fun setUp() {
        drafts = tmp.newFolder("drafts")
        sources = tmp.newFolder("sources")
        store = DraftStore(drafts, sources, null)
    }

    private fun source(name: String, ageMs: Long = 3_600_000) =
        File(sources, name).apply { writeText("img"); setLastModified(System.currentTimeMillis() - ageMs) }

    @Test fun corruptDraftIsQuarantinedNotLost() = runBlocking {
        val good = Draft("a", DraftKind.Edit, listOf(source("s1").path), edit = EditState())
        store.save(good)
        File(drafts, "b.json").writeText("{ not json")
        assertEquals(listOf("a"), store.list().map { it.id })
        assertEquals(listOf("b"), store.damaged())
        assertTrue(File(drafts, "b.json.bad").exists())
    }

    @Test fun duplicateCopiesSources() = runBlocking {
        val s = source("s1")
        store.save(Draft("a", DraftKind.Edit, listOf(s.path), edit = EditState()))
        val copy = store.duplicate("a")!!
        assertNotEquals("a", copy.id)
        assertNotEquals(s.path, copy.sources[0])
        assertTrue(File(copy.sources[0]).exists())
        store.delete(store.load("a")!!)
        assertTrue(File(copy.sources[0]).exists())
    }

    @Test fun orphanCleanupKeepsReferencedAndFreshFiles() = runBlocking {
        val used = source("used")
        val orphan = source("orphan")
        val fresh = source("fresh", ageMs = 1_000)
        store.save(Draft("a", DraftKind.Edit, listOf(used.path), edit = EditState()))
        assertEquals(3L, store.cleanOrphanSources())
        assertTrue(used.exists())
        assertFalse(orphan.exists())
        assertTrue(fresh.exists())
    }

    @Test fun layerImagesCountAsReferenced() = runBlocking {
        val main = source("main")
        val sticker = source("sticker")
        store.save(
            Draft("a", DraftKind.Edit, listOf(main.path), edit = EditState(layers = listOf(ImageLayer(id = "i", source = sticker.path)))),
        )
        store.cleanOrphanSources()
        assertTrue(sticker.exists())
    }

    // Damaged drafts used to be undeletable: the warning stayed forever and blocked the storage clean-up.
    @Test fun deleteDamagedRemovesBadFilesAndUnblocksCleanup() = runBlocking {
        val good = source("good")
        val orphan = source("orphan")
        store.save(Draft("a", DraftKind.Edit, listOf(good.path), edit = EditState()))
        File(drafts, "b.json").writeText("{ not json")
        File(drafts, "b.jpg").writeText("thumb")
        assertEquals(listOf("b"), store.damaged())
        assertEquals(0L, store.cleanOrphanSources())

        assertEquals(1, store.deleteDamaged())

        assertTrue(store.damaged().isEmpty())
        assertFalse(File(drafts, "b.json.bad").exists())
        assertFalse(File(drafts, "b.jpg").exists())
        assertEquals(listOf("a"), store.list().map { it.id })
        assertEquals(3L, store.cleanOrphanSources())
        assertTrue(good.exists())
        assertFalse(orphan.exists())
    }

    // Camera captures are stored like picked photos: a private copy that drafts reference by path.
    @Test fun importBytesStoresAPrivateSource() = runBlocking {
        val path = store.importBytes(byteArrayOf(1, 2, 3))
        assertEquals(sources.canonicalPath, File(path).parentFile!!.canonicalPath)
        assertEquals(listOf<Byte>(1, 2, 3), File(path).readBytes().toList())
        assertNotEquals(path, store.importBytes(byteArrayOf(1, 2, 3)))
    }

    @Test fun deleteAllRemovesFiles() = runBlocking {
        store.save(Draft("a", DraftKind.Edit, listOf(source("s1").path), edit = EditState()))
        store.save(Draft("b", DraftKind.Edit, listOf(source("s2").path), edit = EditState()))
        store.deleteAll(listOf("a", "b"))
        assertTrue(store.list().isEmpty())
        assertEquals(0, sources.listFiles()!!.size)
    }
}
