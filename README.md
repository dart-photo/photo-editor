# Lumen: app chỉnh và ghép ảnh offline (MVP)

Kotlin + Jetpack Compose, engine OpenGL ES 3.0. App chỉ xin một quyền `INTERNET`, dùng **duy nhất** để tải gói model AI khi bạn cần (link cố định, kiểm SHA-256). Ảnh được xử lý trên máy: vào qua Photo Picker của hệ thống, ra qua MediaStore, không gửi đi đâu.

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
  - Bộ lọc: nhóm Tất cả / Yêu thích (giữ lâu để đánh dấu ★) / Của tôi (nhập LUT `.cube`, tối đa 65³ và 20 MB) / Công thức (lưu tổ hợp chỉnh hiện tại thành preset, chạm để áp lại).
  - Màu chọn lọc: ống hút chọn một màu trên ảnh, rồi dịch màu / bão hoà / độ sáng chỉ cho dải màu đó.
  - Chỉnh cục bộ: tối đa 8 điểm trên ảnh, mỗi điểm có bán kính và phơi sáng / tương phản / bão hoà / nhiệt độ riêng; điểm bám theo ảnh khi cắt hoặc xoay.
  - Chữ & ảnh: thêm layer chữ (font, đậm/nghiêng, căn lề, màu, viền, bóng, nền, độ trong) và layer ảnh; kéo để dời, chụm hai ngón để phóng/xoay; lên trên / xuống dưới / nhân bản / xoá. Layer được vẽ lên ảnh xuất.
  - Giữ tay trên ảnh để so sánh với ảnh gốc.
