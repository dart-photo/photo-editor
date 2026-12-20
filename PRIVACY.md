# Chính sách quyền riêng tư — Dart PhotoEditor

Cập nhật lần cuối: 2026-12-20

**Dart PhotoEditor** ("ứng dụng") được thiết kế ưu tiên quyền riêng tư: **toàn bộ quá trình chỉnh ảnh, làm đẹp, ghép ảnh và suy luận AI đều chạy trực tiếp trên thiết bị của bạn**.

## 1. Dữ liệu chúng tôi thu thập
**Không có.** Ứng dụng:
- Không thu thập, lưu trữ hay gửi thông tin cá nhân lên máy chủ bên ngoài.
- Không chứa quảng cáo, không theo dõi hành vi người dùng, không tích hợp SDK phân tích/telemetry (telemetry của ONNX Runtime và Google Datatransport đã được gỡ bỏ trong `AndroidManifest.xml`).
- Không yêu cầu tạo tài khoản hay đăng nhập.

## 2. Quyền ứng dụng sử dụng
| Quyền | Mục đích |
|---|---|
| `CAMERA` | Chỉ được yêu cầu khi bạn mở màn hình Máy ảnh để chụp ảnh và xem trước bộ lọc/bố cục trực tiếp. Dữ liệu khung hình chỉ xử lý tạm thời trong bộ nhớ máy và không gửi đi đâu. |
| `INTERNET` | Chỉ dùng để tải các gói mô hình AI/sticker khi bạn chủ động yêu cầu, từ các URL cố định. Mỗi tệp đều được kiểm tra mã băm SHA-256 trước khi cài đặt. |

Ảnh đầu vào được chọn qua trình chọn ảnh hệ thống / ứng dụng Thư viện, ảnh đầu ra được lưu qua `MediaStore` — ứng dụng không cần quyền đọc toàn bộ bộ nhớ.

## 3. Lưu trữ cục bộ & Xoá dữ liệu
- Bản nháp chỉnh sửa, preset và mô hình AI đã tải chỉ nằm trong vùng lưu trữ riêng của ứng dụng trên máy bạn.
- Bạn có thể dọn bản nháp hoặc xoá từng / toàn bộ mô hình AI bất kỳ lúc nào trong **Cài đặt**, hoặc gỡ cài đặt ứng dụng để xoá sạch toàn bộ dữ liệu.

## 4. Liên hệ
Nếu bạn có câu hỏi về chính sách này, vui lòng mở issue tại: https://github.com/dart-photo/photo-editor/issues

---

# Privacy Policy — Dart PhotoEditor

Last updated: 2026-12-20

**Dart PhotoEditor** ("the App") is built for privacy: **all photo editing, portrait retouching, collages, and AI inference run entirely on your device**.

## 1. Data We Collect
**None.** The App:
- Does not collect, store, or transmit personal data or photos to any external server.
- Contains no ads, no user tracking, and no analytics/telemetry SDKs (ONNX Runtime and Google Datatransport telemetry components are explicitly removed in `AndroidManifest.xml`).
- Requires no account or sign-in.

## 2. Permissions
| Permission | Purpose |
|---|---|
| `CAMERA` | Requested only when you open the Camera screen for live preview, filters, and composition coaching. Frames are processed strictly in memory on-device. |
| `INTERNET` | Used solely to download optional AI model/sticker packs requested by you from pinned URLs, verified by SHA-256 before installation. |

Photos enter through the system Photo Picker / Gallery app and export via `MediaStore`.

## 3. Local Storage & Deletion
- Drafts, presets, and downloaded AI models stay inside the App's private local storage.
- You can clear drafts or delete downloaded models anytime in **Settings**, or uninstall the App to remove all data.

## 4. Contact
For questions about this policy, please open an issue at: https://github.com/dart-photo/photo-editor/issues
