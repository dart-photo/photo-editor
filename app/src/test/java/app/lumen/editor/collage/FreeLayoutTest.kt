package app.lumen.editor.collage

import app.lumen.editor.model.CellImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeLayoutTest {
    private fun imgs(n: Int) = List(n) { CellImage("s$it") }

    @Test fun arrangeStaysInsideAndIsDeterministic() {
        for (n in 2..9) {
            val a = FreeLayout.arrange(imgs(n), 1f)
            assertTrue(a.all { it.cx in 0f..1f && it.cy in 0f..1f })
            assertTrue(a.all { it.size in 0.1f..1.5f })
            assertEquals(n, a.map { it.cx to it.cy }.distinct().size)
            assertEquals(a, FreeLayout.arrange(imgs(n), 1f))
        }
    }

    @Test fun clampHandlesNanAndRange() {
        val c = FreeLayout.clamp(CellImage("s", cx = 5f, cy = Float.NaN, size = 0f))
        assertEquals(1f, c.cx, 0f)
        assertEquals(0.5f, c.cy, 0f)
        assertEquals(0.1f, c.size, 0f)
    }

    @Test fun hitTestReturnsTopmostAndNullOnEmpty() {
        val list = listOf(CellImage("a", cx = 0.5f, cy = 0.5f, size = 0.5f), CellImage("b", cx = 0.55f, cy = 0.5f, size = 0.5f))
        assertEquals(1, FreeLayout.hitTest(list, listOf(1f, 1f), 0.5f, 0.5f, 1f))
        assertEquals(0, FreeLayout.hitTest(list, listOf(1f, 1f), 0.27f, 0.5f, 1f))
        assertNull(FreeLayout.hitTest(list, listOf(1f, 1f), 0.95f, 0.95f, 1f))
    }

    @Test fun hitTestRespectsRotation() {
        // A wide photo (aspect 2) turned 90 degrees stands tall: reachable above the centre, not beside it.
        val list = listOf(CellImage("a", cx = 0.5f, cy = 0.5f, size = 0.6f, rotation = 90f))
        assertEquals(0, FreeLayout.hitTest(list, listOf(2f), 0.5f, 0.75f, 1f))
        assertNull(FreeLayout.hitTest(list, listOf(2f), 0.8f, 0.5f, 1f))
    }

    @Test fun bringToFrontMovesToEndKeepingOrder() {
        val r = FreeLayout.bringToFront(imgs(4), 1)
        assertEquals(listOf("s0", "s2", "s3", "s1"), r.map { it.source })
    }

    // Free collage "Nổi lên / Chìm xuống": one step at a time; the moved photo's new index is returned for the selection.
    @Test fun raiseAndLowerSwapWithTheNeighbour() {
        val (up, upAt) = FreeLayout.raise(imgs(4), 1)
        assertEquals(listOf("s0", "s2", "s1", "s3"), up.map { it.source }); assertEquals(2, upAt)
        val (down, downAt) = FreeLayout.lower(imgs(4), 1)
        assertEquals(listOf("s1", "s0", "s2", "s3"), down.map { it.source }); assertEquals(0, downAt)
        // Already on top / at the bottom: unchanged.
        assertEquals(imgs(4) to 3, FreeLayout.raise(imgs(4), 3))
        assertEquals(imgs(4) to 0, FreeLayout.lower(imgs(4), 0))
    }
}
