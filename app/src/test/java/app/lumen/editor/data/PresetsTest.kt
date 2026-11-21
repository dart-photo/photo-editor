package app.lumen.editor.data

import app.lumen.editor.model.Adjustments
import app.lumen.editor.model.CropState
import app.lumen.editor.model.EditState
import app.lumen.editor.model.EffectState
import app.lumen.editor.model.FaceEdit
import app.lumen.editor.model.FaceState
import app.lumen.editor.model.FilterState
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.model.MakeupMole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PresetsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val twoFaces = FaceState(dataId = "faces1", edits = listOf(FaceEdit(index = 0), FaceEdit(index = 1)))
    private val beauty = FaceEdit(index = 1, smooth = 0.5f, eyeSize = 0.2f, makeup = Makeup(lips = MakeupItem(amount = 0.6f), moles = listOf(MakeupMole(x = 0.1f, y = 0.2f))))

    @Test fun faceTemplateIsTheFirstEditedFaceWithoutMoles() {
        val t = Presets.faceTemplate(EditState(face = FaceState("f", listOf(FaceEdit(index = 0), beauty))))
        assertNotNull(t)
        assertEquals(0, t!!.index)
        assertEquals(0.5f, t.smooth)
        assertEquals(0.6f, t.makeup.lips.amount)
        assertTrue(t.makeup.moles.isEmpty())
        assertNull(Presets.faceTemplate(EditState(face = twoFaces)))
    }

    @Test fun applyGivesTheFaceTemplateToEveryDetectedFace() {
        val p = Preset("x", "x", Adjustments(exposure = 0.3f), app.lumen.editor.model.CurvesState(), app.lumen.editor.model.HslState(),
            app.lumen.editor.model.SplitTone(), FilterState("film", 0.7f), EffectState("duotone"), beauty.copy(index = 0))
        val out = Presets.apply(p, EditState(crop = CropState(quarterTurns = 1), face = twoFaces))
        assertEquals(0.3f, out.adjust.exposure)
        assertEquals("film", out.filter.id)
        assertEquals("duotone", out.effect.id)
        assertEquals(1, out.crop.quarterTurns)
        assertEquals(listOf(0, 1), out.face.edits.map { it.index })
        assertTrue(out.face.edits.all { it.smooth == 0.5f && it.eyeSize == 0.2f })
    }

    @Test fun faceTemplateNeedsDetectedFacesAndColourOnlyPresetLeavesFacesAlone() {
        val withFace = BuiltinPresets.byId("builtin:natural_portrait")!!
        val noFaces = Presets.apply(withFace, EditState())
        assertNull(noFaces.face.dataId)
        assertTrue(noFaces.face.edits.isEmpty())

        val edited = EditState(face = FaceState("f", listOf(beauty.copy(index = 0))))
        val mono = BuiltinPresets.byId("builtin:mono")!!
        assertNull(mono.face)
        assertEquals(edited.face, Presets.apply(mono, edited).face)
    }

    @Test fun builtinPresetsHaveUniqueIdsAndKnownFilters() {
        val ids = BuiltinPresets.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.startsWith(Presets.BUILTIN_PREFIX) })
        val looks = setOf("none", "warm", "cool", "film", "vivid", "matte", "vintage", "mono", "noir")
        assertTrue(BuiltinPresets.ALL.all { it.filter.id in looks })
    }

    private fun solid(argb: Int, n: Int = 64 * 64) = IntArray(n) { argb }

    @Test fun suggestionFollowsThePhoto() {
        fun pick(argb: Int, faces: Boolean) = Presets.suggest(Presets.stats(solid(argb), 64, 64), faces).id.removePrefix(Presets.BUILTIN_PREFIX)
        assertEquals("natural_portrait", pick(0xFFB0A090.toInt(), true))
        assertEquals("bright_skin", pick(0xFF302820.toInt(), true))
        assertEquals("night", pick(0xFF101018.toInt(), false))
        assertEquals("landscape", pick(0xFF3C9A3C.toInt(), false))
        assertEquals("clear", pick(0xFF909090.toInt(), false))
    }

    @Test fun autoPresetIsTheSuggestionTunedToThePhoto() {
        val px = solid(0xFF202020.toInt())
        val p = Presets.auto(px, 64, 64, hasFaces = false)
        assertEquals(Presets.AUTO_ID, p.id)
        assertEquals("cool", p.filter.id) // night
        assertTrue(p.adjust.exposure > BuiltinPresets.byId("builtin:night")!!.adjust.exposure) // dark photo is brightened further
    }

    @Test fun shareFileRoundTripKeepsEffectAndFace() {
        val a = PresetStore(tmp.newFolder())
        val src = EditState(adjust = Adjustments(contrast = 0.2f), effect = EffectState("halftone", 0.5f), face = FaceState("f", listOf(beauty)))
        val p = a.save("Đẹp", src)
        assertNotNull(p.face)
        val text = a.exportJson(p)
        val b = PresetStore(tmp.newFolder())
        assertEquals("Đẹp", b.peekName(text))
        val back = b.importJson(text).getOrThrow()
        assertEquals("halftone", back.effect.id)
        assertEquals(0.5f, back.face!!.smooth)
        assertTrue(back.face!!.makeup.moles.isEmpty())
        assertNull(b.peekName("{\"hello\":1}"))
        assertNull(b.peekName("not json"))
    }

    @Test fun oldPresetFilesWithoutEffectOrFaceStillLoad() {
        val dir = tmp.newFolder()
        java.io.File(dir, "old-1.json").writeText(
            """{"id":"old-1","name":"Cũ","adjust":{"exposure":0.1},"curves":{},"hsl":{},"splitTone":{},"filter":{"id":"warm"}}""",
        )
        val p = PresetStore(dir).list().single()
        assertEquals("warm", p.filter.id)
        assertEquals("none", p.effect.id)
        assertNull(p.face)
    }
}
