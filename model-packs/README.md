# Model packs (not in the APK)

These files are the AI models Lumen does not bundle (see `app/src/main/java/app/lumen/editor/data/ModelPacks.kt` and
`app/src/main/assets/models/MODELS.md` for licences and official sources). In the app, a feature that needs one shows its
download link; the user downloads it and imports it through the system file picker. The app checks the SHA-256.

For development: `adb push model-packs/<file> /sdcard/Download/` and import it from the app.
