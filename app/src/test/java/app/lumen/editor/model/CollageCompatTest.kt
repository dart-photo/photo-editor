package app.lumen.editor.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollageCompatTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun legacyCollageWithoutMemeFieldsDecodes() {
        val legacy = """{"templateId":"g2","root":{"type":"leaf","slot":0},"images":[{"source":"/a.jpg"}],"mode":"Free"}"""
        val s = json.decodeFromString(CollageState.serializer(), legacy)
        assertEquals(CollageMode.Free, s.mode)
        assertEquals("meme_classic", s.memeTemplate)
        assertTrue(s.memeCaptions.isEmpty())
        assertEquals(false, s.shotTrim)
        assertTrue(s.shotCrops.isEmpty())
        assertEquals(null, s.poster)
        assertTrue(s.posterCaptions.isEmpty())
    }

    @Test fun posterRoundTrip() {
        val s = CollageState(
            templateId = "g1", root = LayoutNode.Leaf(0), images = listOf(CellImage("/a.jpg")), mode = CollageMode.Poster,
            poster = app.lumen.editor.collage.PosterTemplates.BUILT_IN[3], posterCaptions = listOf(MemeCaption("Xin chào", color = 0xFF112233)),
        )
        assertEquals(s, json.decodeFromString(CollageState.serializer(), json.encodeToString(CollageState.serializer(), s)))
    }

    @Test fun shotCropsRoundTrip() {
        val s = CollageState(
            templateId = "g1", root = LayoutNode.Leaf(0), images = listOf(CellImage("/a.jpg"), CellImage("/b.jpg")),
            mode = CollageMode.StitchVertical, shotTrim = true, shotCrops = listOf(ShotCrop(0f, 0.9f), ShotCrop(0.3f, 1f)),
        )
        assertEquals(s, json.decodeFromString(CollageState.serializer(), json.encodeToString(CollageState.serializer(), s)))
    }

    @Test fun memeFieldsRoundTrip() {
        val s = CollageState(
            templateId = "g1", root = LayoutNode.Leaf(0), images = listOf(CellImage("/a.jpg")), mode = CollageMode.Meme,
            memeTemplate = "meme_four",
            memeCaptions = listOf(MemeCaption("Khi thứ Hai đến", scale = 0.8f, color = 0xFFFFEB3B, outline = false), MemeCaption("Ừ")),
        )
        val back = json.decodeFromString(CollageState.serializer(), json.encodeToString(CollageState.serializer(), s))
        assertEquals(s, back)
        assertEquals(null, back.memeCaptions[1].color)
    }
}