- **Thêm từ đợt 2–3:** màu chọn lọc, chỉnh cục bộ theo điểm, nhập LUT `.cube`, bộ lọc yêu thích và công thức, layer chữ/ảnh, cọ vẽ (nét, neon, nét đứt, tẩy), phối cảnh, viền tối có hình dạng, nút "Tự động", ghép dài và ghép tự do, quản lý nháp, màn Cài đặt, lưới công cụ ở trang chủ. Chi tiết và phần đã thử: `../spec/STATUS.md`.
- **Thêm từ đợt 4–6:** hình khối và 12 sticker vector, chế độ hoà trộn và mask cho layer, watermark lặp, cọ che (ô vuông / mờ), chép / dán chỉnh sửa, 7 hiệu ứng nghệ thuật, khung cho ảnh đơn, kiểu chữ mẫu, mẫu bố cục ghép của người dùng, hoá lỏng, chỉnh dáng theo vùng elip, sao chép / vá, sửa hàng loạt nhiều ảnh.
- **Thêm từ đợt 7:** hiệu ứng sáng (tia sáng, ánh sáng không khí, điểm sáng, rò sáng), sửa méo ống kính, kéo dài một dải, khung "Gương" / "Kéo biên" và cỡ canvas mẫu, histogram, gợi ý lần đầu, ô ghép đa giác.
- **Thêm từ đợt 8 (hết P1):** mask cục bộ (vùng tròn, tuyến tính, cọ với 8 thanh chỉnh riêng), bánh xe màu ba vùng, nhãn trợ năng và vùng chạm 48 dp.
- **Thêm từ đợt 9 (P2):** tách nền trên máy (U²-Netp cho chủ thể, MODNet cho chân dung, qua ONNX Runtime), tinh chỉnh mask, thay nền (trong suốt / màu / chuyển màu / làm mờ), viền và bóng chủ thể, xuất PNG trong suốt, "Thành sticker". Model và giấy phép: `app/src/main/assets/models/MODELS.md`. App vẫn không yêu cầu quyền nào (đã gỡ quyền mạng và telemetry mà ONNX Runtime tự thêm). Chỉ build cho `arm64-v8a`.
- **Thêm từ đợt 10 (P2):** xoá phông trên máy: DSLR (độ sâu Depth Anything V2 Small, Apache-2.0, fp16, + mask chủ thể) hoặc cổ điển (chỉ mask), chạm để đổi điểm nét, vùng nét, mềm viền, 7 kiểu đốm sáng (điểm sáng nhỏ được vẽ thành đốm có hình), lấp nền sau chủ thể để không có quầng, cọ giữ nét / làm mờ. APK release ~120 MB.
- **Thêm từ đợt 11 (P2):** pipeline khuôn mặt (MediaPipe Tasks Vision 1.2.2 + Face Landmarker, Apache-2.0): làm đẹp tự động, làm mịn / đều màu / tông da, sáng mắt, quầng thâm, trắng răng, chỉnh dáng mặt (8 thanh), chọn mặt, áp cho tất cả, che mặt. Thống kê sử dụng mà MediaPipe định gửi qua Google Datatransport đã bị vô hiệu hoá trong manifest. APK release ~142 MB.
- **Thêm từ đợt 12 (P2):** trang điểm theo từng mặt: 6 bộ trang điểm, nền, son (lì / bóng / nhũ / ombré), má hồng, tạo khối, bắt sáng, lông mày, phấn mắt, kẻ mắt, mi, mí đôi, bọng mắt cười, đèn mắt, lens, nốt ruồi / tàn nhang; cọ trang điểm (màu, bắt sáng, tạo khối, tẩy, hạt nhũ). Không cần tải thêm model.
- **Thêm từ đợt 13 (P2):** tóc: tách tóc trên máy (MediaPipe Multiclass Selfie Segmentation, Apache-2.0, 16,4 MB), đổi màu tóc (một màu / chuyển màu chân → ngọn / cầu vồng), bóng tóc, cọ thêm / bớt tóc, thanh "Chân tóc".
- **Thêm từ đợt 14 (P2):** dáng người tự động (MediaPipe Pose Landmarker full, Apache-2.0, 9,4 MB): thon người, eo, chân, tay, ngực, hông, vai, cổ cao, đầu nhỏ theo khung xương, bảo vệ nền theo mask người; chân dài / cao lên qua dải kéo dài. APK release ~168 MB.
- **Thêm từ đợt 15 (P2, không cần model):** xoá mụn / nốt ruồi tự động (thành nét vá, hoàn tác được), rãnh cười, nếp quanh miệng, nếp nhăn, kết cấu da, 6 preset da, cọ che khuyết điểm.
- **Thêm từ đợt 16:** tách nền "Tự động" theo khuôn mặt, cọ nhanh, làm mượt biên, tinh chỉnh tóc, 6 kiểu viền + viền thứ hai, bóng lệch / mềm / đổi màu, "Thêm ảnh tách nền".
- **Thêm từ đợt 17:** xếp chồng tối đa 5 bộ lọc, cọ gỡ bộ lọc, giữ ảnh gốc cho chủ thể / nền, thanh bộ lọc trong từng vùng.
- **Thêm từ đợt 18:** giao diện tiếng Anh (theo hệ thống hoặc chọn trong Cài đặt) và giao diện sáng.
- **Thêm từ đợt 19 (P2):** chạm chọn vật trong công cụ Tách nền (MobileSAM, Apache-2.0, ~45 MB): chạm để chọn, chạm "Bớt" để bỏ bớt.
- **Thêm từ đợt 20:** model lớn thành gói nhập ngoài (APK release ~67 MB; app vẫn không có quyền mạng — tải trong trình duyệt rồi chọn file, app kiểm SHA-256), xoá vật thể bằng MI-GAN (MIT, 28 MB).
- **Thêm từ đợt 21:** siêu nét AI ×2 / ×4 khi lưu ảnh (Real-ESRGAN General x4v3, BSD-3-Clause, 5 MB, đóng gói sẵn).
- **Thêm từ đợt 22:** công cụ "Nét mặt AI" phục hồi khuôn mặt mờ (GFPGAN v1.4, gói nhập 325 MB), có thanh mức độ.
- **Nhóm công cụ và preset:** thanh công cụ hai tầng (Preset · Chân dung · Chỉnh · Bộ lọc · Tách & xoá · Chữ & vẽ · Biến dạng). Công cụ Preset: "Tự động" chọn và tinh chỉnh preset hợp với ảnh (có mặt, ảnh tối, phong cảnh…), 8 preset có sẵn, lưu preset từ ảnh đang sửa (màu, bộ lọc, hiệu ứng, làm đẹp + trang điểm khuôn mặt), chia sẻ file `.lumenpreset` qua Zalo / Drive… và nhận lại bằng cách mở file. Tab "Công thức" cũ trong Bộ lọc gộp vào đây.
- **Ghép tách nền và icon:** trang chủ có "Ghép tách nền" (chọn ảnh nền, rồi chọn ảnh có người: app tách người và dán lên nền, kéo / phóng / xoay ở Chữ & ảnh); "Ghép ảnh" cũ đổi tên thành "Bố cục". Trong Tách nền: Nền → **Ảnh** (thay nền bằng ảnh khác, phóng 1–4×, dịch ngang / dọc; ảnh nền nằm trong nháp), nút "Thêm ảnh tách nền" luôn hiện. Icon cho nhóm, công cụ và ô trang chủ: Material Icons (`material-icons-extended` 1.7.8, Apache-2.0, có sẵn trong app, không tải lúc chạy).
- **Ảnh demo và clipboard:** bộ lọc, hiệu ứng và preset có ảnh demo: app tự dựng bằng chính engine trên một ảnh vẹt CC0 gói kèm (`res/drawable-nodpi/demo_macaw.jpg`, 256 px, 26 KB; "Ara ararauna portrait Rhodes" của Jebulon, Wikimedia Commons, CC0), nên demo luôn đúng với hiệu ứng thật. Tách nền: nhấn giữ lên ảnh để copy chủ thể (PNG nền trong suốt) vào clipboard; nút "Dán từ clipboard" tách nền ảnh đã copy và ghép vào ảnh đang sửa.
- **Tự tải model:** gói model tự tải từ link chính thức đã ghim phiên bản (có thanh tiến độ, huỷ, kiểm SHA-256), thay cho tải bằng trình duyệt rồi nhập file. CI hằng tuần (`.github/workflows/model-packs.yml`) kiểm tra link còn đúng file và báo khi có model mới (mở issue).
- **Giao diện theo logo:** màu tím / cyan / hồng của logo cho cả chế độ sáng và tối (`ui/theme/LumenTheme.kt`); logo trong app đổi theo chế độ (`logo-light.png` khi sáng, `logo.png` khi tối); icon launcher cố định là bản tối.
- **Ghép ảnh** 2–9 ảnh
  - Khoảng 35 layout dạng cây chia ô; kéo chấm tròn để đổi kích thước ô.
  - Kéo/chụm để chỉnh ảnh trong ô.
  - Đổi tỉ lệ khung, khoảng cách, bo góc, màu nền.
  - Thay ảnh; giữ lâu một ô rồi kéo sang ô khác để đổi chỗ; xoay 90° và lật từng ô.
  - "Gợi ý" sắp lại danh sách bố cục theo tỉ lệ các ảnh đã chọn.
  - Chế độ nối dọc / nối ngang: ghép ảnh thành dải dài, mỗi ảnh giữ nguyên tỉ lệ; cạnh ngang tối đa 4000 px, cạnh dài tối đa 30.000 px.
