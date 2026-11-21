package app.lumen.editor.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class HairStyleModelTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun batch28HairDecodesWithoutStyle() {
        val s = json.decodeFromString<EditState>("""{"hair":{"maskId":"m1","amount":0.5}}""")
        assertEquals("none", s.hair.style)
        assertEquals(0.6f, s.hair.styleAmount)
        assertEquals(0f, s.hair.soften)
        val full = HairState(maskId = "m", style = "curls", styleAmount = 0.8f, soften = 0.4f)
        assertEquals(full, json.decodeFromString<HairState>(json.encodeToString(full)))
    }

    @Test fun batch28CloneStrokeDecodesWithoutGrowFields() {
        val s = json.decodeFromString<EditState>("""{"clone":{"strokes":[{"mode":"heal","width":0.02,"points":[0.1,0.2]}]}}""")
        val st = s.clone.strokes.single()
        assertEquals(0, st.seed)
        assertEquals(0L, st.color)
        assertEquals(0f, st.angle)
        val hair = CloneStroke(mode = "hair", seed = 7, color = 0xFF332211L, angle = 1.2f, points = listOf(0.5f, 0.5f))
        assertEquals(hair, json.decodeFromString<CloneStroke>(json.encodeToString(hair)))
    }

    @Test fun styleCatalog() {
        assertEquals(listOf("curls", "fluffy", "straight"), HairCatalog.STYLES)
    }
}
