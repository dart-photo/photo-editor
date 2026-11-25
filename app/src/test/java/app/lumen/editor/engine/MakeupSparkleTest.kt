package app.lumen.editor.engine

import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupItem
import app.lumen.editor.ui.editor.tools.MAKEUP_LOOKS
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Trend finishes: chunky multi-colour glitter (kim tuyến) and pink pearl (nhũ hồng). */
class MakeupSparkleTest {
    private fun alpha(layer: ByteArray, i: Int) = layer[i * 4 + 3].toInt() and 255

    @Test fun glitterLightsColouredFlakesOnlyInsideTheMask() {
        val c = MakeupCanvas(0f, 0f, 1f, 1f, 80, 80, 1f)
        val m = c.mask()
        for (y in 0 until 80) for (x in 0 until 40) m[y * 80 + x] = 1f
        c.glitter(m, 6f, 1f, 7)
        val lit = (0 until c.n).filter { alpha(c.over, it) > 40 }
        assertTrue("some flakes", lit.size > 40)
        assertTrue("nothing right of the mask", lit.all { it % 80 < 40 })
        // Several flake colours, not one.
        val hues = lit.map { i -> Triple(c.over[i * 4].toInt() and 255, c.over[i * 4 + 1].toInt() and 255, c.over[i * 4 + 2].toInt() and 255) }
            .map { (r, g, b) -> if (r > g + 20 && r > b) 'r' else if (b > r + 10 && b > g) 'b' else if (r > b + 30 && g > b + 30) 'y' else 'w' }.toSet()
        assertTrue("colours $hues", hues.size >= 2)
    }

    @Test fun glitterIsDeterministic() {
        fun bake(): ByteArray {
            val c = MakeupCanvas(0f, 0f, 1f, 1f, 40, 40, 1f)
            c.glitter(c.mask().also { it.fill(1f) }, 5f, 0.8f, 3)
            return c.over
        }
        assertArrayEquals(bake(), bake())
    }

    @Test fun pearlSheenVariesAcrossTheMaskAndStaysInIt() {
        val c = MakeupCanvas(0f, 0f, 1f, 1f, 60, 60, 1f)
        val m = c.mask()
        for (y in 0 until 30) for (x in 0 until 60) m[y * 60 + x] = 1f
        c.pearl(m, 0xFFFFC8DCL, 1f, 5)
        val inside = (0 until 30 * 60).map { alpha(c.light, it) }
        assertTrue(inside.max() > 0)
        assertTrue("sheen is not flat", inside.max() - inside.min() > 30)
        assertTrue((30 * 60 until c.n).all { alpha(c.light, it) == 0 && alpha(c.over, it) == 0 })
    }

    @Test fun catalogOffersTheNewFinishes() {
        for (f in listOf("glitter", "pearl")) {
            assertTrue(f in MakeupCatalog.LIP_FINISHES)
            assertTrue(f in MakeupCatalog.SHADOW_FINISHES)
            assertTrue(f in MakeupCatalog.HIGHLIGHT_FINISHES)
            assertTrue(f in MakeupCatalog.AEGYO_FINISHES)
        }
    }

    @Test fun glitterLipsAndUnderEyeGlitterPaintSparkles() {
        val face = SynthFaces.face()
        fun overCount(m: Makeup): Int {
            val b = MakeupBake.box(listOf(face), emptyList(), 1000, 1000)!!
            val c = MakeupCanvas(b[0], b[1], b[2], b[3], 400, 400, 1f)
            MakeupFace.paint(c, face, FaceFrame(face, 1f), m)
            MakeupEyes.paint(c, face, FaceFrame(face, 1f), m)
            return (0 until c.n).count { alpha(c.over, it) > 40 }
        }
        val plain = overCount(Makeup(lips = MakeupItem(finish = "matte", amount = 1f)))
        assertEquals(0, plain)
        assertTrue(overCount(Makeup(lips = MakeupItem(finish = "glitter", amount = 1f))) > 10)
        assertTrue(overCount(Makeup(aegyo = MakeupItem(finish = "glitter", amount = 1f))) > 10)
        assertTrue(overCount(Makeup(highlight = MakeupItem(finish = "glitter", amount = 1f))) > 10)
    }

    @Test fun trendLooksExistAndUseTheFinishes() {
        val ids = MAKEUP_LOOKS.map { it.id }
        for (id in listOf("pink_pearl", "glitter", "douyin")) assertTrue(id in ids)
        val glitter = MAKEUP_LOOKS.first { it.id == "glitter" }
        val m = glitter.javaClass.getDeclaredField("makeup").apply { isAccessible = true }.get(glitter) as Makeup
        assertTrue(m.items().any { it.finish == "glitter" })
    }
}
