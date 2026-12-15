# Dart PhotoEditor

Tên dưới icon launcher là "Dart Photo" (ngắn cho vừa launcher); trong app vẫn hiện đủ tên "Dart PhotoEditor".

App chỉnh ảnh, làm đẹp chân dung và ghép ảnh cho Android. Phiên bản **0.6.2** (versionCode 13).

- **Xử lý ngay trên máy:** ảnh vào qua Photo Picker của hệ thống, ra qua MediaStore, không gửi đi đâu.
- **Quyền:** `INTERNET` chỉ để tải gói model AI khi bạn cần (link cố định, kiểm SHA-256 trước khi cài); `CAMERA` chỉ xin khi bạn mở màn Máy ảnh, khung hình xử lý ngay trên máy. Không quảng cáo, không thu thập dữ liệu, không giới hạn hay trả phí.
- **Viết mới hoàn toàn:** thiết kế dựa trên [xingtu-feature-research.md](../xingtu-feature-research.md); toàn bộ code, shader, bộ lọc, model và layout đều viết mới hoặc lấy từ nguồn mở có giấy phép rõ ràng (xem [Giấy phép](#giấy-phép-và-nguồn)).

Kotlin + Jetpack Compose (Material 3), engine OpenGL ES 3.0, ONNX Runtime và MediaPipe cho AI. minSdk 29, chỉ build `arm64-v8a`.

## Tính năng

### Trang chủ
Gọn trong một màn hình, chạy theo giao diện sáng / tối và tiếng Việt / tiếng Anh:
- **Thanh trên:** logo, chữ Dart PhotoEditor, nút Cài đặt (icon).
- **Chọn ảnh:** mỗi lần chọn ảnh (trang chủ, bố cục, các công cụ trong màn sửa) mở thẳng **app Thư viện của máy** (Samsung, Xiaomi, Oppo / Realme / OnePlus, Vivo, Huawei, Honor…), không qua Google Photos hay trình chọn file, nên không lẫn ảnh trên mây hay ảnh rác của các app khác. Máy không có app Thư viện riêng (Pixel…) thì dùng Photo Picker của hệ thống. Ảnh được chép vào app ngay, không cần quyền đọc bộ nhớ.
- **Ba thẻ lớn:** **Chỉnh ảnh**, **Làm đẹp** (chọn ảnh rồi mở thẳng công cụ Khuôn mặt), **Bố cục** (ghép 2–9 ảnh).
- **Công cụ:** hàng icon tròn vuốt ngang: **Máy ảnh** (xem trực tiếp: 5 thẻ Làm đẹp (làm mịn, sáng da), Preset (8 có sẵn và các preset ảnh bạn đã lưu ở "Của tôi", có thanh **độ mạnh**), Bộ lọc (19, có Phim ấm, Phim xanh, Hàn Quốc, Hoàng hôn…, và các bộ lọc .cube bạn đã nhập, có thanh **độ mạnh**), Vui nhộn (kính vạn hoa, VHS, truyện tranh, giữ một màu, neon, glitch, pixel…, và hiệu ứng khuôn mặt **Em bé** (mắt to, mũi và cằm nhỏ, má bầu, da mịn, má hồng) / **Già đi** (mắt nhỏ, hàm rộng, nếp nhăn trán, chân chim, rãnh cười, đồi mồi, màu da già) chạy trực tiếp theo khuôn mặt) và **Sticker bám mặt** (tách từ ảnh thật CC0 / phạm vi công cộng: tai mèo, tai thỏ, tai cún và mũi cún, vương miện pha lê, kính râm, vòng hoa thật, má hồng; tải một lần 3,2 MB từ release của repo model, bám theo tối đa 3 khuôn mặt); Preset, Bộ lọc và Vui nhộn có ảnh mẫu con vẹt cho từng lựa chọn; **Gợi ý dáng** (nhận diện dáng người trực tiếp bằng MediaPipe Pose, tải một lần 9 MB, dùng chung với công cụ Dáng người: lưới 1/3, khung xương, và tối đa hai gợi ý như chừa khoảng trên đầu, đừng cắt ngang đầu gối / eo / bàn chân, hạ máy ngang hông cho chân dài, giữ máy thẳng, đưa mắt lên đường 1/3, xoay người 3/4; viền xanh và "Đẹp rồi, chụp thôi!" khi bố cục đã ổn); tỉ lệ 3:4 / 1:1 / 9:16 / đầy; hẹn giờ 3 / 10 giây; **chụp 4 ô** (4 ảnh đã áp hiệu ứng, ghép 2×2). Chụp thường mở thẳng màn sửa với mọi thứ chỉnh lại được: màu thành thông số, làm đẹp và Em bé / Già đi thành chỉnh sửa khuôn mặt, nếp nhăn và sticker thành lớp ảnh; camera trước hiện như gương), **Ghép tách nền** (chọn ảnh nền, rồi chọn ảnh có người: app tách người và dán lên nền), **Bầu trời** (chọn ảnh rồi mở thẳng công cụ thay trời), **Ảnh thẻ**, **Sửa hàng loạt** (áp một preset cho nhiều ảnh, có thể cho cả lô theo tông ảnh đầu tiên, tách nền cả lô: PNG trong suốt hoặc nền trắng / xám, và đóng watermark đã lưu lên mọi ảnh), Trang điểm, Tóc, Dáng người, Cắt, Chỉnh, Bộ lọc, Màu, Cục bộ, Chữ & ảnh, Vẽ, Đường cong, Xoá vật thể, Tách nền, Meme (chọn 1–9 ảnh, mở thẳng màn ghép ở chế độ Meme với mẫu chữ trên – dưới), **Ghép ảnh chụp màn hình** (chọn 2–9 ảnh chụp màn hình, mở ghép dọc đã tự cắt phần trùng), **Trình chiếu** (2–20 ảnh thành video MP4 hoặc GIF, có thể ghép nhạc và đổi ảnh theo nhịp). Công cụ sửa ảnh: chọn ảnh rồi mở thẳng công cụ đó.
- **Ảnh thẻ:** chọn một ảnh chân dung và quy cách (2×3, 3×4, 4×6 cm, hộ chiếu VN 4×6, visa Mỹ 2×2 in, Schengen 3,5×4,5, Trung Quốc 33×48, Nhật 45×45, hoặc tự nhập mm; 300 DPI). App tách người, đổi nền (trắng / xanh / đỏ / xám và vài màu khác), tự căn: đầu chiếm đúng tỉ lệ chiều cao, mắt nằm trên đường mắt, xoay cho hai mắt ngang; chỉnh cỡ đầu và dịch lên / xuống. Làm đẹp nhẹ (chỉ da, có kiểu nam). Kiểm tra: một khuôn mặt, nhìn thẳng, đầu thẳng, hai mắt mở, đủ sáng, đầu nằm trọn khung. Lưu ảnh đơn (JPEG ghi sẵn DPI) hoặc bản in 10×15 (4×6 in) xếp nhiều ảnh có đường cắt. Quy cách là gợi ý; cần kiểm tra yêu cầu chính thức.
- **Nháp gần đây:** hàng ảnh nhỏ (8 nháp mới nhất), chạm để mở tiếp. **Xem tất cả** mở màn **Bản nháp**:
  - Mọi chỉnh sửa tự lưu.
  - Giữ lâu để chọn nhiều: nhân bản, xoá.
  - "Dọn bộ nhớ" xoá các ảnh nguồn không còn nháp nào dùng.
  - Nháp hỏng được giữ lại dưới tên `.json.bad` và báo trên trang chủ và màn Bản nháp.

### Màn sửa ảnh
Thanh công cụ hai tầng: hàng dưới là **nhóm**, hàng trên là các **công cụ** của nhóm đang chọn, đều có icon. Giữ tay trên ảnh để so với ảnh gốc. Có undo/redo, chép / dán chỉnh sửa sang ảnh khác, histogram.
Ở các công cụ chỉnh sửa (khuôn mặt, trang điểm, tóc, dáng, tách nền, xoá phông, xoá vật thể, xoá chữ, sao chép, cục bộ, theo vùng, chữ & ảnh, vẽ, che, biến dạng, kéo dài, ánh sáng) có thể **phóng to / thu nhỏ ảnh**: chụm hai ngón (đến 8×), kéo hai ngón để di chuyển, hoặc nút ＋ / − / ⤢ (vừa màn hình) ở góc ảnh; một ngón vẫn để tô / xoá. Các công cụ chỉnh màu giữ ảnh vừa màn hình.

**Preset**
- **Tự động:** phân tích ảnh trên máy (có mặt không, sáng hay tối, có phải phong cảnh), chọn preset hợp rồi chỉnh thêm độ sáng cho đúng ảnh.
- **8 preset có sẵn:** Chân dung tự nhiên, Da sáng, Trong trẻo, Phong cảnh, Đêm, Phim, Cổ điển, Đen trắng.
- **Lưu preset:** lưu màu, đường cong, bộ lọc, hiệu ứng, cùng phần làm đẹp và trang điểm khuôn mặt. Phần mặt sẽ áp cho mọi khuôn mặt ở ảnh sau.
- **Chia sẻ:** giữ lâu một preset để gửi file `.lumenpreset` qua Zalo, Messenger, Drive…; người nhận mở file là Dart PhotoEditor hỏi "Thêm preset?". Có cả nút "Nhập từ file".
- Mỗi preset có ảnh demo.

**Chân dung**
- **Khuôn mặt:** mở công cụ là app tự nhận diện mặt; nhiều mặt thì chọn từng mặt hoặc "Áp cho tất cả".
  - Tự động: một thanh làm đẹp; công tắc chế độ nam (làm mịn ít hơn, giữ râu, trang điểm chỉ còn nền, tạo khối, lông mày).
  - Da: làm mịn, đều màu, tông da, kết cấu, 6 preset da, giảm bóng dầu một chạm.
  - Mụn & nếp: xoá mụn / nốt ruồi tự động, rãnh cười, nếp quanh miệng, nếp nhăn, nếp cổ, cọ che khuyết điểm.
  - Mắt & răng: sáng mắt, quầng thâm, bọng mắt, rãnh lệ, trắng răng, sửa mắt đỏ một chạm, **bỏ loá kính** một chạm (vùng tròng kính ước lượng từ mắt và lông mày; chỗ loá trắng được lấp bằng MI-GAN, mắt giữ nguyên).
  - Dáng mặt: 5 dáng mặt mẫu (Trái xoan, V, Tròn nhỏ, Thanh tú, Tự nhiên); thon mặt, xương hàm, cằm, trán, mắt to, khoảng cách mắt, mũi, miệng, chân tóc, cân đối.
  - Làm đầy & nâng: làm đầy, nâng mặt, má táo, đầy trán, nọng cằm.
  - Che mặt.
- **Trang điểm** theo từng mặt:
  - 9 bộ trang điểm có sẵn, gồm các trend **Nhũ hồng**, **Kim tuyến** và **Douyin lấp lánh**.
  - Kiểu hoàn thiện mới: **kim tuyến** (hạt nhũ to nhiều màu, có tia sao lấp lánh) và **nhũ ngọc trai hồng** cho son, phấn mắt, highlight và bọng mắt (kim tuyến bọng mắt kiểu Douyin).
  - Từng món: nền, son (lì / bóng / nhũ / ombré), má hồng, tạo khối, bắt sáng, lông mày, phấn mắt, kẻ mắt, mi, mí đôi, bọng mắt cười, đèn mắt, lens, nốt ruồi / tàn nhang.
  - Cọ trang điểm.
  - Bắt chước trang điểm: chọn ảnh mẫu có mặt người, app lấy màu son, má, phấn mắt, lông mày và gán cho mặt đang chọn.
- **Tóc:** tách tóc tự động; đổi màu (một màu / chuyển màu chân → ngọn / cầu vồng), bóng tóc, cọ thêm / bớt tóc.
  - Kiểu tóc không sinh ảnh: xoăn (sóng dọc tóc kèm bóng sáng theo sóng), phồng, duỗi (làm phẳng viền), có thanh mức; mặt và nền xa tóc đứng yên.
  - Làm mượt tóc theo hướng sợi; xoá tóc con quanh viền tóc (MI-GAN, gói Xoá vật thể).
  - Cọ mọc tóc: tô lên chỗ thưa, app vẽ sợi cùng màu và hướng với tóc gần đó.
- **Dáng người:** nhận diện khung xương; thon người, eo, chân, **chân thẳng** (kéo gối về đường hông – mắt cá), tay, ngực, hông, vai, cổ, đầu nhỏ, chân dài / cao lên. Nền quanh người được giữ không cong.
  - **Mịn da thân:** làm mịn da tay, chân, cổ (lớp "da thân" của Multiclass Selfie, gói Tóc) và vá đốm tối trên da; mặt không bị đụng.
  - **Cọ xoá xăm:** tô lên hình xăm rồi xoá (MI-GAN).
- **Nét mặt AI:** phục hồi khuôn mặt mờ hoặc ảnh cũ (GFPGAN), có thanh mức độ.

**Chỉnh**
- **Cắt:** tỉ lệ tự do / Gốc / 1:1 / 4:5 / 3:4 / 9:16 / 16:9; xoay 90°, lật, chỉnh thẳng ±45°, phối cảnh ngang / dọc.
- **Chỉnh:** 21 thanh chia 4 nhóm, có nút "Tự động" và nút "Sửa thiếu sáng / HDR" (một chạm cho ảnh tối, ảnh đêm, ảnh ngược sáng).
  - Khử nhiễu: Tắt / Thấp / Vừa / Cao, giảm nhiễu hạt và nhiễu màu mà giữ biên; ảnh xuất được khử nhiễu ở đúng độ phân giải gốc.
  - Ánh sáng: phơi sáng, độ sáng, ánh sáng, tương phản, vùng sáng, vùng tối, trắng, đen, tông cục bộ.
  - Màu: nhiệt độ, sắc thái, độ rực, bão hoà.
  - Chi tiết: kết cấu, rõ nét, cấu trúc, làm nét, khử sương.
  - Hiệu ứng: phai màu, hạt, viền tối có hình dạng.
- **Đường cong** RGB / R / G / B.
- **Màu:** HSL 8 dải, tách tông, bánh xe màu ba vùng.
- **Màu chọn lọc:** ống hút chọn một màu trên ảnh rồi chỉnh riêng dải màu đó.
- **Cục bộ:** tối đa 8 điểm chỉnh riêng, bám theo ảnh khi cắt hoặc xoay.
- **Ảnh cũ:**
  - **Tô màu** ảnh đen trắng bằng DDColor (gói Tô màu ảnh, 135 MB), có thanh độ đậm màu; ảnh xem trước và ảnh lưu dùng cùng một bản đồ màu ghép với độ sáng ở đúng độ phân giải. Giữ tay trên ảnh để xem bản chưa tô.
  - **Xoá bụi, vết xước:** tìm đốm bụi và vết xước sáng trên toàn ảnh; đốm nhỏ được vá, vết xước dài được lấp bằng MI-GAN. Đường tối dài (tóc, dây điện) được giữ, đốm sáng trong mắt cũng vậy.

**Bộ lọc**
- **Bộ lọc:** 8 bộ lọc tự viết (mỗi bộ là LUT 33³), nhập LUT `.cube` của bạn, Yêu thích, xếp chồng tối đa 5 bộ lọc, cọ gỡ bộ lọc, giữ ảnh gốc cho chủ thể hoặc nền. Mỗi bộ lọc có ảnh demo.
- **Khớp màu theo ảnh mẫu:** chọn một ảnh mẫu, ảnh đang sửa mang tông màu của ảnh đó (có thanh mức độ); "Trích bộ lọc" lưu tông đó vào mục Của tôi để dùng lại.
- **Hiệu ứng:** 7 hiệu ứng nghệ thuật: hai màu, chấm in, nhiễu sóng, áp phích, phác thảo, điểm ảnh, đối xứng. Mỗi hiệu ứng có ảnh demo.
- **Hiệu ứng sáng:** tia sáng, ánh sáng không khí, điểm sáng, rò sáng, **Flash AI** (làm sáng người như có đèn flash, nền tối dần theo khoảng cách).
- **Ống kính:** sửa méo.
- **Khung:** tỉ lệ, lề, bo góc, nền màu / chuyển màu / ảnh mờ, bóng, khung "Gương" / "Kéo biên"; 12 khung trang trí vẽ bằng vector (Polaroid, phim, tem, viền hoa, vỏ sò, viền kép, đường may, băng dính, góc cổ điển, tim, chấm bi, giấy xé).
- **Vùng:** mask cục bộ hình tròn, tuyến tính hoặc cọ, mỗi vùng có 8 thanh chỉnh và bộ lọc riêng.
- **Bầu trời:** thay trời trắng / nhạt bằng trời đẹp. Chọn một trong 8 trời có sẵn (trời xanh, mây trắng, mây bông, mây kịch tính, hoàng hôn, chạng vạng, giờ xanh, đêm sao) hoặc **Ảnh của bạn**: app tự tìm phần trời bằng model DeepLab có sẵn trong app (không cần mạng), làm mịn viền theo chi tiết ảnh (cây, mái nhà, tóc), rồi **tự khớp màu** cảnh vật với trời mới: cân bằng trắng theo màu chân trời, sáng / tối theo độ sáng của trời, giảm bão hoà khi trời tối, chút sương mù ở chân trời và ánh sáng hắt lên mép cảnh vật. Chỉnh thêm bằng **Khớp màu**, **Phóng to**, **Ngang**, **Dọc**, **Mềm viền**, **Lật ngang**; cọ **Thêm trời / Bớt trời** sửa viền (có **Xoá nét cọ**); giữ tay trên ảnh để so với ảnh gốc. Trời mới nhận luôn màu, bộ lọc và hiệu ứng của ảnh, và đi theo cắt / biến dạng. **Màu trời** (Trời xanh, Mây kịch tính, Hoàng hôn, Giờ xanh, Đêm sao) tô màu trời mới; khi không thay trời, chúng chỉnh chính bầu trời của ảnh như trước (tìm trời bằng Depth Anything). Ảnh không có trời thì app báo "Không tìm thấy bầu trời trong ảnh"

**Tách & xoá**
- **Tách nền:**
  - Cách tách: Tự động (theo khuôn mặt), Chủ thể, Chân dung, Chạm chọn (chạm vào vật để chọn hoặc bỏ bớt).
  - Tinh chỉnh: cọ thêm / bớt / cọ nhanh, đảo vùng, mềm biên, nở / co, làm mượt biên, tinh chỉnh tóc.
  - Nền: giữ nguyên / **ảnh khác** (phóng 1–4×, dịch ngang / dọc) / trong suốt / màu / chuyển màu / làm mờ.
  - Viền (6 kiểu + viền thứ hai) và bóng (lệch, mềm, đổi màu).
  - "Thành sticker" và "Thêm ảnh tách nền" (tách người từ ảnh khác rồi ghép vào). Ảnh đã thêm chỉnh ngay trong Tách nền: **Dời & phóng to** (kéo, chụm hai ngón để phóng to / thu nhỏ, xoay hai ngón) và **Tẩy** (tô để xoá bớt chi tiết, chỉnh cỡ cọ; nét tẩy lưu trong nháp, hoàn tác được, ảnh gốc không bị sửa), **Màu** (khớp màu với vùng ảnh nền quanh chỗ dán, chỉnh mức khớp, sáng, ấm / lạnh; cũng có trong lớp ảnh của Chữ & ảnh).
  - **Sản phẩm / Nhiều nền:** chủ thể đặt giữa khung vuông (lề 8 %), bóng dưới chân; xem cùng lúc nền trắng / xám / studio / ấm / mát / trong suốt và lưu những nền đã chọn.
  - **Clipboard:** nhấn giữ lên ảnh để copy chủ thể (PNG nền trong suốt) vào clipboard; nút "Dán từ clipboard" tách nền ảnh vừa copy rồi ghép vào.
- **Xoá phông:** kiểu DSLR (theo độ sâu ảnh) hoặc cổ điển; chạm để đổi điểm nét, 7 kiểu đốm sáng, cọ giữ nét / làm mờ.
- **Xoá vật thể:** tô lên vật, hoặc chạm để chọn cả vật (MobileSAM), hoặc "Tìm người phía sau" để tự chọn người qua đường; AI lấp lại vùng trống cho liền với nền.
- **Chữ** (PP-OCRv5):
  - **Xoá mọi chữ:** tìm mọi dòng chữ, watermark rồi lấp bằng MI-GAN; chạy lại thì thay lần xoá trước.
  - **Trích chữ:** đọc chữ trong ảnh, hiện để chọn và chép vào clipboard.
  - **Sửa chữ:** chạm một dòng chữ, sửa nội dung; app xoá dòng cũ và đặt layer chữ mới cùng chỗ, cùng cỡ, cùng màu.
  - **Chỉ đọc đúng chữ Latin:** bộ nhận dạng thiếu 90 chữ tiếng Việt có dấu thanh (ạ, ả, ế, ộ…), nên trích / sửa chữ tiếng Việt có dấu sẽ ra sai. Xoá chữ thì dùng được với mọi chữ.
- **Sao chép / vá.**

**Chữ & vẽ**
- **Chữ & ảnh:**
  - Layer chữ: **22 font** (3 font hệ thống + 19 font tiếng Việt đầy đủ dấu: Be Vietnam Pro, Montserrat, Nunito, Lexend, Quicksand, Chakra Petch, Playfair Display, Lora, Charm, Oswald, Anton, Bungee, Lobster, Pattaya, Pacifico, Dancing Script, Itim, Mali, Sriracha; chọn theo nhóm Hiện đại / Thanh lịch / Nổi bật / Viết tay, tên font hiện bằng chính font đó), kiểu chữ mẫu, giãn chữ, giãn dòng, viền, bóng, nền.
  - **Bố cục chữ:** 12 mẫu phối nhiều lớp chữ (Bìa tạp chí, Chào hè, Giảm giá, Trích dẫn, Sinh nhật, Du lịch, Tối giản, Neon, Cảm ơn, Món ngon, Dễ thương, Tin nóng); thêm một chạm, mỗi dòng vẫn là lớp chữ sửa được.
  - Layer ảnh, hình khối, 12 sticker vector và sticker của bạn.
  - 7 chế độ hoà trộn, mask cho layer, watermark lặp.
  - **Nổi lên / Chìm xuống:** chọn một lớp là thấy ngay hai nút và vị trí "Lớp 2/5 (1 = trên cùng)"; cũng có trong Tách nền → Ảnh đã thêm và trong Ghép ảnh tự do (chạm để chọn ảnh, không còn tự đưa lên trên).
  - **Sau chủ thể:** chữ / ảnh / hình khối nằm sau người (tự tách nền nếu chưa có).
  - **Viền sticker:** viền theo đường bao trong suốt của layer ảnh, chỉnh độ rộng và màu.
  - **Bong bóng thoại:** 6 dáng khung (bo tròn, bầu dục, vuông, mây, hét, suy nghĩ) có đuôi chỉnh được, và mũi tên chú thích; chữ cong theo cung; phát sáng quanh chữ.
  - **Kính lúp:** vòng tròn phóng to 1,5–4× một vùng ảnh, đặt ở chỗ khác, có viền và đường nối về vùng gốc.
  - **Watermark của tôi:** lưu nhiều watermark (chữ, logo, góc, độ trong), chèn bằng một chạm; dùng được cho cả lô trong Sửa hàng loạt.
  - **Mã QR:** tạo mã QR từ chữ / link (tự viết theo ISO/IEC 18004, tối đa 213 byte), chọn màu mã và màu nền, chèn thành layer ảnh.
  - Kéo để dời, chụm để phóng / xoay.
- **Vẽ:** nét thường, neon, nét đứt, tẩy, **cọ hoạ tiết** (rải tim, sao, hoa, chấm sáng, bong bóng, ruy băng dọc nét; chỉnh cỡ, khoảng cách, xoay ngẫu nhiên).
- **Che:** cọ ô vuông hoặc làm mờ; kéo khung chữ nhật để che; "Che mặt tự động" (mọi mặt hoặc trừ mặt lớn nhất).

**Biến dạng:** hoá lỏng, chỉnh dáng theo vùng elip, kéo dài một dải.

### Bố cục (ghép nhiều ảnh)
- **Lưới:** 2–9 ảnh, khoảng 35 bố cục dạng cây chia ô cộng ô đa giác. Kéo để đổi cỡ ô, đổi chỗ ảnh, xoay / lật từng ô. Nút "Gợi ý" xếp bố cục theo tỉ lệ các ảnh. Lưu được mẫu bố cục của bạn.
- **Ghép dài:** nối dọc / nối ngang, kiểu phụ đề phim. **Tự cắt phần trùng (ảnh chụp màn hình):** bỏ thanh trạng thái / điều hướng giống nhau ở mọi ảnh và đoạn lặp giữa hai ảnh liền nhau (so khớp hàng), nối thành một ảnh dài liền mạch.
- **Tự do:** ảnh nghiêng, viền trắng, bóng đổ.
- **Meme:** 14 mẫu chế meme (chữ trên – dưới, chú thích nền trắng, "Không ai: / Tôi:", khung đen + tiêu đề, hai lựa chọn, bốn cấp độ, kỳ vọng – thực tế, đối đầu VS, gắn nhãn, bài đăng mạng xã hội, truyện 3 khung, bốn ô phản ứng, bảng tính cách 3×3, hai nút khó chọn); chạm vào chữ để sửa nội dung, cỡ, màu, viền; chữ tự co cho vừa ô.
- **Poster:** 10 mẫu poster tự thiết kế (du lịch, sinh nhật, giảm giá, trích dẫn, đám cưới, kỷ niệm, sự kiện, tối giản, món ăn, bìa tạp chí) gồm ô ảnh (chữ nhật, bo góc, tròn, vòm), chữ và hình trang trí; chạm vào chữ để sửa, thay ảnh ở thẻ Ảnh; "Lưu thành mẫu của tôi" giữ cả chữ đã sửa.

### Trình chiếu
Làm video ngắn để đăng mạng xã hội, không cần biết dựng phim:
- Ghép 2–20 ảnh thành **video MP4** (H.264, 720p / 1080p, 30 hình/giây) hoặc **GIF động** (320 / 480 px, 10 hình/giây, khuếch tán màu tuỳ chọn).
- **Độ dài video:** 15 giây, 30 giây hoặc 1 phút; app tự chia ảnh cho vừa. Tỉ lệ 16:9, 9:16, 1:1, 4:5; đổi thứ tự, bỏ ảnh; xem trước chạy lặp, phóng to / thu nhỏ được.
- **Không có nhạc:** chuyển cảnh mờ dần, trượt hoặc zoom Ken Burns.
- **Có nhạc (kiểu CapCut):** chọn **một file nhạc** trong máy (MP3, M4A, OGG, FLAC, WAV…). App đọc bài một lần và bắt nhịp 4 phút đầu bằng mô hình **Beat This!** (CPJKU, MIT, tải một lần 3,5 MB, chạy offline). **Chọn đoạn nhạc:** một khung dài đúng bằng video, kéo dạng sóng bên dưới để chọn đoạn; chấm là beat (chấm to là nhịp mạnh), vạch là chỗ đổi ảnh, kèm BPM của đoạn. Ảnh đổi đúng beat và video kết thúc ở beat gần độ dài đã chọn nhất. Hiệu ứng nhịp: Tổng hợp, Zoom giật, Rung, Glitch (tách màu RGB), Chớp sáng, Chỉ cắt. Xem trước phát đúng đoạn nhạc; video MP4 có tiếng (AAC, vào nhỏ dần 0,3 giây nếu đoạn bắt đầu giữa bài, nhỏ dần 1 giây cuối). GIF không có tiếng nhưng vẫn đổi ảnh theo nhịp.
- **Preset trình chiếu** (quản lý như preset ảnh): 9 preset có sẵn (Giật theo nhạc, Quẩy, Glitch, Chớp nháy, Story 4:5, Du lịch, Kỷ niệm, Điện ảnh, Nhẹ nhàng), mỗi preset đặt chuyển cảnh, độ dài video, hiệu ứng nhịp và tỉ lệ khung. "Lưu preset" giữ kiểu đang chỉnh vào "Của tôi"; giữ một preset để chia sẻ thành file hoặc xoá; "Nhập từ file" thêm preset người khác gửi.
- Video lưu vào `Phim/Dart PhotoEditor`, GIF vào `Ảnh/Dart PhotoEditor`.

### Lưu ảnh
- **Định dạng:** JPEG / PNG / WebP, chất lượng 70–100, kích thước cạnh dài (gốc / 4096 / 2048 / 1080). Ảnh lưu vào `Ảnh/Dart PhotoEditor`.
- **Chất lượng:** ảnh được render lại ở độ phân giải gốc (tối đa 8192 px). Xem trước và ảnh xuất dùng chung một shader, nên giống hệt nhau.
- **Kích thước tuỳ chỉnh (màn sửa ảnh):** rộng × cao theo px, mm hoặc cm với DPI, khoá tỉ lệ; ô "Dung lượng tối đa (KB)" tự hạ chất lượng JPEG / WebP (tìm kiếm nhị phân) cho vừa; JPEG ghi sẵn DPI.
- **Siêu nét AI ×2 / ×4** khi lưu (Real-ESRGAN, chạy theo ô); ảnh ra tối đa 4096 px cạnh dài.
- Nền trong suốt được giữ khi lưu PNG / WebP.

### Cài đặt
- **Ngôn ngữ:** Tiếng Việt / English / theo hệ thống.
- **Giao diện:** sáng / tối / theo hệ thống. Màu lấy theo logo, logo trong app đổi theo giao diện.
- **Lưu ảnh:** định dạng, chất lượng và kích thước mặc định.
- **Bộ nhớ:** dung lượng bản nháp, dọn bộ nhớ.
- **Model AI:** trạng thái từng gói, Tải về / Huỷ / Xoá, "Xoá tất cả model đã tải".

## Model AI
Model nhỏ nằm sẵn trong app. Model lớn tự tải **khi bạn dùng tính năng lần đầu** (hoặc bấm Tải về trong Cài đặt): có thanh tiến độ và nút huỷ, chỉ cài khi SHA-256 khớp, sau đó chạy hoàn toàn trên máy. Mỗi gói xoá được để dọn bộ nhớ; dùng lại tính năng thì app hỏi tải lại.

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

Nguồn, SHA-256 và giấy phép chi tiết của từng file nằm trong [`app/src/main/assets/models/MODELS.md`](app/src/main/assets/models/MODELS.md). Link tải ghim theo commit Hugging Face, release `models-2026.11.21` của repo model [image-generator-model](https://github.com/thanhngochoang/image-generator-model/releases/tag/models-2026.11.21) (bản int8 của MobileSAM, GFPGAN, DDColor: nhẹ hơn khoảng 4 lần, cùng đầu vào / đầu ra) hoặc thư mục phiên bản MediaPipe (riêng dáng người phải theo `latest`) trong `data/ModelPacks.kt`.

CI hằng tuần ([`.github/workflows/model-packs.yml`](.github/workflows/model-packs.yml), script `scripts/check-model-packs.py`) làm hai việc. Nó kiểm tra từng link còn trả về đúng file; nếu không, lượt chạy báo đỏ. Nó cũng kiểm tra nguồn có model mới hơn không; nếu có, CI mở một issue. Cập nhật model vẫn làm tay: kiểm tra đầu vào / đầu ra, thử trên máy, rồi đổi URL, SHA và cỡ file.

## Cấu trúc mã

Theo tính năng, gốc `app/src/main/java/app/lumen/editor/` (màn hình ở `ui/`, logic thuần ở `engine/` · `collage/` · `camera/`, có test):

```
Trang chủ & nháp
  ui/home/              HomeScreen, HomeEntries (thẻ lớn, hàng công cụ), DraftsScreen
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

## Build
Yêu cầu: Android Studio (hỗ trợ AGP 9.5), JDK 17 trở lên, Android SDK Platform 37. Phiên bản thư viện: Gradle 9.9.1 · AGP 9.5.1 · Kotlin 2.4.21 · Compose BOM 2026.09.00 · minSdk 29 · target / compileSdk 37.

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease
```

- **Bản release** (`app-release.apk`, khoảng 72 MB): ký bằng khoá riêng nếu `~/.gradle/gradle.properties` có `LUMEN_STORE_FILE`, `LUMEN_STORE_PASSWORD`, `LUMEN_KEY_ALIAS`, `LUMEN_KEY_PASSWORD`. Mật khẩu không bao giờ nằm trong repo. Không có khoá thì app ký bằng khoá debug.
- **Bản debug** (`app.lumen.editor.debug`, tên "Dart Photo debug"): cài song song với bản release. Bản này tin thêm CA người dùng cài trên máy, để thử tải model sau proxy kiểm tra HTTPS. Bản release chỉ tin CA hệ thống.
- **Unit test** (JUnit 4, chạy trên JVM) nằm trong `app/src/test/`.

**Trên máy dev này:**
- Android SDK nằm ở `~/Library/Android/sdk`; JDK temurin-25 cài qua asdf.
- Mạng đi qua Cloudflare Zero Trust của công ty, nên Java cần CA của nó. `~/.gradle/gradle.properties` trỏ `systemProp.javax.net.ssl.trustStore` tới `~/.gradle/certs/cacerts-cloudflare.p12` (CA của JDK cộng với PEM trong `NODE_EXTRA_CA_CERTS` của `~/.zshrc`). `scripts/gradle.sh` vẫn chạy được, dùng `../.certs/truststore.p12`.
- Emulator: AVD `lumen37` (Pixel 7, API 37, arm64), chạy bằng `~/Library/Android/sdk/emulator/emulator -avd lumen37`. CA công ty đã được cài làm CA người dùng trên emulator, để bản debug tải được model.

## Kiểm thử
- 1212 unit test pass; `lintDebug` không có lỗi.
- Đã chạy tay trên emulator, cả tiếng Việt / English và sáng / tối. **Chưa thử trên máy thật.**
- Chi tiết từng tính năng (đã thử gì, chưa thử gì, unit test nào): [../spec/STATUS.md](../spec/STATUS.md).

## Hạn chế đã biết
- Ảnh xuất render một lần, tối đa `GL_MAX_TEXTURE_SIZE` và 8192 px, không chia tile.
- Chỉnh thẳng tự đặt lại vùng cắt về khung lớn nhất không có viền đen.
- Nền bằng ảnh: khi đang kéo thanh trượt, ảnh nền tạm ẩn tới khi thả tay.
- Kết cấu / rõ nét / khử sương dùng mipmap làm ảnh mờ, nên ở mức mạnh có thể thấy quầng quanh biên.
- Nét mặt AI: ở ảnh rất mờ có thể thấy chỗ chuyển từ tóc nét sang tóc mờ; tối đa 8 mặt mỗi lần.
- Dáng người: mỗi ảnh một người.
- Trích / sửa chữ chỉ đọc đúng chữ Latin; chữ tiếng Việt có dấu thanh bị đọc sai (bộ nhận dạng không có các chữ đó).
- Tô màu: màu là màu AI đoán; đồ vật không có gợi ý màu (quần áo, xe) có thể ra màu nhạt hoặc khác thật.
- Bầu trời: model tìm trời ở lưới 129 × 129 rồi làm mịn theo ảnh, nên quanh chi tiết rất mảnh (cây cọ xa, dây điện) có thể sót chút trời cũ; tô Thêm trời / Bớt trời để sửa.

## Giấy phép và nguồn
- **Model AI:** xem bảng trên và [`MODELS.md`](app/src/main/assets/models/MODELS.md). GFPGAN có thành phần chỉ cho dùng phi thương mại (StyleGAN2, DFDNet); dùng được vì Dart PhotoEditor miễn phí và phi thương mại. Toàn văn giấy phép nằm trong `model-packs/GFPGAN-ONNX-README.md`.
- **Font:** 19 font từ [google/fonts](https://github.com/google/fonts) (commit `06bfe0d6`), giấy phép SIL Open Font License 1.1; file trong `app/src/main/assets/fonts/`, toàn văn giấy phép từng font trong `assets/fonts/licenses/`. Font được nhúng nguyên bản, không sửa.
- **Icon:** Material Icons (`material-icons-extended` 1.7.8, Apache-2.0), có sẵn trong app.
- **Ảnh demo:** "Ara ararauna portrait Rhodes" của Jebulon, Wikimedia Commons, CC0. Cắt còn 256 px tại `res/drawable-nodpi/demo_macaw.jpg` (26 KB). App tự dựng ảnh demo cho bộ lọc / hiệu ứng / preset từ ảnh này bằng chính engine của nó.
- **Ảnh trời:** 8 ảnh trời CC0 từ Wikimedia Commons (giấy phép kiểm từng file qua Commons API), 1280 px, tổng 833 KB, trong `app/src/main/assets/skies/`; tác giả và link từng ảnh trong [`SKIES.md`](app/src/main/assets/skies/SKIES.md).
- **Logo:** `logoDartEditor.png` của dự án (ô tối bên trái, ô sáng bên phải); app dùng hai ô này, cắt sẵn trong `res/drawable-nodpi/lumen_logo_dark.png` và `lumen_logo_light.png`. Mã nguồn, package và applicationId vẫn tên `lumen`.
