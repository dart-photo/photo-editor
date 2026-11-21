package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideshowTimingTest {
    @Test fun frameCountIsPhotosTimesSecondsTimesFps() {
        assertEquals(4 * 3 * 30, SlideshowTiming(4, 3f, Transition.Fade, 30).frameCount)
        assertEquals(2 * 2 * 10, SlideshowTiming(2, 2f, Transition.Slide, 10).frameCount)
    }

    @Test fun midHoldIsOneOpaqueLayer() {
        val t = SlideshowTiming(3, 3f, Transition.Fade, 30)
        val layers = t.layersAt(90 + 30)    // photo 1, one second in
        assertEquals(listOf(SlideLayer(1)), layers)
    }

    @Test fun fadeDrawsNextPhotoOverCurrent() {
        val t = SlideshowTiming(3, 3f, Transition.Fade, 30)
        val f = 90 - t.transitionFrames / 2    // middle of the fade from photo 0 to 1
        val layers = t.layersAt(f)
        assertEquals(listOf(0, 1), layers.map { it.index })
        assertEquals(1f, layers[0].alpha, 0f)
        assertEquals(0.5f, layers[1].alpha, 0.05f)
    }

    @Test fun slideMovesBothPhotosTogether() {
        val t = SlideshowTiming(2, 2f, Transition.Slide, 20)
        val start = 40 - t.transitionFrames
        var last = 0f
        for (f in start until 40) {
            val (a, b) = t.layersAt(f)
            assertEquals(1f, b.shiftX - a.shiftX, 1e-4f)    // the next photo is right behind the current one
            assertTrue(a.shiftX <= last)
            last = a.shiftX
            assertEquals(1f, a.alpha, 0f); assertEquals(1f, b.alpha, 0f)
        }
        assertTrue(last < -0.8f)
    }

    @Test fun kenBurnsZoomGrowsWithinPhoto() {
        val t = SlideshowTiming(2, 4f, Transition.KenBurns, 10)
        val scales = (0 until 20).map { f -> t.layersAt(f).first { it.index == 0 }.scale }
        for (k in 1 until scales.size) assertTrue(scales[k] >= scales[k - 1])
        assertEquals(1f, scales.first(), 0.02f)
        assertTrue(scales.last() <= SlideshowTiming.KEN_BURNS_ZOOM + 1e-4f)
        assertTrue(scales.last() > 1.05f)
    }

    @Test fun lastPhotoHasNoOutgoingTransition() {
        val t = SlideshowTiming(3, 2f, Transition.Fade, 10)
        assertEquals(listOf(SlideLayer(2)), t.layersAt(t.frameCount - 1))
        // Frames past the end clamp to the last photo.
        assertEquals(listOf(SlideLayer(2)), t.layersAt(t.frameCount + 5))
    }

    @Test fun holdFramesAreIdenticalWithoutKenBurns() {
        val t = SlideshowTiming(2, 3f, Transition.Fade, 10)
        assertEquals(t.layersAt(2), t.layersAt(10))
    }

    @Test fun transitionNeverLongerThanHalfAPhoto() {
        val t = SlideshowTiming(3, 1f, Transition.Fade, 10)
        assertTrue(t.transitionFrames <= 5)
        assertTrue(t.transitionFrames >= 1)
    }

    @Test fun singlePhotoShowsAlone() {
        val t = SlideshowTiming(1, 2f, Transition.Slide, 10)
        (0 until t.frameCount).forEach { assertEquals(1, t.layersAt(it).size) }
    }

    @Test fun videoSizeIsEven() {
        assertEquals(1280 to 720, SlideshowTiming.videoSize(1280, 16f / 9f))
        assertEquals(720 to 1280, SlideshowTiming.videoSize(1280, 9f / 16f))
        val (w, h) = SlideshowTiming.videoSize(1081, 1.7f)
        assertEquals(0, w % 2); assertEquals(0, h % 2)
        assertEquals(2 to 2, SlideshowTiming.videoSize(1, 1f))
    }

    @Test fun yuvOfWhiteAndBlack() {
        assertEquals(Triple(235, 128, 128), YuvConvert.rgbToYuv(0xFFFFFFFF.toInt()))
        assertEquals(Triple(16, 128, 128), YuvConvert.rgbToYuv(0xFF000000.toInt()))
        val (y, u, v) = YuvConvert.rgbToYuv(0xFFFF0000.toInt())
        assertEquals(82, y); assertTrue(u < 128); assertEquals(240, v)
    }

    @Test fun i420Layout() {
        val w = 4
        val h = 2
        val red = IntArray(w * h) { 0xFFFF0000.toInt() }
        val out = YuvConvert.toI420(red, w, h)
        assertEquals(w * h * 3 / 2, out.size)
        val (y, u, v) = YuvConvert.rgbToYuv(red[0])
        (0 until 8).forEach { assertEquals(y, out[it].toInt() and 255) }
        assertEquals(u, out[8].toInt() and 255); assertEquals(u, out[9].toInt() and 255)
        assertEquals(v, out[10].toInt() and 255); assertEquals(v, out[11].toInt() and 255)
    }
}
