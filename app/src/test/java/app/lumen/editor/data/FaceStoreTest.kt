package app.lumen.editor.data

import app.lumen.editor.engine.ai.Face
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FaceStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun face(seed: Int, tooSmall: Boolean = false) = Face(
        FloatArray(Face.COUNT * 2) { (it * 7 + seed) % 1000 / 1000f },
        0.1f * seed, 0.2f, 0.1f * seed + 0.3f, 0.8f, tooSmall,
    )

    @Test
    fun roundTripKeepsPointsBoundsAndFlags() {
        val store = FaceStore(File(tmp.root, "faces"))
        val faces = listOf(face(1), face(2, tooSmall = true))
        val loaded = store.load(store.save(faces))
        assertNotNull(loaded)
        assertEquals(2, loaded!!.size)
        for (i in faces.indices) {
            assertArrayEquals(faces[i].points, loaded[i].points, 0f)
            assertEquals(faces[i].left, loaded[i].left, 0f)
            assertEquals(faces[i].top, loaded[i].top, 0f)
            assertEquals(faces[i].right, loaded[i].right, 0f)
            assertEquals(faces[i].bottom, loaded[i].bottom, 0f)
            assertEquals(faces[i].tooSmall, loaded[i].tooSmall)
        }
        assertFalse(loaded[0].tooSmall)
        assertTrue(loaded[1].tooSmall)
    }

    @Test
    fun emptyListCanBeSaved() {
        val store = FaceStore(tmp.newFolder())
        assertEquals(emptyList<Face>(), store.load(store.save(emptyList())))
    }

    @Test
    fun unknownOrMalformedIdLoadsNull() {
        val store = FaceStore(tmp.newFolder())
        assertNull(store.load("00000000-0000-0000-0000-000000000000"))
        assertNull(store.load("../../etc/passwd"))
        assertNull(store.load(""))
    }

    @Test
    fun garbageFileLoadsNull() {
        val dir = tmp.newFolder()
        val store = FaceStore(dir)
        val id = store.save(listOf(face(1)))
        File(dir, "$id.face").writeBytes(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9))
        assertNull(store.load(id))
        // Truncated real file.
        val id2 = store.save(listOf(face(1)))
        val f = File(dir, "$id2.face")
        f.writeBytes(f.readBytes().copyOf(20))
        assertNull(store.load(id2))
    }
}
