package app.lumen.editor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPacksTest {
    // A pack URL must name a fixed version: a Hugging Face commit or a GitHub (LFS media) commit, never a branch.
    private val pinned = listOf(
        Regex("^https://huggingface\\.co/[^/]+/[^/]+/resolve/[0-9a-f]{40}/.+"),
        Regex("^https://media\\.githubusercontent\\.com/media/[^/]+/[^/]+/[0-9a-f]{40}/.+"),
        // GitHub release assets go by tag; the app's SHA-256 check rejects a replaced file.
        Regex("^https://github\\.com/[^/]+/[^/]+/releases/download/[^/]+/[^/]+$"),
    )

    private fun isPinned(url: String) = pinned.any { it.matches(url) }

    @Test fun batch31PacksArePinnedAndListed() {
        val text = ModelPacks.byId("text")!!
        val read = ModelPacks.byId("textread")!!
        val color = ModelPacks.byId("color")!!
        for (p in listOf(text, read, color)) {
            assertTrue(p in ModelPacks.ALL)
            assertTrue(p.sourceUrl, isPinned(p.sourceUrl))
            assertEquals("Apache-2.0", p.licence)
            assertEquals(1, p.files.size)
            assertTrue(Regex("[0-9a-f]{64}").matches(p.files.single().sha256))
        }
        assertEquals(ModelFile("ppocrv5_mobile_det.onnx", "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d", 4_826_518), text.files.single())
        assertEquals(ModelFile("latin_ppocrv5_mobile_rec.onnx", "7888113072263cb471b93f66dd5e2ad70548dc526fa1ace760d0d973dd121498", 8_042_023), read.files.single())
        assertEquals(text, ModelPacks.ofFile("ppocrv5_mobile_det.onnx"))
    }

    @Test fun everyPackIsPinned() {
        for (p in ModelPacks.ALL) assertTrue(p.id + ": " + p.sourceUrl, isPinned(p.sourceUrl) || p.id == "hair" || p.id == "pose")
    }

    @Test fun beatPackIsTheInt8ModelOnItsOwnRelease() {
        val beat = ModelPacks.byId("beat")!!
        assertEquals("https://github.com/thanhngochoang/image-generator-model/releases/download/beat-2026.11.23/beat_this_small0_int8w.onnx", beat.sourceUrl)
        assertEquals(ModelFile("beat_this_small0_int8w.onnx", "30816a35c7bde6b43186d492a150d03677262e4b96c3381c0629e2a510b32e9d", 3_549_603), beat.files.single())
        assertEquals(app.lumen.editor.engine.ai.BeatTracker.MODEL, beat.files.single().name)
    }

    @Test fun int8PacksComeFromTheModelRelease() {
        val repo = "https://github.com/thanhngochoang/image-generator-model/releases/download/models-2026.11.21/"
        val face = ModelPacks.byId("face")!!
        assertEquals(repo + "GFPGANv1.4_int8w.onnx", face.sourceUrl)
        assertEquals(ModelFile("GFPGANv1.4.onnx", "e482f34e97745f38c680fe8b315d81cce57067b2f700829411a71f7be0cb0665", 85_533_709), face.files.single())

        // New file name: an installed fp16 copy (over-saturated on Android) must not count as this pack.
        val color = ModelPacks.byId("color")!!
        assertEquals(repo + "ddcolor_tiny_int8w.onnx", color.sourceUrl)
        assertEquals(ModelFile("ddcolor_tiny_int8w.onnx", "1115e67387c7a2134594ce7d786d466c9b9b5fc6d301ae1413651475c0df90c2", 68_810_235), color.files.single())

        val sam = ModelPacks.byId("sam")!!
        assertEquals(repo + "mobile_sam_int8w.zip", sam.sourceUrl)
        assertEquals("bb8358e614f4d717b49c8ef73a2dcdc990c771ef0d18b4cbe51f2021551264ec", sam.zipSha256)
        assertEquals(
            listOf(
                ModelFile("mobile_sam_encoder.onnx", "64ede3fbdfc1011cf7463ce6911c5b9de8e8e16c0df8af0d449b61b58a2c976a", 8_397_427),
                ModelFile("mobile_sam_decoder.onnx", "13a8e755cd3a0394d2f5a4d5c6c7943fc809ac233e189de70761dbc67359ffbc", 4_885_592),
            ),
            sam.files,
        )
    }

    @Test fun fileNamesAreUnique() {
        val names = ModelPacks.ALL.flatMap { p -> p.files.map { it.name } }
        assertEquals(names.size, names.toSet().size)
        assertEquals(ModelPacks.ALL.size, ModelPacks.ALL.map { it.id }.toSet().size)
    }

    // Face stickers: cut from CC0 / public-domain photos, on the model repo's own release; every picture checked by hash.
    @Test fun faceStickersComeFromTheirRelease() {
        val p = ModelPacks.byId("stickers")!!
        assertTrue(p in ModelPacks.ALL)
        assertEquals("https://github.com/thanhngochoang/image-generator-model/releases/download/stickers-2026.11.25/face_stickers.zip", p.sourceUrl)
        assertEquals("3ba09dbea2bed77280323bacd421a04f47fa0a4cc2bd998cf559f02d47e2f10a", p.zipSha256)
        assertEquals("CC0-1.0", p.licence)
        assertEquals(10, p.files.size)
        // A new prefix: the drawn pack installed by 0.4–0.5 has the same picture names and must not count as this one.
        assertEquals("fp_", ModelPacks.STICKER_PREFIX)
        assertTrue(p.files.all { it.name.startsWith(ModelPacks.STICKER_PREFIX) })
        assertTrue(p.files.any { it.name == ModelPacks.STICKER_PREFIX + "stickers.json" })
        assertTrue(p.bytes < 4_000_000)
    }
}
