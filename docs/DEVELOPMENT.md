# Phát triển

Hướng dẫn build, cấu trúc mã và cách kiểm thử Dart PhotoEditor.

## Yêu cầu
- Android Studio (hỗ trợ AGP 9.5), JDK 17 trở lên, Android SDK Platform 37.
- Phiên bản thư viện: Gradle 9.9.1 · AGP 9.5.1 · Kotlin 2.4.21 · Compose BOM 2026.09.00 · minSdk 29 · target / compileSdk 37.
- Chỉ build `arm64-v8a`.

## Build

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

- **Bản release** (`app-release.apk`, khoảng 72 MB): ký bằng khoá riêng nếu `~/.gradle/gradle.properties` có `LUMEN_STORE_FILE`, `LUMEN_STORE_PASSWORD`, `LUMEN_KEY_ALIAS`, `LUMEN_KEY_PASSWORD`. Mật khẩu không bao giờ nằm trong repo. Không có khoá thì app ký bằng khoá debug.
- **Bản debug** (`app.lumen.editor.debug`, tên "Dart Photo debug"): cài song song với bản release. Bản này tin thêm CA người dùng cài trên máy, để thử tải model sau proxy kiểm tra HTTPS. Bản release chỉ tin CA hệ thống.
- **Tên app:** trong app là "Dart PhotoEditor"; dưới icon launcher là "Dart Photo" cho vừa chỗ. Mã nguồn, package (`app.lumen.editor`), applicationId và đuôi `.lumenpreset` vẫn dùng tên cũ `lumen`.

## Phát hành
[`.github/workflows/release.yml`](../.github/workflows/release.yml) build APK đã ký và đưa lên một bản release **nháp** trên GitHub. Chạy khi đẩy tag `vX.Y.Z` (phải trùng `versionName` trong `app/build.gradle.kts`) hoặc chạy tay trong Actions. Cần các secret `LUMEN_KEYSTORE_BASE64`, `LUMEN_STORE_PASSWORD`, `LUMEN_KEY_ALIAS`, `LUMEN_KEY_PASSWORD`; thiếu thì lượt chạy báo lỗi chứ không đóng gói bằng khoá debug. Xem lại bản nháp rồi bấm "Publish release".

## Kiểm thử
- Unit test (JUnit 4, chạy trên JVM) nằm trong `app/src/test/`: 1299 test pass; `lintDebug` không có lỗi.
- Đã chạy tay trên emulator, cả tiếng Việt / English và sáng / tối. **Chưa thử trên máy thật.**

