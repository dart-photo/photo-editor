<p align="center">
  <img src="app/src/main/res/drawable-nodpi/lumen_logo_dark.png" width="96" alt="">
</p>

<h1 align="center">Dart PhotoEditor</h1>

<p align="center">
  App chỉnh ảnh, làm đẹp chân dung và ghép ảnh cho Android.<br>
  Mọi xử lý, kể cả AI, chạy ngay trên máy. Không quảng cáo, không thu thập dữ liệu.
</p>

<p align="center">
  <img alt="Phiên bản 0.6.3" src="https://img.shields.io/badge/phi%C3%AAn%20b%E1%BA%A3n-0.6.3-FF9900">
  <img alt="Android 10 trở lên" src="https://img.shields.io/badge/Android-10%2B-3E5522">
  <img alt="Kotlin và Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-00CC99">
</p>

<p align="center">
  <img src="docs/screenshots/home-light.jpg" width="240" alt="Trang chủ, giao diện sáng">
  <img src="docs/screenshots/home-dark.jpg" width="240" alt="Trang chủ, giao diện tối">
  <img src="docs/screenshots/editor.jpg" width="240" alt="Màn sửa ảnh, công cụ Chỉnh">
</p>

## Tính năng chính

- **Chỉnh ảnh:** cắt, 21 thanh chỉnh màu và ánh sáng, đường cong, HSL, chỉnh cục bộ, bộ lọc LUT (nhập được `.cube`), preset tự động, thay bầu trời.
- **Chân dung:** làm đẹp từng khuôn mặt, trang điểm, đổi màu và kiểu tóc, chỉnh dáng người, phục hồi mặt mờ bằng AI.
- **Tách và xoá:** tách nền, xoá phông kiểu DSLR, xoá vật thể và người qua đường, xoá chữ và watermark.
- **Sáng tạo:** chữ và sticker với 22 font tiếng Việt, ghép 2–9 ảnh, meme, poster, ghép ảnh chụp màn hình, trình chiếu video / GIF khớp nhịp nhạc.
- **Máy ảnh:** làm đẹp, preset, bộ lọc, sticker bám mặt và gợi ý dáng chạy trực tiếp.
- **Tiện ích:** ảnh thẻ đúng quy cách nhiều nước, sửa hàng loạt, siêu nét ×2 / ×4 khi lưu.
- **Không mất công:** mọi chỉnh sửa tự lưu thành nháp và chỉnh lại được; có undo / redo, chép chỉnh sửa sang ảnh khác.

Danh sách đầy đủ: [docs/FEATURES.md](docs/FEATURES.md).

## Cài đặt

Tải `app-release.apk` ở trang [Releases](https://github.com/thanhngochoang/photo-editor/releases) rồi cài trên máy Android 10 trở lên, chip 64-bit (`arm64-v8a`). Dưới icon, app hiện tên **Dart Photo**.

## Quyền riêng tư

- Ảnh vào qua app Thư viện hoặc Photo Picker của hệ thống, ra qua MediaStore; không gửi đi đâu.
- `INTERNET` chỉ dùng để tải gói model AI khi bạn cần, từ link cố định, và chỉ cài khi SHA-256 khớp.
- `CAMERA` chỉ xin khi bạn mở màn Máy ảnh; khung hình xử lý ngay trên máy.

## Build từ mã nguồn

Cần Android Studio (AGP 9.5), JDK 17 trở lên và Android SDK Platform 37.

```bash
./gradlew assembleDebug        # bản debug, cài song song với bản release
./gradlew testDebugUnitTest    # unit test
./gradlew assembleRelease      # bản release
```

Cách ký bản release, phát hành, cấu trúc mã và cách kiểm thử: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Công nghệ

Kotlin, Jetpack Compose (Material 3), engine chỉnh ảnh viết bằng OpenGL ES 3.0, ONNX Runtime và MediaPipe cho AI, CameraX, MediaCodec cho video.

## Model AI

Model nhỏ có sẵn trong app. Model lớn tự tải khi bạn dùng tính năng lần đầu (hoặc bấm Tải về trong Cài đặt), sau đó chạy hoàn toàn trên máy. Mỗi gói xoá được để dọn bộ nhớ.

<details>
<summary>Danh sách 14 model</summary>


| Model | Dùng cho | Cỡ | Giấy phép | Cách có |
|---|---|---|---|---|
| U²-Netp | tách chủ thể | 4,6 MB | Apache-2.0 | có sẵn |
| MediaPipe Face Landmarker | khuôn mặt, trang điểm | 3,6 MB | Apache-2.0 | có sẵn |
| Real-ESRGAN General x4v3 | siêu nét khi lưu | 5 MB | BSD-3-Clause | có sẵn |
| DeepLab v3 MobileNetV2 ADE20K (int8) | tìm bầu trời | 2,5 MB | Apache-2.0 | có sẵn |
| MODNet | tách nền chân dung | 25 MB | Apache-2.0 | tải khi cần |
| Depth Anything V2 Small | xoá phông DSLR | 47 MB | Apache-2.0 | tải khi cần |
| MediaPipe Multiclass Selfie | tóc | 16 MB | Apache-2.0 | tải khi cần |
| MediaPipe Pose Landmarker full | dáng người | 9 MB | Apache-2.0 | tải khi cần |
| MobileSAM (int8) | chạm chọn | 13 MB | Apache-2.0 | tải khi cần |
| MI-GAN | xoá vật thể | 27 MB | MIT | tải khi cần |
| GFPGAN v1.4 (int8) | nét mặt AI | 82 MB | Apache-2.0 + phần phi thương mại | tải khi cần |
| PP-OCRv5 mobile det | tìm chữ (xoá / trích / sửa chữ) | 4,6 MB | Apache-2.0 | tải khi cần |
| latin PP-OCRv5 mobile rec | đọc chữ Latin (trích / sửa chữ) | 7,7 MB | Apache-2.0 | tải khi cần |
| DDColor tiny (int8) | tô màu ảnh đen trắng | 66 MB | Apache-2.0 | tải khi cần |

</details>

Nguồn, SHA-256 và giấy phép chi tiết: [`MODELS.md`](app/src/main/assets/models/MODELS.md).

## Giấy phép và ghi công

Code, shader, bộ lọc và layout đều viết mới, hoặc lấy từ nguồn mở có giấy phép rõ ràng:

- **Model AI:** xem bảng trên. GFPGAN có thành phần chỉ cho dùng phi thương mại (StyleGAN2, DFDNet); dùng được vì Dart PhotoEditor miễn phí và phi thương mại. Toàn văn giấy phép trong `model-packs/GFPGAN-ONNX-README.md`.
- **Font:** 19 font từ [google/fonts](https://github.com/google/fonts) (commit `06bfe0d6`), SIL Open Font License 1.1, nhúng nguyên bản; giấy phép từng font trong `app/src/main/assets/fonts/licenses/`.
- **Icon:** Material Icons (`material-icons-extended` 1.7.8, Apache-2.0).
- **Ảnh demo:** "Ara ararauna portrait Rhodes" của Jebulon, Wikimedia Commons, CC0 (`res/drawable-nodpi/demo_macaw.jpg`).
- **Ảnh trời:** 8 ảnh CC0 từ Wikimedia Commons; tác giả và link trong [`SKIES.md`](app/src/main/assets/skies/SKIES.md).
- **Logo:** [`logoDartEditor.png`](logoDartEditor.png) của dự án.

Mã nguồn của app chưa gắn giấy phép.