- **Không phá huỷ ảnh gốc**
  - Mọi chỉnh sửa là dữ liệu JSON (`EditState` / `CollageState`).
  - Undo/redo; tự lưu nháp sau mỗi bước.
  - Màn hình chính có danh sách nháp, tổng dung lượng và nút "Dọn bộ nhớ" (xoá ảnh nguồn không còn nháp nào dùng).
  - Giữ lâu để chọn nhiều nháp: nhân bản (khi chọn 1) hoặc xoá.
  - Nháp hỏng không bị xoá mà được đổi tên thành `.json.bad` và báo trên màn hình chính.
- **Xuất ảnh**
  - Hộp thoại lưu: định dạng JPEG / PNG / WebP, chất lượng 70–100, kích thước cạnh dài (ảnh chỉnh: gốc / 4096 / 2048 / 1080; ảnh ghép: 2000 / 3000 / 4000 / 6000). Lưu vào `Ảnh/Lumen`.
  - Ảnh chỉnh: render lại ở độ phân giải gốc, tối đa `GL_MAX_TEXTURE_SIZE` và không quá 8192 px.

## Cấu trúc
```
app/src/main/java/app/lumen/editor/
  model/     EditState (+ SelectiveColor, LocalPoint), Layers (TextLayer, ImageLayer), CollageState, History
  data/      DraftStore (nháp, nhân bản, dọn ảnh mồ côi), ImageIO, CubeLut + LutStore (LUT người dùng),
             PresetStore (công thức + yêu thích)
  engine/    Shaders (1 pass "develop"), EditRenderer, PreviewView, Curves, Looks, Geometry
             (+ ánh xạ toạ độ ảnh ra ↔ ảnh nguồn), LocalMath, LayerMath, LayerRenderer (vẽ layer lên ảnh)
  collage/   CollageLayout, CollageTemplates, CollageRenderer, StitchLayout (nối dọc/ngang), TemplateRanking
  ui/        home/, editor/ (EditorScreen, CropOverlay, CurveEditor, tools/: một file cho mỗi tab công cụ), collage/
```

Thứ tự xử lý trong shader:

> hình học → khử sương → kết cấu / rõ nét / cấu trúc → làm nét → phơi sáng & cân bằng trắng (không gian tuyến tính) → mức đen/trắng → độ sáng → ánh sáng → tương phản → vùng tối/sáng → chỉnh cục bộ theo điểm → HSL → màu chọn lọc → độ rực/bão hoà → tách tông → đường cong → bộ lọc → phai màu → hạt → viền tối

Layer chữ/ảnh không đi qua shader: chúng được vẽ bằng `android.graphics.Canvas` lên ảnh đã render (xem trước, ảnh bìa và ảnh xuất dùng chung `LayerRenderer`).

