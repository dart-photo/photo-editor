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
    val SAM = ModelPack(
        "sam",
        listOf(
            ModelFile("mobile_sam_encoder.onnx", "20deef402855b31222b528f52b04807e41ebe47216ac0e39a0729f43491a0209", 28_157_093),
            ModelFile("mobile_sam_decoder.onnx", "22cf85e35d14182f4b4712364264c06b22edbef63f065189586f080ef4e2f325", 16_500_272),
        ),
        "https://huggingface.co/vietanhdev/segment-anything-onnx-models/resolve/9effc01a9e135621d710d49159f1ffb0b6f724dc/mobile_sam_20230629.zip",
        "Apache-2.0",
        zipSha256 = "41aff2660b7531becfee21fb257c49933ddc892c554507bdb775bf504d443942",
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
        listOf(ModelFile("GFPGANv1.4.onnx", "15c36ba1a8304e077a9d99954427eac3fb604bb790636dd5e34e72cdeb0830d8", 340_357_025)),
        "https://huggingface.co/HowToSD/GFPGAN-ONNX/resolve/ae7b761a0dd6da7ccd7d1f02cc584a2f1df39620/GFPGANv1.4.onnx",
        "Apache-2.0 + NC (GFPGAN LICENSE)",
    )

    val ALL = listOf(PORTRAIT, DEPTH, HAIR, POSE, SAM, INPAINT, FACE)

    fun byId(id: String): ModelPack? = ALL.firstOrNull { it.id == id }

    /** The pack that owns the model file [name], or null for a bundled / unknown file. */
    fun ofFile(name: String): ModelPack? = ALL.firstOrNull { p -> p.files.any { it.name == name } }
}
