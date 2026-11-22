package app.lumen.editor.engine

import app.lumen.editor.model.TextLayer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyLayoutsTest {
    private fun build(l: TypographyLayouts.Layout): List<TextLayer> {
        var n = 0
        return l.build(l.texts.map { "t${it}" }) { "id${n++}" }
    }

    @Test fun manyLayoutsWithUniqueIds() {
        assertTrue(TypographyLayouts.ALL.size >= 12)
        assertEquals(TypographyLayouts.ALL.size, TypographyLayouts.ALL.map { it.id }.toSet().size)
    }

    @Test fun everyLayoutStacksSeveralTextsInBundledFonts() {
        for (l in TypographyLayouts.ALL) {
            val layers = build(l)
            assertTrue(l.id, layers.size >= 2)
            assertEquals(l.id, l.texts.size, layers.size)
            assertEquals(l.id, layers.size, layers.map { it.id }.toSet().size)
            layers.forEach { t ->
                assertTrue("${l.id} ${t.font}", FontCatalog.byId(t.font) != null)
                assertTrue("${l.id} pos", t.cx in 0.1f..0.9f && t.cy in 0.1f..0.9f)
                assertTrue("${l.id} size", t.scale in 0.02f..0.5f)
                assertTrue("${l.id} spacing", t.letterSpacing in 0f..0.6f && t.lineSpacing in 0.8f..1.6f)
            }
            // A layout is a hierarchy: one text clearly larger than the smallest.
            assertTrue(l.id, layers.maxOf { it.scale } >= 1.8f * layers.minOf { it.scale })
            // Most layouts mix fonts; at least none is all system fonts.
            assertTrue(l.id, layers.any { FontCatalog.resolve(it.font).regular != null })
        }
    }

    @Test fun textsGoInOrderAndTheLayoutIsCentredOnTheGivenPoint() {
        val l = TypographyLayouts.ALL.first()
        var n = 0
        val layers = l.build(listOf("A", "B", "C").take(l.texts.size)) { "x${n++}" }
        assertEquals(listOf("A", "B", "C").take(l.texts.size), layers.map { it.text })
        val mid = (layers.minOf { it.cy } + layers.maxOf { it.cy }) / 2f
        assertEquals(0.5f, mid, 0.08f)
    }

    // Drafts saved before letter / line spacing existed load with the old look.
    @Test fun oldTextLayersLoadWithNeutralSpacing() {
        val json = Json { ignoreUnknownKeys = true }
        val t = json.decodeFromString(TextLayer.serializer(), """{"id":"a","text":"x"}""")
        assertEquals(0f, t.letterSpacing)
        assertEquals(1f, t.lineSpacing)
    }
}
