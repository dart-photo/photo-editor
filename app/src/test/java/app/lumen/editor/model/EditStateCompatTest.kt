package app.lumen.editor.model

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditStateCompatTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test fun legacyDraftWithoutNewFieldsDecodes() {
        val legacy = """{"crop":{"left":0.1,"top":0.0,"right":1.0,"bottom":1.0,"quarterTurns":1,"flipH":true,"straighten":5.0,"aspect":null},"adjust":{"exposure":0.5},"filter":{"id":"film","intensity":0.7}}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertEquals(0.5f, s.adjust.exposure)
        assertEquals("film", s.filter.id)
        assertEquals(1, s.crop.quarterTurns)
        assertFalse(s.selective.active)
        assertTrue(s.localPoints.isEmpty())
        assertTrue(s.layers.isEmpty())
    }

    @Test fun batch23FaceEditWithoutBatch24FieldsDecodesNeutral() {
        val legacy = """{"face":{"dataId":"f1","edits":[{"index":0,"smooth":0.4,"slim":0.2}]}}"""
        val e = json.decodeFromString<EditState>(legacy).face.edits.single()
        assertEquals(0.4f, e.smooth)
        assertEquals(FaceEdit(index = 0, smooth = 0.4f, slim = 0.2f), e)
        assertFalse(e.male)
        assertEquals(0f, e.symmetry + e.eyeBags + e.doubleChin + e.plump)
        val full = FaceEdit(eyeBags = 0.3f, tearTrough = 0.2f, neckLines = 0.1f, plump = 0.4f, lift = 0.5f, cheeks = 0.6f, foreheadFill = 0.7f, doubleChin = 0.8f, symmetry = 0.9f, male = true)
        assertEquals(full, json.decodeFromString<FaceEdit>(json.encodeToString(full)))
    }

    @Test fun batch24DraftWithoutBatch25FieldsDecodesNeutral() {
        val legacy = """{"adjust":{"shadows":0.2},"filter":{"id":"warm","intensity":0.5}}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertEquals(0f, s.adjust.localTone)
        assertEquals(0, s.adjust.denoise)
        assertEquals(null, s.filter.match)
        assertEquals(FlashState(), s.flash)
        assertEquals(null, s.flash.personId)
        assertEquals(0.6f, s.flash.flash)
        assertEquals(-0.2f, s.flash.ambient)
        val full = EditState(
            adjust = Adjustments(localTone = 0.7f, denoise = 2),
            filter = FilterState(match = ColorMatch(List(6) { it * 0.1f }, List(6) { 1f - it * 0.1f }, 0.8f)),
            flash = FlashState(personId = "p", depthId = "d", flash = 0.3f, ambient = 0.4f),
        )
        assertEquals(full, json.decodeFromString<EditState>(json.encodeToString(full)))
        assertEquals(0.7f, full.adjust[AdjustKey.LocalTone])
        assertEquals(0.2f, Adjustments().with(AdjustKey.LocalTone, 0.2f).localTone)
    }

    @Test fun layersRoundTripKeepsConcreteTypes() {
        val s = EditState(layers = listOf(TextLayer(id = "t", text = "Xin chào"), ImageLayer(id = "i", source = "/x")))
        val back = json.decodeFromString<EditState>(json.encodeToString(s))
        assertEquals(s, back)
        assertTrue(back.layers[0] is TextLayer)
        assertTrue(back.layers[1] is ImageLayer)
    }

    @Test fun batch25LayersWithoutBatch26FieldsDecodeNeutral() {
        val legacy = """{"layers":[{"type":"text","id":"t","text":"a"},{"type":"image","id":"i","source":"/x"},{"type":"shape","id":"s"}]}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertFalse(s.layers.any { it.behindSubject })
        val img = s.layers[1] as ImageLayer
        assertEquals(0f, img.outlineWidth)
        assertEquals(0xFFFFFFFF, img.outlineColor)
        val full = EditState(
            layers = listOf(
                TextLayer(id = "t", text = "a", behindSubject = true),
                ImageLayer(id = "i", source = "/x", outlineWidth = 0.05f, outlineColor = 0xFF000000, behindSubject = true),
                ShapeLayer(id = "s", behindSubject = true),
            ),
        )
        assertEquals(full, json.decodeFromString<EditState>(json.encodeToString(full)))
    }

    @Test fun batch26DraftWithoutBatch27FieldsDecodesNeutral() {
        val legacy = """{"frame":{"active":true,"padding":0.1},"layers":[{"type":"text","id":"t","text":"a"},""" +
            """{"type":"paint","id":"p","strokes":[{"brush":"neon","points":[0.1,0.2]}]}]}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertEquals("none", s.frame.style)
        val t = s.layers[0] as TextLayer
        assertEquals("none", t.bubble)
        assertEquals(0f, t.arc)
        assertEquals(0f, t.glow)
        val st = (s.layers[1] as PaintLayer).strokes.single()
        assertEquals("heart", st.pattern)
        assertEquals(0, st.seed)
        val full = EditState(
            frame = FrameState(active = true, style = "film"),
            layers = listOf(
                TextLayer(id = "t", text = "a", bubble = "cloud", bubbleColor = 0xFFFFE0E0, bubbleStroke = 0, tailX = 1f, tailY = -2f, arc = -0.4f, glow = 0.6f, glowColor = 0xFF00FFFF),
                PaintLayer(id = "p", strokes = listOf(Stroke(brush = "pattern", pattern = "star", spacing = 2f, jitter = 0.3f, seed = 42, points = listOf(0.1f, 0.2f)))),
                MagnifierLayer(id = "m", sx = 0.2f, sy = 0.3f, zoom = 3f, borderColor = 0xFF000000, connector = false, cx = 0.7f, cy = 0.6f, scale = 0.2f),
            ),
        )
        val back = json.decodeFromString<EditState>(json.encodeToString(full))
        assertEquals(full, back)
        assertTrue(back.layers[2] is MagnifierLayer)
    }
}
