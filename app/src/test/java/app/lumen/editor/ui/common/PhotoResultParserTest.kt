package app.lumen.editor.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoResultParserTest {
    private val jpeg: (String) -> String? = { "image/jpeg" }

    @Test
    fun singleImageAccepted() {
        val r = PhotoResultParser.parse("a", emptyList(), 1, jpeg)
        assertEquals(listOf("a"), r.accepted)
        assertFalse(r.tooMany)
        assertEquals(0, r.skipped)
    }

    @Test
    fun cancelGivesEmpty() {
        val r = PhotoResultParser.parse<String>(null, emptyList(), 9, jpeg)
        assertTrue(r.accepted.isEmpty())
        assertFalse(r.tooMany)
    }

    @Test
    fun clipCappedAtMaxAndFlagsTooMany() {
        val r = PhotoResultParser.parse(null, listOf("a", "b", "c", "d", "e"), 3, jpeg)
        assertEquals(listOf("a", "b", "c"), r.accepted)
        assertTrue(r.tooMany)
    }

    @Test
    fun exactlyMaxIsNotTooMany() {
        val r = PhotoResultParser.parse(null, listOf("a", "b", "c"), 3, jpeg)
        assertEquals(3, r.accepted.size)
        assertFalse(r.tooMany)
    }

    @Test
    fun nonImagesSkippedAndCounted() {
        val mime = mapOf("a" to "image/png", "v" to "video/mp4", "p" to "application/pdf", "b" to "image/heic")
        val r = PhotoResultParser.parse(null, listOf("a", "v", "p", "b"), 9) { mime[it] }
        assertEquals(listOf("a", "b"), r.accepted)
        assertEquals(2, r.skipped)
        assertFalse(r.tooMany)
    }

    @Test
    fun skippedItemsDoNotCountTowardsMax() {
        val mime = mapOf("v" to "video/mp4")
        val r = PhotoResultParser.parse(null, listOf("v", "a", "b"), 2) { mime[it] ?: "image/jpeg" }
        assertEquals(listOf("a", "b"), r.accepted)
        assertFalse(r.tooMany)
    }

    @Test
    fun unknownMimeKept() {
        val r = PhotoResultParser.parse("a", emptyList(), 1) { null }
        assertEquals(listOf("a"), r.accepted)
        assertEquals(0, r.skipped)
    }

    @Test
    fun singleAlsoInClipNotDuplicated() {
        val r = PhotoResultParser.parse("a", listOf("a", "b"), 9, jpeg)
        assertEquals(listOf("a", "b"), r.accepted)
    }

    @Test
    fun singleNotInClipAdded() {
        val r = PhotoResultParser.parse("z", listOf("a", "b"), 9, jpeg)
        assertEquals(listOf("z", "a", "b"), r.accepted)
    }

    @Test
    fun duplicateClipItemsCollapsed() {
        val r = PhotoResultParser.parse(null, listOf("a", "a", "b"), 2, jpeg)
        assertEquals(listOf("a", "b"), r.accepted)
        assertFalse(r.tooMany)
    }

    @Test
    fun mimeIsCaseInsensitive() {
        val r = PhotoResultParser.parse("a", emptyList(), 1) { "IMAGE/JPEG" }
        assertEquals(listOf("a"), r.accepted)
    }
}
