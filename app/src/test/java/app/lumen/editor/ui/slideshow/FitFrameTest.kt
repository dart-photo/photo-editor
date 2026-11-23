package app.lumen.editor.ui.slideshow

import org.junit.Assert.assertEquals
import org.junit.Test

class FitFrameTest {
    @Test fun tallFrameFitsTheHeightOfAWideBox() {
        // 9:16 in a 360 × 300 box: limited by height, never taller than the box.
        val (w, h) = fitFrame(360f, 300f, 9f / 16f)
        assertEquals(300f, h, 1e-3f); assertEquals(168.75f, w, 1e-3f)
    }

    @Test fun wideFrameFitsTheWidth() {
        val (w, h) = fitFrame(360f, 300f, 16f / 9f)
        assertEquals(360f, w, 1e-3f); assertEquals(202.5f, h, 1e-3f)
    }

    @Test fun badRatioFallsBackToSquare() {
        assertEquals(300f to 300f, fitFrame(360f, 300f, Float.NaN))
    }
}
