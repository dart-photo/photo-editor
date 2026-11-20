package app.lumen.editor.engine.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class FaceMathTest {
    /** A 478-point face whose points all sit in the box (l, t)-(r, b): two points hold the extremes, the rest the centre. */
    private fun raw(l: Float, t: Float, r: Float, b: Float): FloatArray {
        val p = FloatArray(Face.COUNT * 2)
        for (i in 0 until Face.COUNT) { p[i * 2] = (l + r) / 2; p[i * 2 + 1] = (t + b) / 2 }
        p[0] = l; p[1] = t
        p[2] = r; p[3] = b
        return p
    }

    @Test
    fun normalizeSortsLeftToRightAndFindsBounds() {
        val faces = FaceMath.normalize(listOf(raw(0.6f, 0.2f, 0.9f, 0.6f), raw(0.1f, 0.3f, 0.4f, 0.7f)), 1000, 1000)
        assertEquals(2, faces.size)
        assertEquals(0.1f, faces[0].left, 1e-6f)
        assertEquals(0.3f, faces[0].top, 1e-6f)
        assertEquals(0.4f, faces[0].right, 1e-6f)
        assertEquals(0.7f, faces[0].bottom, 1e-6f)
        assertEquals(0.6f, faces[1].left, 1e-6f)
        assertFalse(faces[0].tooSmall)
    }

    @Test
    fun tinyFaceIsTooSmall() {
        // 40 px wide on a 1000 px photo (Review Focus 1).
        val faces = FaceMath.normalize(listOf(raw(0.5f, 0.5f, 0.54f, 0.6f)), 1000, 1000)
        assertTrue(faces[0].tooSmall)
        // The short side counts, not the long one: tall and thin is still too small.
        assertTrue(FaceMath.normalize(listOf(raw(0.5f, 0.2f, 0.54f, 0.9f)), 1000, 1000)[0].tooSmall)
    }

    @Test
    fun normalizeEmptyAndDegenerateInput() {
        assertTrue(FaceMath.normalize(emptyList(), 100, 100).isEmpty())
        // A short array (not 478 points) is dropped rather than crashing.
        assertTrue(FaceMath.normalize(listOf(FloatArray(10)), 100, 100).isEmpty())
    }

    @Test
    fun fillPolygonSquare() {
        val w = 20
        val h = 10
        val mask = FloatArray(w * h)
        FaceMath.fillPolygon(mask, w, h, floatArrayOf(0.25f, 0.75f, 0.75f, 0.25f), floatArrayOf(0.25f, 0.25f, 0.75f, 0.75f), 1f)
        assertEquals(w * h, mask.size)
        assertEquals(1f, mask[5 * w + 10], 0f)
        assertEquals(0f, mask[0], 0f)
        assertEquals(0f, mask[9 * w + 19], 0f)
        // x 5..15 -> 10 columns; y 2.5..7.5 -> rows 2..6 (pixel centres, top edge in, bottom edge out).
        assertEquals(10 * 5, mask.count { it > 0f })
    }

    @Test
    fun fillPolygonKeepsExistingMaximum() {
        val w = 10
        val mask = FloatArray(w * w) { 0.3f }
        FaceMath.fillPolygon(mask, w, w, floatArrayOf(0f, 1f, 1f, 0f), floatArrayOf(0f, 0f, 1f, 1f), 0.1f)
        assertTrue(mask.all { it == 0.3f })
        FaceMath.fillPolygon(mask, w, w, floatArrayOf(0f, 1f, 1f, 0f), floatArrayOf(0f, 0f, 1f, 1f), 0.8f)
        assertTrue(mask.all { it == 0.8f })
    }

    @Test
    fun fillPolygonHandlesOutOfRangeAndTinyPolygons() {
        val mask = FloatArray(16)
        FaceMath.fillPolygon(mask, 4, 4, floatArrayOf(-1f, 2f, 2f, -1f), floatArrayOf(-1f, -1f, 2f, 2f), 1f)
        assertTrue(mask.all { it == 1f })
        val empty = FloatArray(16)
        FaceMath.fillPolygon(empty, 4, 4, floatArrayOf(0.5f, 0.5f), floatArrayOf(0.5f, 0.6f), 1f)
        assertTrue(empty.all { it == 0f })
    }

    @Test
    fun indexListsAreValid() {
        for (list in listOf(FaceMath.OVAL, FaceMath.EYE_L, FaceMath.EYE_R, FaceMath.BROW_L, FaceMath.BROW_R, FaceMath.LIPS_OUTER, FaceMath.LIPS_INNER)) {
            assertTrue(list.all { it in 0 until Face.COUNT })
            assertEquals(list.size, list.toSet().size)
        }
        assertEquals(36, FaceMath.OVAL.size)
        assertEquals(16, FaceMath.EYE_L.size)
        assertEquals(20, FaceMath.LIPS_OUTER.size)
    }

    private fun boxFace(l: Float, t: Float, r: Float, b: Float) = FloatArray(Face.COUNT * 2) { k ->
        val i = k / 2
        // Spread the points over the box so its bounds are exactly (l, t, r, b).
        if (k % 2 == 0) l + (r - l) * (i % 2) else t + (b - t) * ((i / 2) % 2)
    }

    @Test
    fun tilesCoverTheImageWithOverlap() {
        val tiles = FaceMath.tiles(1000, 600)
        assertEquals(4 + 9, tiles.size)
        for (t in tiles) { assertTrue(t[0] >= 0 && t[1] >= 0 && t[0] + t[2] <= 1000 && t[1] + t[3] <= 600) }
        // The 2×2 crops are 1.5× the half size, so neighbours overlap.
        assertEquals(750, tiles[0][2]); assertEquals(250, tiles[1][0])
    }

    @Test
    fun fromTileMapsToImageUvAndDropsFacesCutByTheCrop() {
        val tile = intArrayOf(500, 0, 500, 500)
        val mapped = FaceMath.fromTile(boxFace(0.2f, 0.2f, 0.4f, 0.4f), tile, 1000, 1000)!!
        assertEquals(0.6f, mapped.filterIndexed { k, _ -> k % 2 == 0 }.min(), 1e-4f)
        assertEquals(0.1f, mapped.filterIndexed { k, _ -> k % 2 == 1 }.min(), 1e-4f)
        // Touches the crop's left edge, which is inside the image: cut off, dropped.
        assertNull(FaceMath.fromTile(boxFace(0.0f, 0.2f, 0.3f, 0.4f), tile, 1000, 1000))
        // Touches the crop's top edge, which is the image edge: kept.
        assertTrue(FaceMath.fromTile(boxFace(0.2f, 0.0f, 0.4f, 0.3f), tile, 1000, 1000) != null)
    }

    @Test
    fun dedupeKeepsTheFirstOfOverlappingFaces() {
        val a = boxFace(0.1f, 0.1f, 0.3f, 0.3f)
        val sameAsA = boxFace(0.11f, 0.12f, 0.31f, 0.3f)
        val other = boxFace(0.6f, 0.1f, 0.8f, 0.3f)
        val out = FaceMath.dedupe(listOf(a, sameAsA, other))
        assertEquals(2, out.size)
        assertTrue(out[0] === a && out[1] === other)
    }
}
