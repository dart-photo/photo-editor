package app.lumen.editor.engine

import app.lumen.editor.model.EditState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FaceState
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupState
import app.lumen.editor.model.MakeupStroke
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MakeupLookTest {
    private val red = floatArrayOf(0.75f, 0.1f, 0.15f)

    @Test
    fun tintKeepsShadingAndTakesTheHue() {
        val dark = MakeupLook.tint(floatArrayOf(0.3f, 0.25f, 0.25f), red, 1f)
        val lit = MakeupLook.tint(floatArrayOf(0.7f, 0.6f, 0.6f), red, 1f)
        assertTrue(MakeupLook.luma(dark) < MakeupLook.luma(lit))
        assertTrue(lit[0] > lit[1] && lit[0] > lit[2])
        // A deep colour darkens.
        assertTrue(MakeupLook.luma(lit) < MakeupLook.luma(floatArrayOf(0.7f, 0.6f, 0.6f)))
        // amount 0 changes nothing.
        assertArrayEquals(floatArrayOf(0.7f, 0.6f, 0.6f), MakeupLook.tint(floatArrayOf(0.7f, 0.6f, 0.6f), red, 0f), 1e-6f)
    }

    @Test
    fun softLightWithMidGreyIsIdentityAndDarkDarkens() {
        val c = floatArrayOf(0.6f, 0.5f, 0.4f)
        assertArrayEquals(c, MakeupLook.softLight(c, floatArrayOf(0.5f, 0.5f, 0.5f), 1f), 1e-6f)
        val d = MakeupLook.softLight(c, floatArrayOf(0.3f, 0.2f, 0.15f), 1f)
        assertTrue(MakeupLook.luma(d) < MakeupLook.luma(c))
        val e = MakeupLook.softLight(c, floatArrayOf(1f, 0.95f, 0.9f), 1f)
        assertTrue(MakeupLook.luma(e) > MakeupLook.luma(c))
    }

    @Test
    fun overIsPremultiplied() {
        val r = MakeupLook.over(floatArrayOf(0.2f, 0.4f, 0.6f), floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f))
        assertArrayEquals(floatArrayOf(0.6f, 0.7f, 0.8f), r, 1e-6f)
    }

    @Test
    fun isActiveOnlyWithSomethingToDraw() {
        assertFalse(MakeupLook.isActive(EditState()))
        assertFalse(MakeupLook.isActive(EditState(face = FaceState(edits = listOf(FaceEdit(index = 0, smooth = 1f))))))
        assertTrue(MakeupLook.isActive(EditState(face = FaceState(edits = listOf(FaceEdit(makeup = Makeup(lips = MakeupItem(amount = 0.1f))))))))
        assertTrue(MakeupLook.isActive(EditState(makeup = MakeupState(listOf(MakeupStroke(points = listOf(0.1f, 0.1f)))))))
        assertFalse(MakeupLook.isActive(EditState(makeup = MakeupState(listOf(MakeupStroke(pen = "eraser", points = listOf(0.1f, 0.1f)))))))
        assertEquals(true, Makeup().isEmpty())
    }

    @Test
    fun maleFaceWithOnlyLipsDrawsNothing() {
        val lips = Makeup(lips = MakeupItem(amount = 0.8f))
        val female = EditState(face = FaceState("f", listOf(FaceEdit(makeup = lips))))
        val male = EditState(face = FaceState("f", listOf(FaceEdit(makeup = lips, male = true))))
        assertTrue(MakeupLook.isActive(female))
        assertFalse(MakeupLook.isActive(male))
        val face = SynthFaces.face()
        assertTrue(MakeupBake.bake(listOf(face), female.face.edits, emptyList(), 400, 400) != null)
        assertEquals(null, MakeupBake.bake(listOf(face), male.face.edits, emptyList(), 400, 400))
        // Brows stay for a man.
        val brows = listOf(FaceEdit(male = true, makeup = lips.copy(brows = MakeupItem(amount = 0.6f))))
        assertTrue(MakeupBake.bake(listOf(face), brows, emptyList(), 400, 400) != null)
    }
}
