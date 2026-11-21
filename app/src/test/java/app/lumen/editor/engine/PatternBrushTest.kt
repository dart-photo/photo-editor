package app.lumen.editor.engine

import app.lumen.editor.model.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PatternBrushTest {
    // Horizontal line across a square output: 0.1 → 0.9 at y = 0.5, i.e. 0.8 short-side units long.
    private val line = Stroke(brush = "pattern", width = 0.01f, spacing = 1f, jitter = 0.5f, seed = 7, points = listOf(0.1f, 0.5f, 0.9f, 0.5f))

    @Test fun stampsAreSpacedBySpacingTimesSize() {
        val st = PatternBrush.stamps(line, 1000f, 1000f)
        val size = 0.01f * PatternBrush.STAMP_SCALE
        // 0.8 / 0.04 = 20 gaps -> 21 stamps, first on the first point.
        assertEquals(21, st.size)
        assertEquals(0.1f, st.first().x, 1e-6f)
        for (i in 1 until st.size) assertEquals(size, st[i].x - st[i - 1].x, 1e-4f)
        assertTrue(st.all { it.y == 0.5f })
    }

    @Test fun spacingStretchesTheGap() {
        assertEquals(11, PatternBrush.stamps(line.copy(spacing = 2f), 1000f, 1000f).size)
    }

    @Test fun sameSeedRedrawsIdentically() {
        val a = PatternBrush.stamps(line, 1000f, 1000f)
        val b = PatternBrush.stamps(line.copy(), 1000f, 1000f)
        assertEquals(a, b)
        val c = PatternBrush.stamps(line.copy(seed = 8), 1000f, 1000f)
        assertNotEquals(a.map { it.rotation }, c.map { it.rotation })
        // Positions do not depend on the seed.
        assertEquals(a.map { it.x }, c.map { it.x })
    }

    @Test fun jitterBoundsTheRotation() {
        assertTrue(PatternBrush.stamps(line.copy(jitter = 0f), 1000f, 1000f).all { it.rotation == 0f })
        val st = PatternBrush.stamps(line.copy(jitter = 0.25f), 1000f, 1000f)
        assertTrue(st.all { it.rotation in -45f..45f })
        assertTrue(st.any { it.rotation != 0f })
    }

    @Test fun sizeVariesSlightlyAroundTheStampSize() {
        val st = PatternBrush.stamps(line, 1000f, 1000f)
        val size = 0.01f * PatternBrush.STAMP_SCALE
        assertTrue(st.all { it.size in size * 0.85f..size * 1.15f })
    }

    @Test fun stampsDoNotDependOnOutputSize() {
        val diag = line.copy(points = listOf(0.1f, 0.1f, 0.5f, 0.7f, 0.9f, 0.2f))
        val small = PatternBrush.stamps(diag, 400f, 300f)
        val big = PatternBrush.stamps(diag, 4000f, 3000f)
        assertEquals(small.size, big.size)
        for (i in small.indices) {
            assertEquals(small[i].x, big[i].x, 1e-5f)
            assertEquals(small[i].y, big[i].y, 1e-5f)
            assertEquals(small[i].rotation, big[i].rotation)
        }
    }

    @Test fun distanceIsMeasuredInShortSideUnitsOnWideOutputs() {
        // On a 2:1 output a horizontal 0.5 of the width is 1.0 short-side units.
        val st = PatternBrush.stamps(line.copy(points = listOf(0.25f, 0.5f, 0.75f, 0.5f)), 2000f, 1000f)
        assertEquals(26, st.size)
        val first = st[0]
        val second = st[1]
        assertEquals(0.04f, hypot((second.x - first.x) * 2f, second.y - first.y), 1e-4f)
    }

    @Test fun singlePointGivesOneStamp() {
        assertEquals(1, PatternBrush.stamps(line.copy(points = listOf(0.3f, 0.3f)), 100f, 100f).size)
        assertEquals(0, PatternBrush.stamps(line.copy(points = emptyList()), 100f, 100f).size)
    }

    @Test fun stampCountIsCapped() {
        val zigzag = (0 until 400).flatMap { listOf(if (it % 2 == 0) 0f else 1f, it / 400f) }
        val st = PatternBrush.stamps(line.copy(width = 0.002f, spacing = 0.6f, points = zigzag), 1000f, 1000f)
        assertEquals(PatternBrush.MAX_STAMPS, st.size)
    }

    @Test fun badValuesFallBack() {
        assertEquals("heart", PatternBrush.nameOrHeart("unknown"))
        assertEquals("ribbon", PatternBrush.nameOrHeart("ribbon"))
        assertEquals(0.6f, PatternBrush.clampSpacing(0.1f))
        assertEquals(1.4f, PatternBrush.clampSpacing(Float.NaN))
        assertEquals(1f, PatternBrush.clampJitter(5f))
        assertEquals(0.5f, PatternBrush.clampJitter(Float.NaN))
    }

    @Test fun everyPatternHasAnOutlineInsideTheUnitBox() {
        for (p in PatternBrush.PATTERNS) {
            val o = PatternBrush.outline(p)
            assertTrue(p, o.size >= 8 && o.size % 2 == 0)
            assertTrue(p, o.all { it in -0.5f..0.5f })
        }
        assertEquals(6, PatternBrush.PATTERNS.size)
    }

    @Test fun randomNumbersAreInRangeAndRepeatable() {
        val a = PatternBrush.Rng(123)
        val b = PatternBrush.Rng(123)
        repeat(1000) {
            val v = a.next()
            assertTrue(v >= 0f && v < 1f)
            assertEquals(v, b.next())
        }
    }
}
