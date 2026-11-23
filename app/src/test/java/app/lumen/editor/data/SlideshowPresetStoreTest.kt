package app.lumen.editor.data

import app.lumen.editor.engine.BeatStyle
import app.lumen.editor.engine.Transition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SlideshowPresetStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val look = SlideshowLook(Transition.KenBurns, 30f, BeatStyle.Glitch, 9 to 16)

    @Test fun saveListDelete() {
        val store = SlideshowPresetStore(tmp.newFolder())
        val p = store.save("Đi biển", look)
        assertEquals(listOf("Đi biển"), store.list().map { it.name })
        assertEquals(look, store.list().single().look)
        store.delete(p.id)
        assertTrue(store.list().isEmpty())
        // Ids never reach outside the folder.
        store.delete("../x")
    }

    @Test fun corruptFileIsSkipped() {
        val dir = tmp.newFolder()
        File(dir, "bad.json").writeText("{")
        assertTrue(SlideshowPresetStore(dir).list().isEmpty())
    }

    @Test fun exportThenImportRoundTripsAndRenamesDuplicates() {
        val a = SlideshowPresetStore(tmp.newFolder())
        val p = a.save("Nhảy", look)
        val text = a.exportJson(p)
        val b = SlideshowPresetStore(tmp.newFolder())
        assertEquals("Nhảy", b.peekName(text))
        val first = b.importJson(text).getOrThrow()
        assertEquals(look, first.look)
        assertEquals("Nhảy (2)", b.importJson(text).getOrThrow().name)
    }

    @Test fun importRejectsOtherFilesAndFallsBackOnUnknownValues() {
        val s = SlideshowPresetStore(tmp.newFolder())
        assertTrue(s.importJson("""{"lumenPreset":1,"name":"photo"}""").isFailure)
        assertTrue(s.importJson("""{"lumenSlideshowPreset":99,"name":"x"}""").isFailure)
        assertTrue(s.importJson("").isFailure)
        assertNull(s.peekName("""{"lumenPreset":1,"name":"photo"}"""))
        val odd = s.importJson("""{"lumenSlideshowPreset":1,"name":"odd","transition":"Spin","length":45,"beatStyle":"Wobble","ratio":"0:5"}""").getOrThrow()
        // 45 s is not offered: the nearest offered length (60 s, ties go to the longer) or 30 s.
        assertTrue(odd.look.length in SlideshowLook.LENGTHS)
        assertEquals(Transition.Fade, odd.look.transition); assertEquals(BeatStyle.Mix, odd.look.beatStyle); assertEquals(16 to 9, odd.look.ratio)
        // A 0.5.1 file carried seconds per photo and no length: the shortest video.
        val old = s.importJson("""{"lumenSlideshowPreset":1,"name":"old","transition":"Slide","seconds":2.5,"beatStyle":"Punch","ratio":"9:16"}""").getOrThrow()
        assertEquals(15f, old.look.length)
    }

    @Test fun builtinsAreUniqueAndInRange() {
        val ids = BuiltinSlideshowPresets.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.size >= 6)
        for (p in BuiltinSlideshowPresets.ALL) {
            assertTrue(p.id.startsWith(SlideshowPresetStore.BUILTIN_PREFIX))
            assertTrue(p.look.length in SlideshowLook.LENGTHS)
            assertTrue(p.look.ratio in SlideshowLook.RATIOS)
        }
    }
}
