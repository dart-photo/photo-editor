package app.lumen.editor.data

/**
 * AI models that are NOT inside the APK (they would make it hundreds of MB larger): ModelDownloader fetches a pack from
 * [ModelPack.sourceUrl] (a fixed, verified version) when a feature first needs it, and ModelStore installs it only if the
 * SHA-256 matches. Small models (U²-Netp, Face Landmarker, Real-ESRGAN) stay bundled in assets/models. Licences and
 * sources: assets/models/MODELS.md. A new model version means a new URL + SHA here (see scripts/check-model-packs.py).
 */
data class ModelFile(val name: String, val sha256: String, val bytes: Long)

/** [zipSha256]: the pack may also be imported as this exact zip (its entries are matched by hash). */
data class ModelPack(
    val id: String,
    val files: List<ModelFile>,
    val sourceUrl: String,
    val licence: String,
    val zipSha256: String? = null,
) {
    val bytes: Long get() = files.sumOf { it.bytes }
}

object ModelPacks {
    val PORTRAIT = ModelPack(
        "portrait",
        listOf(ModelFile("modnet.onnx", "07c308cf0fc7e6e8b2065a12ed7fc07e1de8febb7dc7839d7b7f15dd66584df9", 25_888_640)),
        "https://huggingface.co/Xenova/modnet/resolve/fa2fa546052fba4c08921230a26cc69a333fca12/onnx/model.onnx",
        "Apache-2.0",
    )
    val DEPTH = ModelPack(
        "depth",
        listOf(ModelFile("depth_anything_v2_small_fp16.onnx", "2df6223f206b5164e21f664ace61dabeb9bb6a49b8b5a3e00510b4807d0f5b04", 49_642_442)),
        "https://huggingface.co/onnx-community/depth-anything-v2-small/resolve/4472b7362082ad9968fee890ca0f1e5aca36b93d/onnx/model_fp16.onnx",
        "Apache-2.0",
    )
    val HAIR = ModelPack(
        "hair",
        listOf(ModelFile("selfie_multiclass_256x256.tflite", "c6748b1253a99067ef71f7e26ca71096cd449baefa8f101900ea23016507e0e0", 16_371_837)),
        "https://storage.googleapis.com/mediapipe-models/image_segmenter/selfie_multiclass_256x256/float32/1/selfie_multiclass_256x256.tflite",
        "Apache-2.0",
    )
    val POSE = ModelPack(
        "pose",
        listOf(ModelFile("pose_landmarker_full.task", "4eaa5eb7a98365221087693fcc286334cf0858e2eb6e15b506aa4a7ecdcec4ad", 9_398_198)),
        // No versioned folder holds this file (/1/ is an older model), so it stays on latest; CI flags any change.
        "https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_full/float16/latest/pose_landmarker_full.task",
        "Apache-2.0",
    )
    // Int8-weight copies of MobileSAM, GFPGAN and DDColor: assets of the model repo's release (GitHub Releases, not LFS, so
    // downloads have no LFS bandwidth quota). ~4× smaller, same inputs and outputs (see that repo's README). A release goes
    // by tag, so the SHA-256 below is what guards against a replaced file.
    private const val MODEL_REPO = "https://github.com/thanhngochoang/image-generator-model/releases/download/models-2026.11.21/"

    // MobileSAM int8 (weights from vietanhdev/segment-anything-onnx-models): one zip holding encoder + decoder.
    val SAM = ModelPack(
        "sam",
        listOf(
            ModelFile("mobile_sam_encoder.onnx", "64ede3fbdfc1011cf7463ce6911c5b9de8e8e16c0df8af0d449b61b58a2c976a", 8_397_427),
            ModelFile("mobile_sam_decoder.onnx", "13a8e755cd3a0394d2f5a4d5c6c7943fc809ac233e189de70761dbc67359ffbc", 4_885_592),
        ),
        MODEL_REPO + "mobile_sam_int8w.zip",
        "Apache-2.0",
        zipSha256 = "bb8358e614f4d717b49c8ef73a2dcdc990c771ef0d18b4cbe51f2021551264ec",
    )
    val INPAINT = ModelPack(
        "inpaint",
        listOf(ModelFile("migan_pipeline_v2.onnx", "6f1f3530a1a2324b19752018ce756088b07973cda8d7d890034ace5c8a48c40b", 28_079_181)),
        "https://huggingface.co/andraniksargsyan/migan/resolve/406830d0fa60666da0071c342ad2fbc8f30c5c64/migan_pipeline_v2.onnx",
        "MIT",
    )

