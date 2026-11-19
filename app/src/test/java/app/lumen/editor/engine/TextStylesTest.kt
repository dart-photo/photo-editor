package app.lumen.editor.engine

import app.lumen.editor.model.TextLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextStylesTest {
    private val base = TextLayer(id = "t", text = "Xin chào", cx = 0.2f, cy = 0.7f, scale = 0.1f, rotation = 12f)

    @Test fun sixUniquePresets() {
        assertEquals(6, TextStyles.all.size)
        assertEquals(6, TextStyles.all.map { it.id }.toSet().size)
    }

    @Test fun presetsKeepPoseAndContent() {
        for (s in TextStyles.all) {
            val r = s.apply(base)
            assertEquals(s.id, base.id, r.id)
            assertEquals(s.id, base.text, r.text)
            assertEquals(s.id, base.cx, r.cx, 0f)
            assertEquals(s.id, base.cy, r.cy, 0f)
            assertEquals(s.id, base.scale, r.scale, 0f)
            assertEquals(s.id, base.rotation, r.rotation, 0f)
            assertEquals(s.id, base.opacity, r.opacity, 0f)
            assertEquals(s.id, base.blend, r.blend)
            assertTrue(s.id, r.strokeWidth in 0f..0.2f)
            assertTrue(s.id, r.shadow in 0f..1f)
        }
    }

    @Test fun unknownIdIsNull() {
        assertNull(TextStyles.byId("bogus"))
        assertEquals("title", TextStyles.byId("title")!!.id)
    }
}