## Model AI
Danh sách model nằm trong [README](../README.md#model-ai); nguồn, SHA-256 và giấy phép từng file nằm trong [`MODELS.md`](../app/src/main/assets/models/MODELS.md). Link tải ghim theo commit Hugging Face, release `models-2026.11.21` của repo model [image-generator-model](https://github.com/thanhngochoang/image-generator-model/releases/tag/models-2026.11.21) (bản int8 của MobileSAM, GFPGAN, DDColor: nhẹ hơn khoảng 4 lần, cùng đầu vào / đầu ra) hoặc thư mục phiên bản MediaPipe (riêng dáng người phải theo `latest`) trong `data/ModelPacks.kt`.

CI hằng tuần ([`model-packs.yml`](../.github/workflows/model-packs.yml), script `scripts/check-model-packs.py`) làm hai việc. Nó kiểm tra từng link còn trả về đúng file; nếu không, lượt chạy báo đỏ. Nó cũng kiểm tra nguồn có model mới hơn không; nếu có, CI mở một issue. Cập nhật model vẫn làm tay: kiểm tra đầu vào / đầu ra, thử trên máy, rồi đổi URL, SHA và cỡ file.

## Cấu trúc mã

Theo tính năng, gốc `app/src/main/java/app/lumen/editor/` (màn hình ở `ui/`, logic thuần ở `engine/` · `collage/` · `camera/`, có test):

```
Trang chủ & nháp
  ui/home/              HomeScreen, HomeEntries (nhóm công cụ), DraftsScreen
  data/                 DraftStore (tự lưu, nháp hỏng), ImageIO (đọc / lưu MediaStore)
  ui/common/            PhotoSource (mở app Thư viện), ExportDialog, CustomSizeSection

Màn sửa ảnh
  ui/editor/            EditorScreen, EditorViewModel, PreviewBox (vị trí ảnh + zoom), CropOverlay
  ui/editor/tools/      mỗi công cụ một Panel (+ Overlay để tô / kéo): Adjust, Color, Filter, Curves, Local,
                        Face, Makeup, Hair, Body, Cutout, Bokeh, Remove, Clone, Text, Paint, Mosaic, Frame…
  model/                EditState (mọi thông số), Layers, Makeup, Hair, Body, Removal, History (undo / redo)
  engine/               EditRenderer + Shaders (một pass "develop"), PreviewView, LayerRenderer, Looks (bộ lọc),
                        FaceRender / Makeup* / Hair* / BodyWarp, Bokeh*, Region* / Local*, ObjectRemoval, ViewZoom
  data/                 PresetStore + Presets (preset ảnh), LutStore + CubeLut, MaskStore, FaceStore, PatchStore

AI (chạy trên máy)
  engine/ai/            ModelRunner (ONNX Runtime); FaceDetector, LiveFaceTracker (MediaPipe); Segmenter, MaskRefine,
                        HairSegmenter, PoseDetector, SamSegmenter, DepthEstimator, Upscaler, FaceRestorer, Colorizer,
                        TextOcr, BeatTracker
  data/                 ModelPacks (link + SHA cố định) → ModelDownloader → ModelStore

Máy ảnh
  ui/camera/            CameraScreen (CameraX, thẻ Làm đẹp / Preset / Bộ lọc / Vui nhộn / Sticker), CameraViewModel
  camera/               CameraLooks (tỉ lệ, bộ lọc, hiệu ứng), FaceStickers (đặt sticker theo landmark)
  data/                 StickerAssets (gói sticker tải về)

Bố cục (ghép ảnh, meme, poster, ảnh chụp màn hình)
  ui/collage/           CollageScreen, CollageViewModel
  collage/              CollageLayout / PolyLayout / FreeLayout / StitchLayout, MemeLayout, PosterTemplates,
                        ScreenshotStitch, CollageRenderer (vẽ chung cho xem trước và ảnh xuất)
  data/                 CollageTemplateStore, PosterTemplateStore

Trình chiếu
  ui/slideshow/         SlideshowScreen (xem trước có nhạc), SlideshowViewModel, SlideshowPresetSection
  engine/               SlideshowTiming (chuyển cảnh), BeatTiming + BeatFxPixels (khớp nhịp, hiệu ứng), BeatMath
                        (log-mel, chia đoạn, lọc nhịp), MusicDecoder / MusicTrack (nhạc → PCM → AAC), MusicTrim (đoạn nhạc theo độ dài video), Mp4Slideshow,
                        GifEncoder, SlideshowFrame
  data/                 SlideshowPresets (preset có sẵn + của tôi)

Ảnh thẻ · Sửa hàng loạt · Cài đặt
  ui/idphoto/ + engine/IdPhoto*      quy cách, căn đầu, kiểm tra, bản in
  ui/batch/ + data/BatchPlan         một preset / tách nền / watermark cho nhiều ảnh
  ui/settings/ + data/SettingsStore  giao diện, ngôn ngữ, gói model

Dùng chung
  ui/common/            ZoomFrame (khung vừa vùng hiển thị, cắt tràn, zoom 1–8×) + ZoomButtons, ModelPackDialog,
                        PresetShare, FontPicker, StackOrderRow, HintBanner
  ui/i18n/, ui/theme/   chuỗi Việt / Anh, màu và logo
```

Thứ tự xử lý trong shader:

> hình học → khử sương → kết cấu / rõ nét / cấu trúc → làm nét → phơi sáng & cân bằng trắng (không gian tuyến tính) → mức đen/trắng → độ sáng → ánh sáng → tương phản → vùng tối/sáng → chỉnh cục bộ → HSL → màu chọn lọc → độ rực/bão hoà → tách tông → đường cong → bộ lọc → phai màu → hạt → viền tối

Layer chữ / ảnh và ảnh nền thay thế không đi qua shader: chúng được vẽ bằng `android.graphics.Canvas` lên ảnh đã render. Xem trước, ảnh bìa và ảnh xuất dùng chung cách vẽ này.

## Ghi chú cho máy dev hiện tại
- Android SDK nằm ở `~/Library/Android/sdk`; JDK temurin-25 cài qua asdf.
- Mạng đi qua Cloudflare Zero Trust của công ty, nên Java cần CA của nó. `~/.gradle/gradle.properties` trỏ `systemProp.javax.net.ssl.trustStore` tới `~/.gradle/certs/cacerts-cloudflare.p12` (CA của JDK cộng với PEM trong `NODE_EXTRA_CA_CERTS` của `~/.zshrc`). `scripts/gradle.sh` vẫn chạy được, dùng `../.certs/truststore.p12`.
- Emulator: AVD `lumen37` (Pixel 7, API 37, arm64), chạy bằng `~/Library/Android/sdk/emulator/emulator -avd lumen37`. CA công ty đã được cài làm CA người dùng trên emulator, để bản debug tải được model.
