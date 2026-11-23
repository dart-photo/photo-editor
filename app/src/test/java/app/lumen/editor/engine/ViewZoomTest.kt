package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewZoomTest {
    // 1000 × 1000 view, a 2:1 photo fitted: 1000 × 500 at top 250.
    private val fit = Geometry.Box(0f, 250f, 1000f, 500f)

    @Test fun noZoomKeepsTheFittedBox() {
        assertEquals(fit, ViewZoom.box(fit, 1000f, 1000f, ViewZoom.State()))
    }

    @Test fun pinchKeepsThePointUnderTheFingersStill() {
        // Zoom 2× around (750, 500): that photo point must stay at (750, 500).
        val z = ViewZoom.pinch(fit, 1000f, 1000f, ViewZoom.State(), 750f, 500f, 2f, 0f, 0f)
        assertEquals(2f, z.scale, 1e-4f)
        val b = ViewZoom.box(fit, 1000f, 1000f, z)
        // The photo point that was at x = 750 (u = 0.75) is still at 750.
        assertEquals(750f, b.left + 0.75f * b.width, 0.5f)
        assertEquals(500f, b.top + 0.5f * b.height, 0.5f)
    }

    @Test fun zoomIsClampedAndThePhotoKeepsCoveringTheView() {
        val big = ViewZoom.clamp(fit, 1000f, 1000f, ViewZoom.State(99f, 5000f, 0f))
        assertEquals(ViewZoom.MAX, big.scale, 1e-4f)
        val b = ViewZoom.box(fit, 1000f, 1000f, big)
        // Wider than the view: no empty band at either side.
        assertTrue(b.left <= 0.5f && b.left + b.width >= 999.5f)
        assertEquals(1f, ViewZoom.clamp(fit, 1000f, 1000f, ViewZoom.State(0.3f, 0f, 0f)).scale, 1e-4f)
        // While the photo is still shorter than the view, it stays centred on that axis.
        val tall = ViewZoom.box(fit, 1000f, 1000f, ViewZoom.clamp(fit, 1000f, 1000f, ViewZoom.State(1.5f, 0f, 400f)))
        assertEquals(500f, tall.top + tall.height / 2f, 0.5f)
    }

    @Test fun twoFingerDragPansWhenZoomed() {
        val z2 = ViewZoom.pinch(fit, 1000f, 1000f, ViewZoom.State(), 500f, 500f, 3f, 0f, 0f)
        val moved = ViewZoom.pinch(fit, 1000f, 1000f, z2, 500f, 500f, 1f, 120f, 0f)
        val a = ViewZoom.box(fit, 1000f, 1000f, z2)
        val b = ViewZoom.box(fit, 1000f, 1000f, moved)
        assertEquals(a.left + 120f, b.left, 0.5f)
    }

    @Test fun buttonsZoomAroundTheViewCentreAndResetFits() {
        val z = ViewZoom.step(fit, 1000f, 1000f, ViewZoom.State(), 2f)
        val b = ViewZoom.box(fit, 1000f, 1000f, z)
        assertEquals(500f, b.left + b.width / 2f, 0.5f)
        assertEquals(1f, ViewZoom.step(fit, 1000f, 1000f, z, 0.1f).scale, 1e-4f)
        assertTrue(ViewZoom.State().isIdentity)
    }

    @Test fun screenPointMapsBackToThePhoto() {
        val z = ViewZoom.pinch(fit, 1000f, 1000f, ViewZoom.State(), 300f, 400f, 2.5f, 30f, -20f)
        val b = ViewZoom.box(fit, 1000f, 1000f, z)
        // An overlay maps a touch with the zoomed box: u = (x - left) / width.
        val u = (300f + 30f - b.left) / b.width
        assertEquals(0.3f, u, 1e-3f)
    }
}
