package app.lumen.editor.collage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemeTextTest {
    // Monospace stand-in for Paint.measureText: each character is 0.6 × size wide.
    private val measure: (String, Float) -> Float = { s, size -> s.length * size * 0.6f }
    private fun at(size: Float): (String) -> Float = { measure(it, size) }

    @Test fun wrapBreaksAtSpaces() {
        // 10 px per char at size 16.67; 60 px fits 6 chars.
        assertEquals(listOf("ăn cơm", "chưa"), MemeText.wrap("ăn cơm chưa", 60f, { it.length * 10f }))
    }

    @Test fun wrapKeepsNewlines() {
        assertEquals(listOf("một", "", "hai"), MemeText.wrap("một\n\nhai", 1000f, at(10f)))
    }

    @Test fun longWordIsBrokenToFitWidth() {
        val lines = MemeText.wrap("Siêuuuuuuuuuuuuuu", 50f, { it.length * 10f })
        assertTrue(lines.size > 1)
        assertTrue(lines.all { it.length * 10f <= 50f })
        assertEquals("Siêuuuuuuuuuuuuuu", lines.joinToString(""))
    }

    @Test fun fitUsesMaxSizeWhenTextIsShort() {
        val f = MemeText.fit("Ừ", 1000f, 300f, maxSize = 80f, minSize = 8f, lineHeight = 1.2f, measure = measure)
        assertEquals(80f, f.size, 0.01f)
        assertEquals(listOf("Ừ"), f.lines)
    }

    @Test fun fitShrinksUntilTextFitsBox() {
        val text = "Khi bạn nói sẽ ngủ sớm nhưng vẫn lướt điện thoại đến ba giờ sáng"
        val f = MemeText.fit(text, 400f, 120f, maxSize = 100f, minSize = 4f, lineHeight = 1.2f, measure = measure)
        assertTrue(f.size < 100f)
        assertTrue(f.lines.size * f.size * 1.2f <= 120f + 0.01f)
        assertTrue(f.lines.all { measure(it, f.size) <= 400f + 0.01f })
        assertEquals(text, f.lines.joinToString(" "))
    }

    @Test fun fitScalesWithBox() {
        // Preview and export differ only in canvas scale, so the fitted size must scale with it.
        val text = "trước và sau khi tập thể dục"
        val small = MemeText.fit(text, 300f, 90f, 60f, 2f, 1.2f, measure)
        val big = MemeText.fit(text, 3000f, 900f, 600f, 20f, 1.2f, measure)
        assertEquals(small.size * 10f, big.size, big.size * 0.02f)
        assertEquals(small.lines, big.lines)
    }

    @Test fun emptyTextHasNoLines() {
        assertTrue(MemeText.fit("  ", 100f, 100f, 50f, 5f, 1.2f, measure).lines.isEmpty())
        assertTrue(MemeText.wrap("", 100f, at(10f)).isEmpty())
    }
}
