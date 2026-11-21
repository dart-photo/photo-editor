package app.lumen.editor.collage

import app.lumen.editor.model.MemeCaption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemeLayoutTest {
    private val aspects = listOf(1f, 4f / 5f, 9f / 16f, 16f / 9f, 3f / 2f)
    private fun overlaps(a: MemeRect, b: MemeRect) = a.left < b.right - 1e-4f && b.left < a.right - 1e-4f && a.top < b.bottom - 1e-4f && b.top < a.bottom - 1e-4f
    private fun inside(inner: MemeRect, outer: MemeRect) =
        inner.left >= outer.left - 1e-4f && inner.top >= outer.top - 1e-4f && inner.right <= outer.right + 1e-4f && inner.bottom <= outer.bottom + 1e-4f

    @Test fun fourteenTemplates() {
        assertEquals(14, MemeLayouts.IDS.size)
        assertEquals(MemeLayouts.IDS.size, MemeLayouts.IDS.toSet().size)
    }

    @Test fun allRectsInsideCanvas() {
        val canvas = MemeRect(0f, 0f, 1f, 1f)
        for (id in MemeLayouts.IDS) for (a in aspects) {
            val l = MemeLayouts.compute(id, a)
            (l.photos + l.boxes.map { it.rect } + l.shapes.map { it.rect }).forEach { r ->
                assertTrue("$id $a $r", inside(r, canvas))
                assertTrue("$id $a $r", r.width > 0f && r.height > 0f)
            }
        }
    }

    @Test fun cellAndCaptionCounts() {
        val expected = mapOf(
            "meme_classic" to (1 to 2), "meme_caption" to (1 to 1), "meme_poster" to (1 to 2), "meme_choice" to (2 to 2),
            "meme_compare" to (2 to 2), "meme_four" to (4 to 4), "meme_buttons" to (1 to 2),
            "meme_levels" to (4 to 4), "meme_labels" to (1 to 3), "meme_post" to (1 to 3), "meme_vs" to (2 to 3),
            "meme_strip" to (3 to 3), "meme_nobody" to (1 to 2), "meme_chart" to (9 to 9),
        )
        assertEquals(expected.keys, MemeLayouts.IDS.toSet())
        for ((id, counts) in expected) {
            val l = MemeLayouts.compute(id, 1f)
            assertEquals(id, counts.first, l.photos.size)
            assertEquals(id, counts.second, l.boxes.size)
        }
    }

    @Test fun classicCaptionsSitOnThePhoto() {
        val l = MemeLayouts.compute("meme_classic", 4f / 5f)
        val (top, bottom) = l.boxes
        assertTrue(inside(top.rect, l.photos[0]) && inside(bottom.rect, l.photos[0]))
        assertTrue(top.rect.bottom < 0.5f && bottom.rect.top > 0.5f)
        assertTrue(top.style.outline && top.style.uppercase && top.style.bold)
        assertEquals(0xFFFFFFFF, top.style.color)
    }

    @Test fun bandCaptionSitsAbovePhoto() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_caption", a)
            val box = l.boxes[0]
            assertTrue(box.rect.bottom <= l.photos[0].top)
            assertFalse(box.style.outline || box.style.uppercase)
            assertEquals(MemeAlign.Left, box.style.align)
            assertEquals(0xFF000000, box.style.color)
        }
    }

    @Test fun posterBorderIsEvenInPixels() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_poster", a)
            val photo = l.photos[0]
            val frame = l.shapes.single { it.stroke != 0L }.rect
            val w = 1000f * a
            val h = 1000f
            assertEquals((photo.left - frame.left) * w, (photo.top - frame.top) * h, 0.5f)
            assertEquals((frame.right - photo.right) * w, (frame.bottom - photo.bottom) * h, 0.5f)
            assertEquals(0xFF000000, l.background)
            assertTrue(l.boxes.all { it.rect.top >= frame.bottom })
            assertTrue(l.boxes[0].style.maxSize > l.boxes[1].style.maxSize)
        }
    }

    @Test fun choiceRowsPairPhotoWithCaption() {
        val l = MemeLayouts.compute("meme_choice", 1f)
        for (row in 0..1) {
            val p = l.photos[row]
            val b = l.boxes[row].rect
            assertTrue(p.right <= b.left)
            assertTrue(b.centerY > p.top && b.centerY < p.bottom)
        }
    }

    @Test fun compareIsSideBySideWhenLandscapeAndStackedWhenPortrait() {
        val wide = MemeLayouts.compute("meme_compare", 16f / 9f).photos
        assertTrue(wide[0].right <= wide[1].left)
        val square = MemeLayouts.compute("meme_compare", 1f).photos
        assertTrue(square[0].right <= square[1].left)
        val tall = MemeLayouts.compute("meme_compare", 4f / 5f)
        assertTrue(tall.photos[0].bottom <= tall.photos[1].top)
        tall.boxes.forEachIndexed { i, b -> assertTrue(inside(b.rect, tall.photos[i])) }
    }

    @Test fun fourCellsDoNotOverlapAndEachHasItsCaption() {
        val l = MemeLayouts.compute("meme_four", 9f / 16f)
        for (i in 0 until 4) for (j in i + 1 until 4) assertFalse(overlaps(l.photos[i], l.photos[j]))
        l.boxes.forEachIndexed { i, b -> assertTrue(inside(b.rect, l.photos[i])); assertTrue(b.rect.centerY > l.photos[i].centerY) }
    }

    @Test fun buttonsSitInBandAbovePhoto() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_buttons", a)
            val photo = l.photos[0]
            assertTrue(l.boxes[0].rect.right <= l.boxes[1].rect.left)
            l.boxes.forEach { b ->
                assertTrue(b.rect.bottom <= photo.top)
                // Each caption sits on a button shape.
                assertTrue(l.shapes.any { s -> s.corner > 0f && inside(b.rect, s.rect) })
            }
        }
    }

    @Test fun levelsPairEachCaptionWithThePhotoOnItsRight() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_levels", a)
            for (i in 0 until 4) {
                val p = l.photos[i]
                val b = l.boxes[i].rect
                assertTrue("$a $i", b.right <= p.left)
                assertTrue("$a $i", b.centerY > p.top && b.centerY < p.bottom)
                if (i > 0) assertTrue(l.photos[i - 1].bottom <= p.top)
            }
        }
    }

    @Test fun labelsFloatOnThePhotoWithoutOverlapping() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_labels", a)
            l.boxes.forEach { assertTrue(inside(it.rect, l.photos[0])); assertTrue(it.style.outline) }
            for (i in 0 until 3) for (j in i + 1 until 3) assertFalse("$a", overlaps(l.boxes[i].rect, l.boxes[j].rect))
        }
    }

    @Test fun postHasRoundAvatarHeaderAndTextAbovePhoto() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_post", a)
            val photo = l.photos[0]
            val avatar = l.shapes.single()
            assertEquals(avatar.rect.width * a, avatar.rect.height, 1e-3f)
            assertTrue(avatar.corner > 0f)
            val (name, handle, body) = l.boxes
            assertTrue(name.rect.left >= avatar.rect.right && handle.rect.left >= avatar.rect.right)
            assertTrue(name.style.bold && name.style.maxSize > handle.style.maxSize)
            assertTrue(body.rect.top >= avatar.rect.bottom && body.rect.bottom <= photo.top)
            assertEquals(0xFFFFFFFF, l.background)
        }
    }

    @Test fun versusBadgeSitsBetweenThePhotosWithNamesBelow() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_vs", a)
            val (left, right) = l.photos
            assertTrue(left.right <= right.left)
            val badge = l.shapes.single { it.corner > 0f }.rect
            assertEquals(0.5f, badge.centerX, 1e-4f)
            assertTrue(badge.centerY > left.top && badge.centerY < left.bottom)
            assertTrue(inside(l.boxes[2].rect, badge))
            // The badge overlaps both photos, so it must be drawn over them (shapes are drawn under photos by default).
            assertTrue(l.shapes.single { it.corner > 0f }.onTop)
            assertTrue(overlaps(badge, left) && overlaps(badge, right))
            assertTrue(l.boxes[0].rect.top >= left.bottom && l.boxes[1].rect.top >= right.bottom)
        }
    }

    @Test fun stripPanelsEachHaveACaptionBarAbove() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_strip", a)
            for (i in 0 until 3) for (j in i + 1 until 3) assertFalse(overlaps(l.photos[i], l.photos[j]))
            l.boxes.forEachIndexed { i, b ->
                val p = l.photos[i]
                assertTrue("$a $i", b.rect.bottom <= p.top)
                assertTrue("$a $i", b.rect.centerX > p.left && b.rect.centerX < p.right)
            }
            // Wide canvases read left to right, tall ones top to bottom.
            if (a >= 1f) assertTrue(l.photos[0].right <= l.photos[1].left) else assertTrue(l.photos[0].bottom <= l.photos[1].top)
        }
    }

    @Test fun nobodyLinesAreLeftAlignedAbovePhoto() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_nobody", a)
            val (first, second) = l.boxes
            assertTrue(first.rect.bottom <= second.rect.top && second.rect.bottom <= l.photos[0].top)
            assertEquals(MemeAlign.Left, first.style.align)
            assertFalse(first.style.uppercase)
        }
    }

    @Test fun chartIsAThreeByThreeGridWithACaptionPerCell() {
        for (a in aspects) {
            val l = MemeLayouts.compute("meme_chart", a)
            for (i in 0 until 9) for (j in i + 1 until 9) assertFalse(overlaps(l.photos[i], l.photos[j]))
            l.boxes.forEachIndexed { i, b -> assertTrue(inside(b.rect, l.photos[i])); assertTrue(b.rect.centerY > l.photos[i].centerY) }
            assertTrue(l.photos[0].right <= l.photos[1].left && l.photos[0].bottom <= l.photos[3].top)
        }
    }

    @Test fun everyTemplateHasADefaultCaptionPerBox() {
        val defaults = app.lumen.editor.ui.collage.CollageViewModel.MEME_DEFAULTS
        assertEquals(MemeLayouts.IDS.toSet(), defaults.keys)
        for (id in MemeLayouts.IDS) assertEquals(id, MemeLayouts.compute(id, 1f).boxes.size, defaults.getValue(id).size)
    }

    @Test fun cellsWrapOverPhotos() {
        assertEquals(listOf(0, 0, 0, 0), (0 until 4).map { MemeLayouts.slotFor(it, 1) })
        assertEquals(listOf(0, 1, 0, 1), (0 until 4).map { MemeLayouts.slotFor(it, 2) })
        assertEquals(listOf(0, 1, 2, 3), (0 until 4).map { MemeLayouts.slotFor(it, 9) })
        assertEquals(-1, MemeLayouts.slotFor(0, 0))
    }

    @Test fun captionsArePaddedWithDefaults() {
        val out = MemeLayouts.captionsFor(listOf(MemeCaption("Của tôi")), listOf("TRÊN", "DƯỚI", "THỪA"))
        assertEquals(listOf("Của tôi", "DƯỚI", "THỪA"), out.map { it.text })
        // Extra saved captions beyond the template's boxes are dropped.
        assertEquals(1, MemeLayouts.captionsFor(listOf(MemeCaption("a"), MemeCaption("b")), listOf("x")).size)
    }

    @Test fun overridesWinOverStyle() {
        val style = MemeLayouts.compute("meme_classic", 1f).boxes[0].style
        val plain = MemeLayouts.resolve(MemeCaption("x"), style)
        assertEquals(style.color, plain.color); assertEquals(style.outline, plain.outline); assertEquals(style.maxSize, plain.maxSize, 1e-6f)
        val custom = MemeLayouts.resolve(MemeCaption("x", scale = 0.5f, color = 0xFFFFEB3B, outline = false), style)
        assertEquals(0xFFFFEB3B, custom.color); assertFalse(custom.outline); assertEquals(style.maxSize * 0.5f, custom.maxSize, 1e-6f)
        // Scale is clamped so a corrupt draft cannot ask for a giant or invisible font.
        assertEquals(style.maxSize * 1.6f, MemeLayouts.resolve(MemeCaption("x", scale = 99f), style).maxSize, 1e-6f)
    }

    @Test fun displayTextFollowsUppercaseStyle() {
        val classic = MemeLayouts.compute("meme_classic", 1f).boxes[0].style
        val band = MemeLayouts.compute("meme_caption", 1f).boxes[0].style
        assertEquals("ĐI HỌC ĐÚNG GIỜ", MemeLayouts.displayText("đi học đúng giờ", classic))
        assertEquals("đi học đúng giờ", MemeLayouts.displayText("đi học đúng giờ", band))
    }

    @Test fun hitTestPrefersCaptionsOverPhotos() {
        val l = MemeLayouts.compute("meme_classic", 1f)
        val top = l.boxes[0].rect
        assertEquals(0, MemeLayouts.boxAt(l, top.centerX, top.centerY))
        assertNull(MemeLayouts.boxAt(l, 0.5f, 0.5f))
        assertEquals(0, MemeLayouts.photoAt(l, 0.5f, 0.5f))
        assertNull(MemeLayouts.photoAt(MemeLayouts.compute("meme_caption", 1f), 0.5f, 0.01f))
    }

    @Test fun unknownIdFallsBackToClassic() {
        assertEquals(MemeLayouts.compute("meme_classic", 1f), MemeLayouts.compute("nope", 1f))
    }
}
