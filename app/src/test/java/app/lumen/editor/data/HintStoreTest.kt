package app.lumen.editor.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HintStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun file() = File(tmp.root, "sub/hints.json")

    @Test fun freshStoreDismissesNothing() {
        assertFalse(HintStore(file()).isDismissed("compare"))
    }

    @Test fun dismissPersistsAcrossInstances() {
        HintStore(file()).dismiss("compare")
        val again = HintStore(file())
        assertTrue(again.isDismissed("compare"))
        assertFalse(again.isDismissed("curve-points"))
    }

    @Test fun corruptFileMeansNothingDismissedThenOverwritten() { // Review Focus 4
        val f = file().apply { parentFile!!.mkdirs(); writeText("\u0000{{not json") }
        val s = HintStore(f)
        assertFalse(s.isDismissed("compare"))
        s.dismiss("compare")
        assertTrue(HintStore(f).isDismissed("compare"))
    }

    @Test fun oddIdsRoundTrip() {
        val id = "a\"b\\c ✓ đèn"
        HintStore(file()).dismiss(id)
        assertTrue(HintStore(file()).isDismissed(id))
    }

    @Test fun dismissKeepsEarlierIds() {
        HintStore(file()).dismiss("a")
        HintStore(file()).dismiss("b")
        val s = HintStore(file())
        assertTrue(s.isDismissed("a")); assertTrue(s.isDismissed("b"))
    }
}
