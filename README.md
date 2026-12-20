<p align="center">
  <img src="app/src/main/res/drawable-nodpi/lumen_logo_dark.png" width="96" alt="Dart PhotoEditor logo">
</p>

<h1 align="center">Dart PhotoEditor</h1>

<p align="center">
  <strong>Trình chỉnh ảnh, làm đẹp chân dung, ghép ảnh và máy ảnh bố cục thông minh cho Android.</strong><br>
  Xử lý 100% ngay trên máy (kể cả AI) · Không quảng cáo · Không thu thập dữ liệu.
</p>

<p align="center">
  <img alt="Version 0.6.4" src="https://img.shields.io/badge/phi%C3%AAn%20b%E1%BA%A3n-0.6.4-FF9900">
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3E5522">
  <img alt="Kotlin & Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-00CC99">
  <img alt="On-Device AI" src="https://img.shields.io/badge/AI-100%25%20On--Device-2979FF">
  <a href="PRIVACY.md"><img alt="Privacy First" src="https://img.shields.io/badge/Privacy-No%20Tracking-4CD964"></a>
</p>

<p align="center">
  <img src="docs/screenshots/home-light.jpg" width="230" alt="Trang chủ — giao diện sáng">
  &nbsp;&nbsp;
  <img src="docs/screenshots/home-dark.jpg" width="230" alt="Trang chủ — giao diện tối">
  &nbsp;&nbsp;
  <img src="docs/screenshots/editor.jpg" width="230" alt="Màn chỉnh sửa ảnh">
</p>

---

## Tính năng nổi bật

- **Máy ảnh bố cục thông minh (kiểu Master AI & Smart Framing):**
  - Tự nhận diện cảnh (**Chân dung / Phong cảnh / Chủ thể**) kèm **mask hướng dẫn trực quan** (silhouette cắt lỗ cho chân dung, phân vùng trời/đất cho phong cảnh, khung gợi ý mục tiêu kiểu Grid-Anchor cho chủ thể).
  - **2 vòng tròn căn chỉnh khớp nhau** + **thước cân bằng đường chân trời** (cảm biến nghiêng + rung haptic khi phẳng).
  - **Gợi ý filter một chạm** theo cảnh (*Chân dung đẹp, Trời xanh, Hoàng hôn, Cây xanh, Đồ ăn, Cảnh đêm*).
  - Làm đẹp, preset, bộ lọc, sticker bám mặt và chụp 4 ô (booth) trực tiếp.
- **Chỉnh ảnh & vẽ mượt chính xác:**
  - Cắt, xoay, 21 thanh chỉnh màu & ánh sáng, đường cong (Curves), HSL, chỉnh cục bộ, bộ lọc LUT (nhập được `.cube`), preset tự động, thay bầu trời.
  - **Cọ vẽ & tô mask mượt liên tục**: lấy mẫu `historical`, buffer O(1), giữ nguyên kích thước cọ trên màn hình khi zoom 1×–8× để vẽ chi tiết chính xác.
- **Chân dung & AI on-device:** làm đẹp từng khuôn mặt, trang điểm, đổi màu/kiểu tóc, chỉnh dáng người, phục hồi mặt mờ bằng AI, tô màu ảnh đen trắng.
- **Tách & xoá thông minh:** tách nền, xoá phông kiểu DSLR, xoá vật thể / người qua đường, xoá chữ và watermark.
- **Sáng tạo & Tiện ích:** chữ & sticker (font tiếng Việt), ghép 2–9 ảnh, meme, poster, ghép ảnh chụp màn hình, trình chiếu video MP4 / GIF khớp nhịp nhạc, ảnh thẻ chuẩn nhiều nước, sửa hàng loạt, siêu nét ×2 / ×4 khi lưu.
- **Không mất công:** tự động lưu bản nháp, chỉnh lại không phá ảnh gốc, undo/redo, sao chép chỉnh sửa.

Danh sách đầy đủ tính năng: [docs/FEATURES.md](docs/FEATURES.md).

## Tải xuống & Cài đặt

