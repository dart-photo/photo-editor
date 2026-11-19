package app.lumen.editor.data

import app.lumen.editor.engine.ai.Mask
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MaskStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun roundTrips() {
        val store = MaskStore(File(tmp.root, "masks"))
        val mask = Mask(3, 2, byteArrayOf(0, 1, 2, 127, -128, -1))
        val id = store.save(mask)
        val back = store.load(id)!!
        assertEquals(3, back.width)
        assertEquals(2, back.height)
        assertArrayEquals(mask.alpha, back.alpha)
    }

    @Test fun idsAreUnique() {
        val store = MaskStore(tmp.root)
        val m = Mask(1, 1, byteArrayOf(1))
        assertNotEquals(store.save(m), store.save(m))
    }

    @Test fun unknownOrBlankIdGivesNull() {
        val store = MaskStore(tmp.root)
        assertNull(store.load("does-not-exist"))
        assertNull(store.load(""))
        assertNull(store.load("../../etc/passwd"))
    }

    @Test fun garbageFileGivesNull() {
        val store = MaskStore(tmp.root)
        val id = store.save(Mask(2, 2, ByteArray(4)))
        val f = tmp.root.listFiles()!!.first { it.name.startsWith(id) }
        f.writeBytes(ByteArray(40) { it.toByte() })
        assertNull(store.load(id))
        f.writeBytes(ByteArray(3))
        assertNull(store.load(id))
        f.writeBytes(ByteArray(0))
        assertNull(store.load(id))
    }

    @Test fun truncatedFileGivesNull() {
        val store = MaskStore(tmp.root)
        val id = store.save(Mask(32, 32, ByteArray(1024) { (it * 7).toByte() }))
        val f = tmp.root.listFiles()!!.first { it.name.startsWith(id) }
        val bytes = f.readBytes()
        f.writeBytes(bytes.copyOf(bytes.size / 2))
        assertNull(store.load(id))
    }

    @Test fun deleteRemovesAndToleratesMissing() {
        val store = MaskStore(tmp.root)
        val id = store.save(Mask(1, 1, byteArrayOf(5)))
        store.delete(id)
        assertNull(store.load(id))
        store.delete(id)
        store.delete("zzz")
        assertFalse(tmp.root.listFiles()!!.any { it.name.startsWith(id) })
    }
}
