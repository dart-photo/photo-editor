package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PresetStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun saveListApplyKeepsGeometryAndLayers() {
        val store = PresetStore(tmp.newFolder())
        val src = EditState(adjust = Adjustments(exposure = 0.4f), filter = FilterState("film", 0.5f))
        val p = store.save("Ấm", src)
        assertEquals(listOf("Ấm"), store.list().map { it.name })
        val target = EditState(crop = CropState(quarterTurns = 1), layers = listOf(TextLayer(id = "t", text = "x")))
        val out = store.apply(p, target)
        assertEquals(0.4f, out.adjust.exposure)
        assertEquals("film", out.filter.id)
        assertEquals(1, out.crop.quarterTurns)
        assertEquals(1, out.layers.size)
    }

    @Test fun corruptPresetFileIsSkipped() {
        val dir = tmp.newFolder()
        File(dir, "bad.json").writeText("{")
        assertTrue(PresetStore(dir).list().isEmpty())
    }

    @Test fun favouritesToggle() {
        val s = PresetStore(tmp.newFolder())
        assertEquals(setOf("film"), s.toggleFavourite("film"))
        assertTrue(s.toggleFavourite("film").isEmpty())
    }
}