    // GFPGAN: Apache-2.0 code with StyleGAN2 (NVIDIA, non-commercial) and DFDNet (CC BY-NC-SA 4.0) parts — fine for this
    // free, non-commercial app; the ONNX export's page carries the full upstream licence.
    val FACE = ModelPack(
        "face",
        // Int8 weights of HowToSD/GFPGAN-ONNX (340 MB → 86 MB); same file name, so an installed fp32 copy keeps working.
        listOf(ModelFile("GFPGANv1.4.onnx", "e482f34e97745f38c680fe8b315d81cce57067b2f700829411a71f7be0cb0665", 85_533_709)),
        MODEL_REPO + "GFPGANv1.4_int8w.onnx",
        "Apache-2.0 + NC (GFPGAN LICENSE)",
    )

    // PP-OCRv5 (PaddleOCR, Apache-2.0): text detection for "Xoá chữ" and Latin recognition for "Trích / Sửa chữ" (13 C3).
    val TEXT = ModelPack(
        "text",
        listOf(ModelFile("ppocrv5_mobile_det.onnx", "a431985659dc921974177a95adcfbb90fd9e51989a5e04d70d0b75f597b6e61d", 4_826_518)),
        "https://huggingface.co/PaddlePaddle/PP-OCRv5_mobile_det_onnx/resolve/e6f4fa85f00e168c862bc462aebca69eef9b3d3d/inference.onnx",
        "Apache-2.0",
    )
    val TEXT_READ = ModelPack(
        "textread",
        listOf(ModelFile("latin_ppocrv5_mobile_rec.onnx", "7888113072263cb471b93f66dd5e2ad70548dc526fa1ace760d0d973dd121498", 8_042_023)),
        "https://huggingface.co/PaddlePaddle/latin_PP-OCRv5_mobile_rec_onnx/resolve/89d3a50e2c27e2e7cceeab0e944c25c807d5db4f/inference.onnx",
        "Apache-2.0",
    )

    // DDColor tiny (Kang et al., ICCV 2023, Apache-2.0), int8 weights computed in fp32 (13 A5). The fp16 release
    // over-saturated on ONNX Runtime Android (fp16 arithmetic); a new file name keeps that copy from counting as installed.
    val COLOR = ModelPack(
        "color",
        listOf(ModelFile("ddcolor_tiny_int8w.onnx", "1115e67387c7a2134594ce7d786d466c9b9b5fc6d301ae1413651475c0df90c2", 68_810_235)),
        MODEL_REPO + "ddcolor_tiny_int8w.onnx",
        "Apache-2.0",
    )

    /** Installed names of face-sticker files: the manifest's own names with this prefix, apart from the models. */
    const val STICKER_PREFIX = "fs_"

