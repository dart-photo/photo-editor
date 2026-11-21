package app.lumen.editor.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdPhotoSpecTest {
    @Test
    fun threeByFourAt300DpiIs354By472() {
        val s = IdPhotoSpecs.byId("vn_3x4")!!
        assertEquals(354, s.widthPx)
        assertEquals(472, s.heightPx)
        assertEquals(300, s.dpi)
    }

    @Test
    fun usTwoByTwoInchIs600Square() {
        val s = IdPhotoSpecs.byId("us_2x2")!!
        assertEquals(600, s.widthPx)
        assertEquals(600, s.heightPx)
    }

    @Test
    fun tableHasTheSpecRows() {
        val ids = IdPhotoSpecs.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (id in listOf("vn_2x3", "vn_3x4", "vn_4x6", "vn_passport", "us_2x2", "schengen")) assertTrue(id, id in ids)
        assertEquals(IdPhotoSpecs.WHITE, IdPhotoSpecs.byId("vn_passport")!!.background)
    }

    @Test
    fun everySpecLeavesRoomForCrownAndChin() {
        // Eyes sit roughly half way down the head, so the crown is above and the chin below the eye line.
        for (s in IdPhotoSpecs.ALL) {
            assertTrue(s.id, s.headMin < s.headMax)
            assertTrue(s.id, s.headTarget in s.headMin..s.headMax)
            val crown = s.eyeLine - s.headTarget * 0.5f
            assertTrue(s.id, crown > 0f)
            assertTrue(s.id, crown + s.headTarget < 1f)
        }
    }

    @Test
    fun customClampsSizeAndRejectsNaN() {
        val big = IdPhotoSpecs.custom(500f, 2f)
        assertEquals(IdPhotoSpecs.MAX_MM, big.widthMm, 0f)
        assertEquals(IdPhotoSpecs.MIN_MM, big.heightMm, 0f)
        assertEquals(IdPhotoSpecs.CUSTOM, big.id)
        val nan = IdPhotoSpecs.custom(Float.NaN, Float.NaN)
        assertEquals(30f, nan.widthMm, 0f)
        assertEquals(40f, nan.heightMm, 0f)
    }

    @Test
    fun unknownIdIsNull() {
        assertNull(IdPhotoSpecs.byId("nope"))
    }
}
