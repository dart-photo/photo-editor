package app.lumen.editor.collage

import app.lumen.editor.model.PosterRect
import app.lumen.editor.model.PosterTemplate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PosterTemplatesTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val all = PosterTemplates.BUILT_IN

    private fun inside(r: PosterRect) = r.l >= 0f && r.t >= 0f && r.r <= 1f && r.b <= 1f && r.r > r.l && r.b > r.t

    @Test fun tenBuiltInsWithUniqueIds() {
        assertEquals(10, all.size)
        assertEquals(10, all.map { it.id }.toSet().size)
        all.forEach { assertTrue(it.id.startsWith("poster_")) }
    }

    @Test fun cellsAndTextsInsideCanvas() = all.forEach { t ->
        t.cells.forEach { assertTrue("${t.id} cell ${it.rect}", inside(it.rect)) }
        t.texts.forEach { assertTrue("${t.id} text ${it.rect}", inside(it.rect)) }
        (t.shapes + t.overShapes).forEach { assertTrue("${t.id} shape", it.rect.r > it.rect.l && it.rect.b >= it.rect.t) }
    }

    @Test fun everyTemplateHasAPhotoAndAText() = all.forEach { t ->
        assertTrue(t.id, t.cells.isNotEmpty())
        assertTrue(t.id, t.texts.isNotEmpty())
        assertTrue(t.id, t.aspectW > 0 && t.aspectH > 0)
        t.texts.forEach { assertTrue("${t.id} key", it.key.isNotBlank()) }
    }

    @Test fun masksAndKindsAreKnown() = all.forEach { t ->
        t.cells.forEach { assertTrue(it.mask in PosterTemplates.MASKS) }
        (t.shapes + t.overShapes).forEach { assertTrue(it.kind in PosterTemplates.SHAPES) }
    }

    @Test fun jsonRoundTrip() = all.forEach { t ->
        assertEquals(t, json.decodeFromString(PosterTemplate.serializer(), json.encodeToString(PosterTemplate.serializer(), t)))
    }

    @Test fun defaultsComeFromLabelsThenText() {
        val t = all.first()
        assertEquals(t.texts.map { "<${it.key}>" }, PosterTemplates.defaults(t) { "<$it>" })
        val saved = t.copy(texts = t.texts.map { it.copy(key = "", text = "typed") })
        assertEquals(t.texts.map { "typed" }, PosterTemplates.defaults(saved) { "<$it>" })
    }

    @Test fun textAtFindsTopmostBox() {
        val t = all.first { it.texts.size >= 2 }
        val r = t.texts[1].rect
        assertEquals(1, PosterTemplates.textAt(t, (r.l + r.r) / 2f, (r.t + r.b) / 2f))
        assertNull(PosterTemplates.textAt(t, -1f, -1f))
    }

    @Test fun styleMapsTextLook() {
        val text = all.first().texts.first()
        val s = PosterTemplates.style(text)
        assertEquals(text.color, s.color)
        assertEquals(text.size, s.maxSize, 0f)
        assertEquals(text.serif, s.serif)
    }

    @Test fun byIdFindsBuiltIns() {
        assertEquals("poster_travel", PosterTemplates.byId("poster_travel")?.id)
        assertNull(PosterTemplates.byId("nope"))
    }
}
