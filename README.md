# Lumen: app chỉnh và ghép ảnh offline (MVP)

Kotlin + Jetpack Compose, engine OpenGL ES 3.0. App **không xin quyền nào** (không có `INTERNET`): ảnh vào qua Photo Picker của hệ thống, ảnh ra qua MediaStore.

Thiết kế dựa trên [xingtu-feature-research.md](../xingtu-feature-research.md). Toàn bộ code, shader, bộ lọc và layout đều viết mới.

## Tính năng MVP
- **Chỉnh ảnh**
  - Cắt ảnh: tỉ lệ tự do, Gốc, 1:1, 4:5, 3:4, 9:16, 16:9.
  - Xoay 90°, lật ngang, lật dọc, chỉnh thẳng ±45° (tự cắt bỏ phần viền đen).
  - 20 thanh chỉnh chia 4 nhóm:
    - Ánh sáng: phơi sáng, độ sáng, ánh sáng, tương phản, vùng sáng, vùng tối, trắng, đen.
    - Màu: nhiệt độ, sắc thái, độ rực, bão hoà.
    - Chi tiết: kết cấu, rõ nét, cấu trúc, làm nét, khử sương.
    - Hiệu ứng: phai màu, hạt, viền tối.
  - Đường cong màu RGB/R/G/B: chạm để thêm điểm, giữ lâu hoặc chạm đúp để xoá.
  - HSL theo 8 dải màu; tách tông (màu riêng cho vùng tối và vùng sáng, có cân bằng).
  - 9 bộ lọc tự định nghĩa, mỗi bộ được nướng thành 3D LUT 33³, có thanh cường độ.
  - Giữ tay trên ảnh để so sánh với ảnh gốc.
- **Ghép ảnh** 2–9 ảnh
  - Khoảng 35 layout dạng cây chia ô; kéo chấm tròn để đổi kích thước ô.
  - Kéo/chụm để chỉnh ảnh trong ô.
  - Đổi tỉ lệ khung, khoảng cách, bo góc, màu nền.
  - Thay ảnh, đổi chỗ ảnh giữa các ô.
- **Không phá huỷ ảnh gốc**
  - Mọi chỉnh sửa là dữ liệu JSON (`EditState` / `CollageState`).
  - Undo/redo; tự lưu nháp sau mỗi bước.
  - Màn hình chính có danh sách nháp (giữ lâu để xoá).
- **Xuất ảnh**
  - Hộp thoại lưu: định dạng JPEG / PNG / WebP, chất lượng 70–100, kích thước cạnh dài (ảnh chỉnh: gốc / 4096 / 2048 / 1080; ảnh ghép: 2000 / 3000 / 4000 / 6000). Lưu vào `Ảnh/Lumen`.
  - Ảnh chỉnh: render lại ở độ phân giải gốc, tối đa `GL_MAX_TEXTURE_SIZE` và không quá 8192 px.

## Cấu trúc
```
app/src/main/java/app/lumen/editor/
  model/     EditState, CollageState (LayoutNode), History (undo/redo)
  data/      DraftStore (nháp JSON + sao chép ảnh nguồn), ImageIO (decode, lưu MediaStore)
  engine/    Shaders (1 pass "develop"), EditRenderer (preview + xuất FBO), PreviewView (GLSurfaceView),
             Curves (spline đơn điệu → bảng 256), Looks (bộ lọc → 3D LUT), Geometry
  collage/   CollageLayout (cây chia ô, kéo đường chia), CollageTemplates, CollageRenderer (dùng chung cho xem trước và xuất)
  ui/        home/, editor/ (EditorScreen, các panel, CropOverlay, CurveEditor), collage/
```

Thứ tự xử lý trong shader:

> hình học → khử sương → kết cấu / rõ nét / cấu trúc → làm nét → phơi sáng & cân bằng trắng (không gian tuyến tính) → mức đen/trắng → độ sáng → ánh sáng → tương phản → vùng tối/sáng → HSL → độ rực/bão hoà → tách tông → đường cong → bộ lọc → phai màu → hạt → viền tối

Kết cấu, rõ nét, cấu trúc và khử sương cần ảnh đã làm mờ. Shader lấy ảnh mờ từ các mức mipmap của ảnh nguồn, chọn mức theo tỉ lệ cạnh ngắn, nên không cần pass riêng và kết quả xem trước giống khi xuất. Đổi lại, ở mức mạnh có thể thấy quầng quanh biên tương phản cao.

Xem trước và xuất ảnh dùng chung một shader, nên ảnh lưu ra giống hệt những gì thấy trên màn hình.

## Build
Yêu cầu: Android Studio (bản hỗ trợ AGP 9.5), JDK 17 trở lên, và Android SDK Platform 37.

