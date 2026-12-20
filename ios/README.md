# Dart PhotoEditor — iOS Scaffold (SwiftPM + SwiftUI)

Khung khởi tạo cho bản **iOS (iOS 16+)** tái sử dụng các thuật toán lõi và mô hình AI của dự án Android:

## Cấu trúc
- `Package.swift` — Swift Package chứa lõi thuần Swift `DartPhotoCore` + test `DartPhotoCoreTests` (chạy kiểm thử ngay bằng `swift test` trên macOS).
- `Sources/DartPhotoCore/`
  - `StrokeMath.swift` — toán nét cọ mượt, không phóng to cọ khi zoom (`1×–8×`).
  - `ViewZoom.swift` — quản lý khung zoom & pan xem trước.
  - `CompositionCoach.swift` — phân loại cảnh (Chân dung / Phong cảnh / Chủ thể), thước cân bằng chân trời, 2 vòng tròn khớp nhau kiểu Huawei và gợi ý look **Master AI**.
- `App/` — bộ giao diện khởi đầu bằng **SwiftUI** (`DartPhotoApp.swift`, `CompositionMaskView.swift`).

## Kiểm thử lõi trên macOS (không cần mở Xcode)
```bash
cd ios
swift test
```

## Mở bằng Xcode để build cho iPhone / Simulator
1. Cài **Xcode** từ Mac App Store.
2. Tạo một iOS App target mới (SwiftUI, iOS 16+).
3. Kéo thư mục `ios/` vào làm Local Swift Package (`DartPhotoCore`) và thêm 2 file trong `ios/App/`.
4. Tích hợp thêm:
   - `AVFoundation` (thay CameraX)
   - `CoreMotion` (`CMMotionManager` thay `SensorManager`)
   - `Metal` / `CoreImage` (thay OpenGL ES 3.0)
   - `onnxruntime-objc` / `CoreML` (dùng lại trực tiếp các file `.onnx` trong `app/src/main/assets/models/`).