Kết cấu, rõ nét, cấu trúc và khử sương cần ảnh đã làm mờ. Shader lấy ảnh mờ từ các mức mipmap của ảnh nguồn, chọn mức theo tỉ lệ cạnh ngắn, nên không cần pass riêng và kết quả xem trước giống khi xuất. Đổi lại, ở mức mạnh có thể thấy quầng quanh biên tương phản cao.

Xem trước và xuất ảnh dùng chung một shader, nên ảnh lưu ra giống hệt những gì thấy trên màn hình.

## Build
Yêu cầu: Android Studio (bản hỗ trợ AGP 9.5), JDK 17 trở lên, và Android SDK Platform 37.

1. Mở thư mục `lumen/` bằng Android Studio. Lần đầu nó sẽ tải Gradle 9.9.1 theo `gradle/wrapper/gradle-wrapper.properties` cùng các thư viện; sau bước này app không cần mạng nữa.
2. Bật USB debugging trên điện thoại, chọn cấu hình `app`, rồi bấm Run.
3. Bản release cho máy cá nhân được ký bằng debug key: `Build › Generate APK` (release).

### Build và test bằng dòng lệnh
`scripts/gradle.sh` đã đặt sẵn JDK, SDK và truststore (xem lý do bên dưới):

```bash
scripts/gradle.sh testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Unit test (JUnit 4, chạy trên JVM, không cần máy ảo) nằm trong `app/src/test/`.

Hoặc gọi Gradle trực tiếp:
Android SDK nằm ở `~/Library/Android/sdk` (platform `android-37.0`, build-tools 37.0.0, platform-tools), đường dẫn ghi trong `local.properties`.

```bash
export JAVA_HOME=~/.asdf/installs/java/temurin-25.0.4+101.0.LTS
./gradlew assembleDebug -Djavax.net.ssl.trustStore=../.certs/truststore.p12 -Djavax.net.ssl.trustStorePassword=changeit -Djavax.net.ssl.trustStoreType=PKCS12
```

Kết quả: `app/build/outputs/apk/debug/app-debug.apk` (khoảng 29 MB) và `apk/release/app-release.apk` (khoảng 2 MB sau R8, ký bằng debug key). Cài lên máy bằng `adb install -r <apk>`.

Chạy trên emulator: AVD `lumen37` (Pixel 7, API 37 arm64) đã tạo sẵn. Bật bằng `~/Library/Android/sdk/emulator/emulator -avd lumen37`.

Mạng có kiểm tra HTTPS (Cloudflare Zero Trust của công ty): Gradle cần truststore có CA đó (`systemProp.javax.net.ssl.trustStore` trong `~/.gradle/gradle.properties`). Bản **debug** (`app.lumen.editor.debug`, tên "Lumen debug", cài song song với bản release) tin thêm CA người dùng cài trên máy, để thử tải model trên emulator sau proxy; bản release chỉ tin CA hệ thống.

Ba tham số `-Djavax.net.ssl.*` là bắt buộc trên máy này vì hai lý do:
- Mạng đi qua Cloudflare Gateway, nên JDK cần thêm CA của Gateway. File `../.certs/truststore.p12` gồm cacerts của JDK cộng với CA đó.
- `~/.gradle/gradle.properties` đang trỏ tới truststore `Tool/booking/.certs/truststore.jks`, file này không còn tồn tại.

## Phiên bản (chốt ngày 19/11/2026)
Gradle 9.9.1 · AGP 9.5.1 (Kotlin tích hợp sẵn) · Kotlin/Compose compiler 2.4.21 · Compose BOM 2026.09.00 · minSdk 29 · target/compileSdk 37.

## Chưa làm / bước tiếp theo
- **Trạng thái kiểm thử** (21/11/2026, sau đợt 22): 665 unit test pass; `lintDebug` không có lỗi; `assembleDebug` và `assembleRelease` không có cảnh báo Kotlin. Đã chạy tay trên emulator Pixel 7 / API 37; chưa thử trên máy thật. Chi tiết từng mục, phần chưa thử và hạn chế: [../spec/STATUS.md](../spec/STATUS.md).
- **P2 còn lại:** trang điểm (dùng pipeline mặt), chạm chọn vật (cần MobileSAM).
- **Xuất ảnh** render một lần, tối đa `GL_MAX_TEXTURE_SIZE` và 8192 px; không chia tile.
- **Chỉnh thẳng** tự đặt lại vùng cắt về khung lớn nhất không có viền đen; chưa giữ được vùng cắt người dùng đã chọn.
- **AI (P2/P3)**: pipeline mặt, tách nền, xoá phông, làm mịn da, xoá vật thể — xem `../spec/11-ai-models.md`. Cần tải model.
