# Model packs (not in the APK)

These files are the AI models Lumen does not bundle (see `app/src/main/java/app/lumen/editor/data/ModelPacks.kt` and
`app/src/main/assets/models/MODELS.md` for licences and official sources). In the app, a feature that needs one shows its
download button; the app downloads the pinned URL from ModelPacks.kt and checks the SHA-256 before installing.

These copies are for inspecting a model (inputs/outputs) when its version changes; the app no longer imports files by hand.

`GFPGANv1.4.onnx` (340 MB, pack `face`) is not committed (too large); download it from the URL in MODELS.md.
`GFPGAN-ONNX-README.md` is the export's model card with the full upstream GFPGAN licence.
