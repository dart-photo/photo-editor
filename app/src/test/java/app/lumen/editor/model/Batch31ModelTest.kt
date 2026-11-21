package app.lumen.editor.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Batch31ModelTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test fun oldDraftDecodesWithDefaults() {
        val legacy = """{"body":{"slim":0.3},"removal":{"patches":[{"id":"a","left":0,"top":0,"right":1,"bottom":1}]}}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertNull(s.colorize.mapId)
        assertEquals(1f, s.colorize.strength)
        assertEquals(0f, s.body.legsStraight)
        assertEquals(0.3f, s.body.slim)
    }

    @Test fun newFieldsRoundTrip() {
        val s = EditState(colorize = ColorizeState("m1", 0.6f), body = BodyState(legsStraight = 0.7f))
        assertEquals(s, json.decodeFromString<EditState>(json.encodeToString(s)))
    }
}
