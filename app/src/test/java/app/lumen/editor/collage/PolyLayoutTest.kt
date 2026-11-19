package app.lumen.editor.collage

import app.lumen.editor.model.CollageState
import app.lumen.editor.model.LayoutNode
import app.lumen.editor.model.PolyLayout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PolyLayoutTest {

    private val all = PolyLayouts.TEMPLATES.flatMap { (n, list) -> list.map { n to it } }

    private fun area(p: FloatArray): Float {
        var a = 0f
        val n = p.size / 2
        for (i in 0 until n) {
            val j = (i + 1) % n
            a += p[i * 2] * p[j * 2 + 1] - p[j * 2] * p[i * 2 + 1]
        }
        return abs(a) / 2f
    }

    @Test fun enoughTemplatesWithUniqueIds() {
        assertTrue(all.size >= 8)
        assertEquals(all.size, all.map { it.second.first }.toSet().size)
        assertTrue(PolyLayouts.TEMPLATES.keys.all { it in 2..5 })
    }

    @Test fun everyTemplateIsConsistentAndTilesTheCanvas() {
        for ((n, t) in all) {
            val (id, l) = t
            assertEquals(id, n, l.cells.size)
            assertEquals(id, 0, l.points.size % 2)
            val count = l.points.size / 2
            assertTrue(id, l.cells.all { c -> c.size >= 3 && c.all { it in 0 until count } })
            assertTrue(id, l.handles.all { h -> h.points.all { it in 0 until count } && h.axis in listOf("x", "y") && h.min < h.max })
            val areas = l.cells.indices.map { area(PolyLayouts.cellPolygon(l, it, 1f, 0f)) }
            assertTrue(id, areas.all { it >= 0f })
            assertEquals(id, 1f, areas.sum(), 0.01f)
        }
    }

    @Test fun containsHandlesTriangleAndQuad() {
        val tri = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f)
        assertTrue(PolyLayouts.contains(tri, 0.2f, 0.2f))
        assertFalse(PolyLayouts.contains(tri, 0.8f, 0.8f))
        val quad = floatArrayOf(0.2f, 0.2f, 0.8f, 0.1f, 0.9f, 0.9f, 0.1f, 0.7f)
        assertTrue(PolyLayouts.contains(quad, 0.5f, 0.5f))
        assertFalse(PolyLayouts.contains(quad, 0.05f, 0.05f))
        assertFalse(PolyLayouts.contains(quad, 0.95f, 0.5f))
    }

    @Test fun boundsOfPolygon() {
        val b = PolyLayouts.bounds(floatArrayOf(0.2f, 0.3f, 0.8f, 0.1f, 0.5f, 0.9f))
        assertEquals(listOf(0.2f, 0.1f, 0.8f, 0.9f), b.toList())
    }

    @Test fun spacingInsetsAndNeverGivesNaNEvenWhenCollapsed() {
        for ((_, t) in all) {
            val l = t.second
            for (aspect in listOf(1f, 0.5f, 2f)) for (spacing in listOf(0.05f, 0.2f, 0.5f, 5f)) {
                for (c in l.cells.indices) {
                    val p = PolyLayouts.cellPolygon(l, c, aspect, spacing)
                    assertTrue(t.first, p.all { it.isFinite() })
                    assertTrue(t.first, area(p) >= 0f)
                }
            }
            val shrunk = area(PolyLayouts.cellPolygon(l, 0, 1f, 0.05f))
            assertTrue(t.first, shrunk < area(PolyLayouts.cellPolygon(l, 0, 1f, 0f)))
        }
        // A thin cell with large spacing collapses to a repeated centroid.
        val thin = PolyLayout(listOf(0f, 0f, 1f, 0f, 1f, 0.05f, 0f, 0.05f), listOf(listOf(0, 1, 2, 3)))
        val p = PolyLayouts.cellPolygon(thin, 0, 1f, 0.2f)
        assertEquals(0f, area(p), 0f)
        assertTrue(p.all { it.isFinite() })
    }

    @Test fun dragClampsAndMovesOnlyItsPoints() {
        val l = PolyLayouts.TEMPLATES.getValue(3).first { it.first == "p3-slant-bands" }.second
        val h = l.handles.first()
        val moved = PolyLayouts.drag(l, 0, 5f)
        val ref = h.points.first()
        val axisOff = if (h.axis == "x") 0 else 1
        assertEquals(h.max, moved.points[ref * 2 + axisOff], 1e-5f)
        val low = PolyLayouts.drag(l, 0, -5f)
        assertEquals(h.min, low.points[ref * 2 + axisOff], 1e-5f)
        for (i in 0 until l.points.size / 2) if (i !in h.points) {
            assertEquals(l.points[i * 2], moved.points[i * 2], 0f)
            assertEquals(l.points[i * 2 + 1], moved.points[i * 2 + 1], 0f)
        }
        assertEquals(l, PolyLayouts.drag(l, 99, 0.5f))
        assertEquals(l, PolyLayouts.drag(l, 0, Float.NaN))
    }

    @Test fun draggedTemplatesStayValid() {
        for ((_, t) in all) {
            var l = t.second
            for (hi in l.handles.indices) for (v in listOf(-1f, 2f, 0.5f)) {
                l = PolyLayouts.drag(l, hi, v)
                for (c in l.cells.indices) {
                    val p = PolyLayouts.cellPolygon(l, c, 1f, 0.02f)
                    assertTrue(t.first, p.all { it.isFinite() } && area(p) >= 0f)
                }
            }
        }
    }

    @Test fun oldDraftsWithoutPolyStillLoad() {
        val json = Json { ignoreUnknownKeys = true }
        val text = """{"templateId":"n2-0","root":{"type":"split","axis":"Row","children":[{"type":"leaf","slot":0},{"type":"leaf","slot":1}]},"images":[{"source":"a"},{"source":"b"}]}"""
        val s = json.decodeFromString<CollageState>(text)
        assertNull(s.poly)
        assertTrue(s.root is LayoutNode.Split)
        val enc = Json { encodeDefaults = true }
        val withPoly = s.copy(poly = all.first().second.second)
        val back = enc.decodeFromString<CollageState>(enc.encodeToString(CollageState.serializer(), withPoly))
        assertEquals(withPoly.poly, back.poly)
    }
}