    // Face stickers for the camera (original art, CC0): a zip on the model repo's own release; the manifest
    // (stickers.json) says where each picture sits on the face (camera/FaceStickers).
    val STICKERS = ModelPack(
        "stickers",
        listOf(
            ModelFile(STICKER_PREFIX + "stickers.json", "b6ad4661248ebbd2a4a713f7ebf44b5cfa9afc0abcf6833a088552a64b5f8276", 3_627),
            ModelFile(STICKER_PREFIX + "blush.png", "1263213ec792aeefa86b1d5a7280e47899c83d08390fa9390c0c4ef9d15c04b4", 43_393),
            ModelFile(STICKER_PREFIX + "bunny_ears.png", "91a9fbbe658a133e4609cb7bd5df04001c6f32f38ab400a337ccbcfb9bf1ccf8", 51_691),
            ModelFile(STICKER_PREFIX + "cat_ears.png", "bf1601227c221724ab9d08fe38a635cd996d87fdf107fd281dfa0c01550e6bdd", 20_768),
            ModelFile(STICKER_PREFIX + "cat_nose.png", "35e19ebd610552d00274c2cfe5dc12ea7144cc5af6510b2f89f34eae81c43866", 3_788),
            ModelFile(STICKER_PREFIX + "crown.png", "7be83527f843659c478cb49186ccafe0dcd3bd379516ab1f154319fb471380ca", 23_171),
            ModelFile(STICKER_PREFIX + "devil_horns.png", "c972ae497ecd2f86f7a0155cde3638599466e253c6525c29d57e9d9b29ed9a7d", 14_908),
            ModelFile(STICKER_PREFIX + "flower_crown.png", "433c8706fab95ed9999150e87b066f16239cb59e65a0c77a2f93b4cadf838f0b", 58_041),
            ModelFile(STICKER_PREFIX + "halo.png", "88f01844acbf047a13d705b3aaeddbb19523cc4c858d4c27d2ecf52fb98afda5", 46_832),
            ModelFile(STICKER_PREFIX + "heart_glasses.png", "0394f8f3b9d8fc0f8c632e8c54e3c386db456157e344071b9bc9848c98dabe09", 21_691),
            ModelFile(STICKER_PREFIX + "mustache.png", "1e724ee6953e4eb833eafd6214356c99a198033f75d431991b6edb88797d5e0c", 7_259),
            ModelFile(STICKER_PREFIX + "party_hat.png", "480383732aaf233b63891bb1486923e12b39b2ded661232cd96eed12459cb336", 20_227),
            ModelFile(STICKER_PREFIX + "puppy_ears.png", "8fa65638b4e0e11e9c3ac07dabdf026d2a65e00e9207865bc9b1deab5db93634", 45_696),
            ModelFile(STICKER_PREFIX + "puppy_nose.png", "ec661ad01f4920c0a59556341d83f49b14bd497f3f52413b5a2b66f756e68b64", 6_792),
            ModelFile(STICKER_PREFIX + "puppy_tongue.png", "5778596fed7257a1a7fa1da8e571ac5895d89ed1082095a2651995dcd99aa1c6", 9_372),
            ModelFile(STICKER_PREFIX + "sunglasses.png", "584bfb39bfc0173387e9002928cb3629fa1d04270fe56ce5c509220c2ca8a12a", 9_433),
        ),
        "https://github.com/thanhngochoang/image-generator-model/releases/download/stickers-2026.11.23/face_stickers.zip",
        "CC0-1.0",
        zipSha256 = "6287b361962fbeb311226c745e336cf73161b8e845eb64bbfca416d431d4f030",
    )

    // Beat This! small0 (Foscarin, Schlüter & Widmer, ISMIR 2024; code and weights MIT): beat and downbeat tracking for
    // the music slideshow. ONNX export of the official checkpoint with int8 weights (10.5 → 3.5 MB); on real music its beats
    // match the fp32 model (F ≥ 0.98 at ±20 ms) and it is as accurate against true beats (see MODELS.md).
    val BEAT = ModelPack(
        "beat",
        listOf(ModelFile("beat_this_small0_int8w.onnx", "30816a35c7bde6b43186d492a150d03677262e4b96c3381c0629e2a510b32e9d", 3_549_603)),
        "https://github.com/thanhngochoang/image-generator-model/releases/download/beat-2026.11.23/beat_this_small0_int8w.onnx",
        "MIT",
    )

    val ALL = listOf(PORTRAIT, DEPTH, HAIR, POSE, SAM, INPAINT, FACE, TEXT, TEXT_READ, COLOR, STICKERS, BEAT)

    fun byId(id: String): ModelPack? = ALL.firstOrNull { it.id == id }

    /** The pack that owns the model file [name], or null for a bundled / unknown file. */
    fun ofFile(name: String): ModelPack? = ALL.firstOrNull { p -> p.files.any { it.name == name } }
}