Tải bản build mới nhất tại trang [Releases](https://github.com/dart-photo/photo-editor/releases):
- **`DartPhoto-<version>.apk`** — cài trực tiếp trên Android 10 trở lên (`arm64-v8a`). Tên hiển thị dưới icon là **Dart Photo**.
- **`DartPhoto-<version>.aab`** — gói Android App Bundle sẵn sàng tải lên **Google Play Console**.

## Quyền riêng tư & Bảo mật

Xem toàn văn tại [PRIVACY.md](PRIVACY.md).

- Ảnh vào qua Photo Picker / Thư viện hệ thống, lưu qua `MediaStore` — không rời khỏi thiết bị.
- Đã gỡ bỏ hoàn toàn telemetry của ONNX Runtime và Google Datatransport trong `AndroidManifest.xml`.
- `INTERNET` chỉ dùng để tải các gói model AI/sticker theo yêu cầu từ URL cố định và kiểm tra **SHA-256** trước khi cài.
- `CAMERA` chỉ xin khi bạn mở màn Máy ảnh.

## Build từ mã nguồn

Yêu cầu: **Android Studio** (AGP 9.5), **JDK 17+**, **Android SDK Platform 37**.

```bash
./gradlew assembleDebug        # Bản debug (cài song song với release)
./gradlew testDebugUnitTest    # Chạy unit test
./gradlew assembleRelease      # Build APK release (R8 minify + shrink)
./gradlew bundleRelease        # Build AAB release cho Google Play
```

Xem chi tiết cách ký key release, CI/CD và cấu trúc mã nguồn tại [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Kiến trúc & Công nghệ

- **UI:** Kotlin, Jetpack Compose (Material 3), CameraX
- **Graphics:** Engine chỉnh ảnh OpenGL ES 3.0 tự viết, MediaCodec cho video/GIF
- **On-Device AI:** ONNX Runtime (`arm64-v8a`), MediaPipe Tasks Vision

## Danh sách Model AI

Các model nhỏ được đóng gói sẵn trong APK. Model lớn chỉ tải khi bạn dùng tính năng lần đầu (hoặc từ **Cài đặt → Model AI**) và có thể xoá bất kỳ lúc nào.

<details>
<summary>Xem đầy đủ 14 model AI</summary>

| Model | Tính năng | Cỡ | Giấy phép | Cách có |
|---|---|---|---|---|
| U²-Netp | Tách chủ thể | 4,6 MB | Apache-2.0 | Có sẵn |
| MediaPipe Face Landmarker | Khuôn mặt, trang điểm, bố cục chân dung | 3,6 MB | Apache-2.0 | Có sẵn |
| Real-ESRGAN General x4v3 | Siêu nét ×2 / ×4 khi lưu | 5 MB | BSD-3-Clause | Có sẵn |
| DeepLab v3 MobileNetV2 ADE20K (int8) | Nhận diện bầu trời | 2,5 MB | Apache-2.0 | Có sẵn |
| MODNet | Tách nền chân dung | 25 MB | Apache-2.0 | Tải khi cần |
| Depth Anything V2 Small | Xoá phông DSLR | 47 MB | Apache-2.0 | Tải khi cần |
| MediaPipe Multiclass Selfie | Tách tóc | 16 MB | Apache-2.0 | Tải khi cần |
| MediaPipe Pose Landmarker full | Dáng người & gợi ý tư thế | 9 MB | Apache-2.0 | Tải khi cần |
| MobileSAM (int8) | Chạm chọn đối tượng | 13 MB | Apache-2.0 | Tải khi cần |
| MI-GAN | Xoá vật thể | 27 MB | MIT | Tải khi cần |
| GFPGAN v1.4 (int8) | Phục hồi nét mặt AI | 82 MB | Apache-2.0 + phần phi thương mại | Tải khi cần |
| PP-OCRv5 mobile det | Phát hiện chữ (xoá / trích / sửa) | 4,6 MB | Apache-2.0 | Tải khi cần |
| latin PP-OCRv5 mobile rec | Đọc chữ Latin | 7,7 MB | Apache-2.0 | Tải khi cần |
| DDColor tiny (int8) | Tô màu ảnh đen trắng | 66 MB | Apache-2.0 | Tải khi cần |

</details>

Nguồn, SHA-256 và chi tiết tiền xử lý: [`app/src/main/assets/models/MODELS.md`](app/src/main/assets/models/MODELS.md).

## Giấy phép & Ghi công

- **Model AI:** chi tiết trong bảng trên. Lưu ý: `GFPGAN v1.4` chứa thành phần chỉ cho dùng phi thương mại (**StyleGAN2**, **DFDNet**); toàn văn giấy phép xem tại `model-packs/GFPGAN-ONNX-README.md`.
- **Font:** 19 bộ font từ [google/fonts](https://github.com/google/fonts) (SIL OFL 1.1), giấy phép từng font trong `app/src/main/assets/fonts/licenses/`.
- **Icon:** Material Icons (`material-icons-extended`, Apache-2.0).
- **Ảnh mẫu & bầu trời:** CC0 từ Wikimedia Commons ([`SKIES.md`](app/src/main/assets/skies/SKIES.md)).
- **Logo:** [`logoDartEditor.png`](logoDartEditor.png) thuộc dự án Dart PhotoEditor.
