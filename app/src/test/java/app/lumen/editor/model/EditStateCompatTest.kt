package app.lumen.editor.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditStateCompatTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test fun legacyDraftWithoutNewFieldsDecodes() {
        val legacy = """{"crop":{"left":0.1,"top":0.0,"right":1.0,"bottom":1.0,"quarterTurns":1,"flipH":true,"straighten":5.0,"aspect":null},"adjust":{"exposure":0.5},"filter":{"id":"film","intensity":0.7}}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertEquals(0.5f, s.adjust.exposure)
        assertEquals("film", s.filter.id)
        assertEquals(1, s.crop.quarterTurns)
        assertFalse(s.selective.active)
        assertTrue(s.localPoints.isEmpty())
        assertTrue(s.layers.isEmpty())
    }

    @Test fun batch23FaceEditWithoutBatch24FieldsDecodesNeutral() {
        val legacy = """{"face":{"dataId":"f1","edits":[{"index":0,"smooth":0.4,"slim":0.2}]}}"""
        val e = json.decodeFromString<EditState>(legacy).face.edits.single()
        assertEquals(0.4f, e.smooth)
        assertEquals(FaceEdit(index = 0, smooth = 0.4f, slim = 0.2f), e)
        assertFalse(e.male)
        assertEquals(0f, e.symmetry + e.eyeBags + e.doubleChin + e.plump)
        val full = FaceEdit(eyeBags = 0.3f, tearTrough = 0.2f, neckLines = 0.1f, plump = 0.4f, lift = 0.5f, cheeks = 0.6f, foreheadFill = 0.7f, doubleChin = 0.8f, symmetry = 0.9f, male = true)
        assertEquals(full, json.decodeFromString<FaceEdit>(json.encodeToString(full)))
    }

    @Test fun layersRoundTripKeepsConcreteTypes() {
        val s = EditState(layers = listOf(TextLayer(id = "t", text = "Xin chào"), ImageLayer(id = "i", source = "/x")))
        val back = json.decodeFromString<EditState>(json.encodeToString(s))
        assertEquals(s, back)
        assertTrue(back.layers[0] is TextLayer)
        assertTrue(back.layers[1] is ImageLayer)
    }
}
