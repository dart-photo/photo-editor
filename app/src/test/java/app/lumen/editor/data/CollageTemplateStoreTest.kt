package app.lumen.editor.data

import app.lumen.editor.model.Axis
import app.lumen.editor.model.CellImage
import app.lumen.editor.model.CollageMode
import app.lumen.editor.model.CollageState
import app.lumen.editor.model.LayoutNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CollageTemplateStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun root(n: Int): LayoutNode = LayoutNode.Split(Axis.Row, List(n) { LayoutNode.Leaf(it) })

    private fun state(vararg sources: String, mode: CollageMode = CollageMode.Grid) = CollageState(
        templateId = "t", root = root(sources.size), images = sources.map { CellImage(it) },
        spacing = 0.03f, cornerRadius = 0.04f, background = 0xFF112233, backgroundKind = "gradient",
        background2 = 0xFF445566, gradientAngle = 30f, mode = mode,
    )

    @Test fun saveThenListReturnsNameForSameCountOnly() {
        val store = CollageTemplateStore(tmp.newFolder())
        store.save("Ba ảnh", state("/a.jpg", "/b.jpg", "/c.jpg"))
        assertEquals(listOf("Ba ảnh"), store.list(3).map { it.name })
        assertTrue(store.list(2).isEmpty())
        assertTrue(store.list(4).isEmpty())
    }

    @Test fun corruptFileIsSkipped() {
        val dir = tmp.newFolder()
        val store = CollageTemplateStore(dir)
        store.save("Tốt", state("/a.jpg", "/b.jpg"))
        File(dir, "broken.json").writeText("{not json")
        File(dir, "empty.json").writeText("")
        assertEquals(listOf("Tốt"), store.list(2).map { it.name })
    }

    @Test fun savedTemplateHasNoPhotoPaths() {
        val dir = tmp.newFolder()
        val store = CollageTemplateStore(dir)
        val t = store.save("X", state("/secret/a.jpg", "/secret/b.jpg"))
        assertTrue(t.style.images.all { it.source == "" })
        assertTrue(dir.listFiles().orEmpty().none { it.readText().contains("/secret/") })
    }

    @Test fun applyKeepsPhotosAndTakesStyle() {
        val store = CollageTemplateStore(tmp.newFolder())
        val t = store.save("X", state("/a.jpg", "/b.jpg"))
        val target = CollageState(
            templateId = "other", root = LayoutNode.Split(Axis.Column, listOf(LayoutNode.Leaf(0), LayoutNode.Leaf(1))),
            images = listOf(CellImage("/p.jpg"), CellImage("/q.jpg")),
        )
        val out = store.apply(t, target)
        assertEquals(listOf("/p.jpg", "/q.jpg"), out.images.map { it.source })
        assertEquals(t.style.root, out.root)
        assertEquals(t.style.mode, out.mode)
        assertEquals(0.03f, out.spacing)
        assertEquals(0.04f, out.cornerRadius)
        assertEquals(0xFF112233, out.background)
        assertEquals("gradient", out.backgroundKind)
        assertEquals(0xFF445566, out.background2)
    }

    @Test fun applyWithDifferentCountReturnsTargetUnchanged() {
        val store = CollageTemplateStore(tmp.newFolder())
        val t = store.save("X", state("/a.jpg", "/b.jpg"))
        val target = state("/p.jpg", "/q.jpg", "/r.jpg")
        assertEquals(target, store.apply(t, target))
    }

    @Test fun freeModeCarriesPerSlotPose() {
        val store = CollageTemplateStore(tmp.newFolder())
        val src = state("/a.jpg", "/b.jpg", mode = CollageMode.Free).copy(
            images = listOf(
                CellImage("/a.jpg", cx = 0.2f, cy = 0.3f, size = 0.6f, rotation = 15f),
                CellImage("/b.jpg", cx = 0.8f, cy = 0.7f, size = 0.3f, rotation = -10f),
            ),
        )
        val t = store.save("Free", src)
        val out = store.apply(t, state("/p.jpg", "/q.jpg"))
        assertEquals(CollageMode.Free, out.mode)
        assertEquals(listOf("/p.jpg", "/q.jpg"), out.images.map { it.source })
        assertEquals(listOf(0.2f, 0.8f), out.images.map { it.cx })
        assertEquals(listOf(0.3f, 0.7f), out.images.map { it.cy })
        assertEquals(listOf(0.6f, 0.3f), out.images.map { it.size })
        assertEquals(listOf(15f, -10f), out.images.map { it.rotation })
    }

    @Test fun screenshotCropsAreNotSaved() {
        val store = CollageTemplateStore(tmp.newFolder())
        val src = state("/a.jpg", "/b.jpg", mode = CollageMode.StitchVertical).copy(
            shotTrim = true, shotCrops = listOf(app.lumen.editor.model.ShotCrop(0f, 0.8f), app.lumen.editor.model.ShotCrop(0.3f, 1f)),
        )
        val t = store.save("Shots", src)
        assertTrue(t.style.shotTrim)
        assertTrue(t.style.shotCrops.isEmpty())
    }

    @Test fun deleteRemovesFromList() {
        val store = CollageTemplateStore(tmp.newFolder())
        val a = store.save("A", state("/a.jpg", "/b.jpg"))
        store.save("B", state("/a.jpg", "/b.jpg"))
        store.delete(a.id)
        assertFalse(store.list(2).any { it.id == a.id })
        assertEquals(listOf("B"), store.list(2).map { it.name })
        store.delete("../escape")   // must be ignored, not throw
    }
}
