package app.lumen.editor.data

import app.lumen.editor.collage.PosterTemplates
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageMode
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.LayoutNode
import app.lumen.editor.model.MemeCaption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PosterTemplateStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val base = PosterTemplates.BUILT_IN.first { it.texts.size >= 2 }

    private fun state(captions: List<MemeCaption>) = CollageState(
        templateId = "g", root = LayoutNode.Leaf(0), images = listOf(CellImage("/secret/a.jpg")),
        mode = CollageMode.Poster, poster = base, posterCaptions = captions,
    )

    @Test fun saveBakesTypedTextsAndOverrides() {
        val store = PosterTemplateStore(tmp.newFolder())
        val t = store.save("Của tôi", state(listOf(MemeCaption("Đà Lạt", scale = 1.5f, color = 0xFF00FF00), MemeCaption("Mùa đông"))))!!
        assertEquals("Của tôi", t.name)
        assertNotEquals(base.id, t.id)
        assertEquals("Đà Lạt", t.texts[0].text)
        assertEquals("", t.texts[0].key)
        assertEquals(0xFF00FF00, t.texts[0].color)
        assertEquals(base.texts[0].size * 1.5f, t.texts[0].size, 1e-5f)
        assertEquals("Mùa đông", t.texts[1].text)
        // Boxes without a typed caption keep the template's own text.
        assertEquals(base.cells, t.cells)
        assertEquals(listOf(t.id), store.list().map { it.id })
    }

    @Test fun nothingToSaveOutsidePosterMode() {
        val store = PosterTemplateStore(tmp.newFolder())
        assertEquals(null, store.save("x", state(emptyList()).copy(poster = null)))
    }

    @Test fun savedFileHasNoPhotoPaths() {
        val dir = tmp.newFolder()
        PosterTemplateStore(dir).save("x", state(emptyList()))
        assertTrue(dir.listFiles().orEmpty().none { it.readText().contains("/secret/") })
    }

    @Test fun corruptFilesAreSkippedAndDeleteWorks() {
        val dir = tmp.newFolder()
        val store = PosterTemplateStore(dir)
        val a = store.save("A", state(emptyList()))!!
        val b = store.save("B", state(emptyList()))!!
        File(dir, "bad.json").writeText("{oops")
        assertEquals(setOf(a.id, b.id), store.list().map { it.id }.toSet())
        store.delete(a.id)
        store.delete("../x")
        assertEquals(listOf(b.id), store.list().map { it.id })
    }
}
