package app.lumen.editor.camera

import app.lumen.editor.engine.ai.Face
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FaceStickersTest {
    /** Landmarks of an upright face centred at ([cx], [cy]) uv, [w] uv wide, turned by [deg]; only the anchors matter. */
    private fun face(cx: Float = 0.5f, cy: Float = 0.5f, w: Float = 0.4f, deg: Float = 0f): FloatArray {
        val pts = FloatArray(Face.COUNT * 2) { if (it % 2 == 0) cx else cy }
        val r = Math.toRadians(deg.toDouble())
        fun set(i: Int, x: Float, y: Float) {
            // x, y in face widths around the centre, then turned.
            pts[i * 2] = cx + w * (x * cos(r).toFloat() - y * sin(r).toFloat())
            pts[i * 2 + 1] = cy + w * (x * sin(r).toFloat() + y * cos(r).toFloat())
        }
        set(234, -0.5f, 0f); set(454, 0.5f, 0f)
        set(33, -0.3f, -0.1f); set(263, 0.3f, -0.1f)
        set(10, 0f, -0.55f); set(1, 0f, 0.05f); set(13, 0f, 0.25f); set(14, 0f, 0.29f); set(152, 0f, 0.6f)
        set(50, -0.28f, 0.12f); set(280, 0.28f, 0.12f)
        return pts
    }

    private val json = """
        {"version": 1, "stickers": [
          {"id": "cat", "name": {"vi": "Mèo", "en": "Cat"}, "thumb": "cat_thumb.png",
           "parts": [{"file": "cat_ears.png", "anchor": "forehead", "width": 1.2, "dy": -0.25},
                     {"file": "cat_nose.png", "anchor": "nose", "width": 0.3}]},
          {"id": "blush", "name": {"vi": "Má hồng"}, "thumb": "blush.png",
           "parts": [{"file": "blush.png", "anchor": "cheek_left", "width": 0.25}, {"file": "blush.png", "anchor": "cheek_right", "width": 0.25}]}
        ]}
    """.trimIndent()

    @Test fun manifestParsesAndNamesFollowTheLanguage() {
        val m = FaceStickers.parse(json)!!
        assertEquals(listOf("cat", "blush"), m.stickers.map { it.id })
        assertEquals("Mèo", m.stickers[0].displayName("vi"))
        assertEquals("Cat", m.stickers[0].displayName("en"))
        // Missing language falls back to Vietnamese, then the id.
        assertEquals("Má hồng", m.stickers[1].displayName("en"))
        assertEquals(setOf("cat_ears.png", "cat_nose.png", "blush.png", "cat_thumb.png"), m.files())
        assertNull(FaceStickers.parse("not json"))
        // Unknown anchors are dropped rather than drawn in a wrong place.
        assertEquals(0, FaceStickers.parse("""{"stickers":[{"id":"x","name":{},"thumb":"t.png","parts":[{"file":"a.png","anchor":"elbow","width":1}]}]}""")!!.stickers[0].parts.size)
    }

    @Test fun partSitsOnItsAnchorScaledByFaceWidth() {
        val pts = face(w = 0.4f)
        val nose = FaceStickers.place(StickerPart("n.png", "nose", 0.3f), pts, 1000, 1000)
        assertEquals(0.5f, nose.cx, 1e-3f)
        assertEquals(0.5f + 0.4f * 0.05f, nose.cy, 1e-3f)
        // Width = 0.3 face widths = 0.12 of the photo width.
        assertEquals(0.12f, nose.width, 1e-3f)
        assertEquals(0f, nose.rotation, 1e-2f)
        // dy is in face widths, upward for negative values.
        val ears = FaceStickers.place(StickerPart("e.png", "forehead", 1.2f, dy = -0.25f), pts, 1000, 1000)
        assertEquals(0.5f + 0.4f * (-0.55f - 0.25f), ears.cy, 1e-3f)
    }

    @Test fun stickersTurnWithTheHead() {
        val pts = face(deg = 20f)
        val ears = FaceStickers.place(StickerPart("e.png", "forehead", 1.2f, dy = -0.25f), pts, 1000, 1000)
        assertEquals(20f, ears.rotation, 0.1f)
        // The offset turns too: the ears go up along the face's own axis, so to the right of the centre line.
        assertTrue(ears.cx > 0.5f)
    }

    @Test fun nonSquarePhotosUsePixels() {
        // On a 2:1 photo uv x is squashed; the face here is 0.2 uv wide = 400 px, as tall as 0.4 uv = 400 px.
        val pts = face(w = 0.4f).also { p -> for (i in p.indices step 2) p[i] = 0.5f + (p[i] - 0.5f) * 0.5f }
        val nose = FaceStickers.place(StickerPart("n.png", "nose", 0.3f), pts, 2000, 1000)
        assertEquals(0.3f * 400f / 2000f, nose.width, 1e-3f)
        assertEquals(0f, nose.rotation, 1e-2f)
    }

    @Test fun cheeksAndEyesAndMouthAnchors() {
        val pts = face()
        val l = FaceStickers.place(StickerPart("b.png", "cheek_left", 0.25f), pts, 1000, 1000)
        val r = FaceStickers.place(StickerPart("b.png", "cheek_right", 0.25f), pts, 1000, 1000)
        assertTrue(l.cx < 0.5f && r.cx > 0.5f)
        val eyes = FaceStickers.place(StickerPart("g.png", "eyes", 1f), pts, 1000, 1000)
        assertEquals(0.5f + 0.4f * -0.1f, eyes.cy, 1e-3f)
        val mouth = FaceStickers.place(StickerPart("m.png", "mouth", 0.5f), pts, 1000, 1000)
        assertEquals(0.5f + 0.4f * 0.27f, mouth.cy, 1e-3f)
    }

    // On capture each part becomes an ordinary picture layer of the draft (movable, erasable later), in output space.
    @Test fun captureTurnsPartsIntoLayersInOutputSpace() {
        val sticker = FaceSticker("cat", thumb = "t.png", parts = listOf(StickerPart("ears.png", "forehead", 1f), StickerPart("nose.png", "nose", 0.3f)))
        val faces = listOf(face(cx = 0.3f, w = 0.2f), face(cx = 0.7f, w = 0.2f, deg = 10f))
        var n = 0
        val plain = FaceStickers.layers(sticker, faces, 1000, 1000, app.lumen.editor.model.CropState(), { "/src/$it" }) { "id${n++}" }
        assertEquals(4, plain.size)
        assertEquals(listOf("/src/ears.png", "/src/nose.png", "/src/ears.png", "/src/nose.png"), plain.map { it.source })
        val nose0 = FaceStickers.place(sticker.parts[1], faces[0], 1000, 1000)
        assertEquals(nose0.cx, plain[1].cx, 1e-4f); assertEquals(nose0.cy, plain[1].cy, 1e-4f)
        // ImageLayer.scale is the width as a fraction of the output width.
        assertEquals(nose0.width, plain[1].scale, 1e-4f)
        assertEquals(10f, plain[2].rotation, 0.1f)

        // Square crop of a 3:4 photo and a mirrored (front camera) draft: positions follow the crop and the mirror.
        val crop = app.lumen.editor.model.CropState(top = 0.125f, bottom = 0.875f, flipH = true)
        val mirrored = FaceStickers.layers(sticker, faces, 750, 1000, crop, { it }) { "x" }
        val p = FaceStickers.place(sticker.parts[0], faces[1], 750, 1000)
        assertEquals(1f - p.cx, mirrored[2].cx, 1e-3f)
        assertEquals((p.cy - 0.125f) / 0.75f, mirrored[2].cy, 1e-3f)
        assertEquals(-p.rotation, mirrored[2].rotation, 0.1f)
        assertTrue(mirrored[2].flipH)
        // Output is 750 px wide (the whole width), so the width share is unchanged.
        assertEquals(p.width, mirrored[2].scale, 1e-4f)
    }
}
