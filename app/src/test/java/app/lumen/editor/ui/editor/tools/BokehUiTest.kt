package app.lumen.editor.ui.editor.tools

import app.lumen.editor.model.BokehState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BokehUiTest {
    @Test fun tapInsidePhotoMapsToSource() {
        val r = focusFromTap(0.25f, 0.5f) { x, y -> Pair(x * 2f, y) }
        assertNotNull(r)
        assertEquals(0.5f, r!!.first, 1e-6f)
        assertEquals(0.5f, r.second, 1e-6f)
    }

    @Test fun tapOutsidePhotoIsIgnored() {
        val id = { x: Float, y: Float -> Pair(x, y) }
        assertNull(focusFromTap(-0.1f, 0.5f, id))
        assertNull(focusFromTap(1.2f, 0.5f, id))
        assertNull(focusFromTap(0.5f, -0.01f, id))
        assertNull(focusFromTap(0.5f, 1.01f, id))
        assertNull(focusFromTap(Float.NaN, 0.5f, id))
    }

    @Test fun tapMappingOutsideSourceIsIgnored() {
        assertNull(focusFromTap(0.5f, 0.5f) { _, _ -> Pair(1.3f, 0.5f) })
        assertNull(focusFromTap(0.5f, 0.5f) { _, _ -> Pair(0.5f, -0.2f) })
        assertNull(focusFromTap(0.5f, 0.5f) { _, _ -> Pair(Float.NaN, 0.5f) })
    }

    @Test fun shapesCoverAllSevenKernels() {
        val ids = BOKEH_SHAPES.map { it.first }
        assertEquals(listOf("disc", "hexagon", "heart", "star", "cateye", "swirl", "bubble"), ids)
        assertEquals(7, ids.toSet().size)
        assertEquals(7, BOKEH_SHAPES.map { it.second }.toSet().size)
        assertTrue(BOKEH_SHAPES.all { it.second != 0 })
        assertTrue(BOKEH_SHAPES.any { it.first == BokehState().shape })
    }

    @Test fun readyOnceModelHasRun() {
        assertFalse(bokehReady(BokehState()))
        assertTrue(bokehReady(BokehState(depthId = "d")))
        assertTrue(bokehReady(BokehState(maskId = "m")))
    }
}
