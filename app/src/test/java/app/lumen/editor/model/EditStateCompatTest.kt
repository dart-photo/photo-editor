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

    @Test fun layersRoundTripKeepsConcreteTypes() {
        val s = EditState(layers = listOf(TextLayer(id = "t", text = "Xin chào"), ImageLayer(id = "i", source = "/x")))
        val back = json.decodeFromString<EditState>(json.encodeToString(s))
        assertEquals(s, back)
        assertTrue(back.layers[0] is TextLayer)
        assertTrue(back.layers[1] is ImageLayer)
    }
}
