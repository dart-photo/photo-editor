package app.lumen.editor.ui.editor.tools

import app.lumen.editor.engine.ai.OcrMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextUiTest {
    private val lines = listOf(
        OcrMath.TextLine(0.1f, 0.1f, 0.5f, 0.2f, 0.04f),
        OcrMath.TextLine(0.2f, 0.15f, 0.3f, 0.18f, 0.01f),
        OcrMath.TextLine(0.1f, 0.6f, 0.9f, 0.7f, 0.04f),
    )

    @Test fun tapPicksTheLineUnderIt() {
        assertEquals(2, textLineAt(lines, 0.5f, 0.65f))
        assertNull(textLineAt(lines, 0.95f, 0.95f))
        assertNull(textLineAt(null, 0.5f, 0.65f))
    }

    @Test fun overlappingLinesPreferTheSmallest() {
        assertEquals(1, textLineAt(lines, 0.25f, 0.16f))
        assertEquals(0, textLineAt(lines, 0.45f, 0.12f))
    }
}
