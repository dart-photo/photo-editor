package app.lumen.editor.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPacksTest {
    @Test fun batch31PacksArePinnedAndListed() {
        val text = ModelPacks.byId("text")!!
        val read = ModelPacks.byId("textread")!!
        val color = ModelPacks.byId("color")!!
        for (p in listOf(text, read, color)) {
            assertTrue(p in ModelPacks.ALL)
            // Pinned to a Hugging Face commit, never a branch.
            assertTrue(p.sourceUrl, Regex("^https://huggingface\\.co/[^/]+/[^/]+/resolve/[0-9a-f]{40}/.+").matches(p.sourceUrl))
            assertEquals("Apache-2.0", p.licence)
            assertEquals(1, p.files.size)
            assertTrue(Regex("[0-9a-f]{64}").matches(p.files.single().sha256))
        }
        assertEquals(ModelFile("ppocrv5_mobile_det.onnx", "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d", 4_826_518), text.files.single())
        assertEquals(ModelFile("latin_ppocrv5_mobile_rec.onnx", "7888113072263cb471b93f66dd5e2ad70548dc526fa1ace760d0d973dd121498", 8_042_023), read.files.single())
        assertEquals(ModelFile("ddcolor_tiny_fp16.onnx", "2653da00dc15e54a45e5200b61dbf82ee9ceaf56b02bb9b9657569ac775e82e6", 135_444_402), color.files.single())
        assertEquals(text, ModelPacks.ofFile("ppocrv5_mobile_det.onnx"))
    }

    @Test fun fileNamesAreUnique() {
        val names = ModelPacks.ALL.flatMap { p -> p.files.map { it.name } }
        assertEquals(names.size, names.toSet().size)
        assertEquals(ModelPacks.ALL.size, ModelPacks.ALL.map { it.id }.toSet().size)
    }
}