1. Mở thư mục `lumen/` bằng Android Studio. Lần đầu nó sẽ tải Gradle 9.9.1 theo `gradle/wrapper/gradle-wrapper.properties` cùng các thư viện; sau bước này app không cần mạng nữa.
2. Bật USB debugging trên điện thoại, chọn cấu hình `app`, rồi bấm Run.
3. Bản release cho máy cá nhân được ký bằng debug key: `Build › Generate APK` (release).

### Build bằng dòng lệnh
Android SDK nằm ở `~/Library/Android/sdk` (platform `android-37.0`, build-tools 37.0.0, platform-tools), đường dẫn ghi trong `local.properties`.

```bash
export JAVA_HOME=~/.asdf/installs/java/temurin-25.0.4+101.0.LTS
./gradlew assembleDebug -Djavax.net.ssl.trustStore=../.certs/truststore.p12 -Djavax.net.ssl.trustStorePassword=changeit -Djavax.net.ssl.trustStoreType=PKCS12
```

Kết quả: `app/build/outputs/apk/debug/app-debug.apk` (khoảng 29 MB) và `apk/release/app-release.apk` (khoảng 2 MB sau R8, ký bằng debug key). Cài lên máy bằng `adb install -r <apk>`.

Chạy trên emulator: AVD `lumen37` (Pixel 7, API 37 arm64) đã tạo sẵn. Bật bằng `~/Library/Android/sdk/emulator/emulator -avd lumen37`.

Ba tham số `-Djavax.net.ssl.*` là bắt buộc trên máy này vì hai lý do:
- Mạng đi qua Cloudflare Gateway, nên JDK cần thêm CA của Gateway. File `../.certs/truststore.p12` gồm cacerts của JDK cộng với CA đó.
- `~/.gradle/gradle.properties` đang trỏ tới truststore `Tool/booking/.certs/truststore.jks`, file này không còn tồn tại.

## Phiên bản (chốt ngày 19/11/2026)
Gradle 9.9.1 · AGP 9.5.1 (Kotlin tích hợp sẵn) · Kotlin/Compose compiler 2.4.21 · Compose BOM 2026.09.00 · minSdk 29 · target/compileSdk 37.

## Chưa làm / bước tiếp theo
- **Đã build và chạy thử trên emulator Pixel 7 / API 37** (19/11/2026): `assembleDebug`, `assembleRelease`, `lintDebug` đều qua, không có cảnh báo Kotlin. Đã kiểm tra tay toàn bộ luồng: chọn ảnh → cắt/xoay/chỉnh thẳng, 14 thanh chỉnh, đường cong, HSL, bộ lọc, giữ để so ảnh gốc, undo/redo, lưu ảnh gốc (ảnh ra khớp bản xem trước), nháp lưu/mở lại; ghép 4 ảnh → đổi layout/tỉ lệ/viền, kéo đường chia, xuất 2400×3000. Chưa thử trên máy thật, chưa có unit test. Lint còn 5 gợi ý nhỏ (hàm KTX, `dataExtractionRules`).

Đã sửa trong lúc test trên emulator: thanh tab công cụ bị cắt chữ (chia đều + canh giữa), nút "Xoay 90°" làm mất tỉ lệ cắt đã chọn (nay giữ và fit lại), và nền màn ghép ảnh tràn ra cả cửa sổ vì `Canvas` của Compose không tự cắt theo khung (thêm `clipRect`).
- **Xuất ảnh rất lớn**: hiện render một lần (không chia tile), giới hạn bởi `GL_MAX_TEXTURE_SIZE`. Cần xuất theo tile cho ảnh 50 MP trở lên.
- **Chỉnh thẳng** tự đặt lại vùng cắt về khung lớn nhất không có viền đen; chưa giữ được vùng cắt người dùng đã chọn.
- **Ghép ảnh** mới hỗ trợ ô chữ nhật (cây chia ô), chưa có ô chéo hay đa giác. Chưa chỉnh màu riêng cho từng ô.
- **Giai đoạn 2** (theo tài liệu nghiên cứu): chữ, sticker, cây layer, chỉnh cục bộ bằng mask, clone, mosaic, cọ vẽ.
- **Giai đoạn 3**: tách nền và xoá phông (MediaPipe), làm mịn da, xoá vật thể (MI-GAN/LaMa).
- Nhập file `.cube` của riêng bạn làm bộ lọc. Định dạng texture trong `Looks.kt` đã sẵn sàng cho việc này.
- Ảnh nguồn bị thay thế trong màn ghép ảnh vẫn nằm lại trong bộ nhớ app cho tới khi xoá bản nháp.
