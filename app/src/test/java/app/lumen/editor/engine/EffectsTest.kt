package app.lumen.editor.engine

import app.lumen.editor.model.EffectState
import org.junit.Assert.assertEquals
import org.junit.Test

class EffectsTest {
    // 7 art effects plus 5 playful ones for the camera (kaleidoscope, VHS, comic, colour pop, neon).
    @Test fun catalogueHasThirteenEffects() {
        assertEquals(13, Effects.all.size)
        assertEquals((0..12).toList(), Effects.all.map { it.code })
        assertEquals(listOf("kaleido", "vhs", "comic", "colorpop", "neon"), Effects.all.drop(8).map { it.id })
        assertEquals(Effects.all.size, Effects.all.map { it.id }.toSet().size)
        assertEquals("none", Effects.all.first().id)
    }

    @Test fun unknownIdFallsBackToNone() { // Review Focus 1
        assertEquals("none", Effects.byId("bogus").id)
        assertEquals("pixel", Effects.byId("pixel").id)
    }

    @Test fun clampRepairsStrangeValues() { // Review Focus 1
        assertEquals(EffectState("none", 1f, 1f), Effects.clamp(EffectState("bogus", Float.NaN, 9f)))
        assertEquals(EffectState("none", 0f, 0.5f), Effects.clamp(EffectState("none", -3f, Float.NaN)))
    }

    @Test fun clampKeepsValidValues() {
        val e = EffectState("halftone", 0.7f, 0.25f)
        assertEquals(e, Effects.clamp(e))
    }
}
