# Lumen đợt 5 (P1, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm 4 nhóm P1: hiệu ứng nghệ thuật; khung/canvas cho ảnh đơn; sticker vector + kiểu chữ mẫu + tô chuyển màu; template ghép ảnh của người dùng.

**Architecture:** Task 0 (đã có trên `main`) tạo kiểu dữ liệu và điểm nối. Task 1–4 song song, mỗi task một worktree, chỉ sửa file của mình. Task 5 gộp và chạy thử.

**Tech Stack:** Kotlin, Compose, OpenGL ES 3.0, kotlinx.serialization, JUnit 4.

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/` (README, 00–12, STATUS.md).

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen`. `SRC/` = `app/src/main/java/app/lumen/editor/`, `TEST/` = `app/src/test/java/app/lumen/editor/`.

## Quy tắc cho agent task 1–4
- Chỉ sửa file trong mục **Files** của task mình; cần file khác thì dừng và báo.
- Trước lần build đầu: `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .`
- Build/test: `zsh scripts/gradle.sh testDebugUnitTest assembleDebug` (ngoài sandbox). Không dùng emulator/adb.
- TDD: viết test trước, **chạy và thấy fail**, cài, thấy pass.
- Commit: `git -c user.name=lumen -c user.email=lumen@localhost commit`, Conventional Commits.

## Global Constraints
- Clean-room: không đọc APK Xingtu, không chép code/shader/tài nguyên của Xingtu. Mọi hình vẽ, kiểu chữ mẫu, bảng màu là thiết kế riêng.
- Offline: không thêm quyền vào manifest, không gọi mạng.
- Miễn phí: không cờ VIP/Pro, không giới hạn số lần, không watermark tự động, không quảng cáo.
- Không thêm thư viện.
- Trường mới trong lớp `@Serializable` phải có giá trị mặc định.
- Tham số không gian lưu dạng chuẩn hoá.
- Nhãn giao diện tiếng Việt; định danh và comment tiếng Anh; comment một dòng, giải thích "vì sao".
- minSdk 29: không dùng API mới hơn 29 nếu không kiểm tra `Build.VERSION.SDK_INT`.
- Khoá trong danh sách Lazy phải duy nhất.
- Logic thuần không import `android.*`.
- Panel công cụ cao tối đa khoảng 270 dp và cuộn được, để không đẩy ảnh xem trước co lại.

## Review Focus
1. **Hiệu ứng với giá trị lạ** (id không tồn tại trong nháp, cường độ NaN/ngoài khoảng) phải cho ra ảnh gốc hoặc giá trị đã kẹp → test Task 1.
2. **Khung suy biến** (tỉ lệ 0:0, lề 100%, ảnh 1×1) không chia cho 0, vùng ảnh luôn ≥ 1 px và nằm trong canvas → test Task 2.
3. **Canvas khung quá lớn** (ảnh 8192 px + lề) không vượt 8192 px mỗi cạnh → test Task 2.
4. **Sticker / kiểu chữ có id lạ** (nháp từ bản mới hơn) rơi về hình/kiểu mặc định, không crash → test Task 3.
5. **Template ghép hỏng hoặc khác số ảnh** bị bỏ qua khi liệt kê, không áp nhầm → test Task 4.

---

### Task 0: Nền tảng (đã làm trên `main`)

```kotlin
// SRC/model/EditState.kt
@Serializable data class EffectState(val id: String = "none", val intensity: Float = 1f, val amount: Float = 0.5f)
@Serializable data class FrameState(
    val active: Boolean = false,
    val aspectW: Int = 0, val aspectH: Int = 0,   // 0:0 = same aspect as the image
    val padding: Float = 0.05f,                   // fraction of the canvas short side, 0..0.3
    val background: String = "color",             // color | gradient | blur
    val color: Long = 0xFFFFFFFF, val color2: Long = 0xFFE8D5C4,
    val cornerRadius: Float = 0f,                 // fraction of the image short side, 0..0.2
    val shadow: Boolean = false,
)
// EditState gains: val effect: EffectState = EffectState(), val frame: FrameState = FrameState()
// ShapeLayer gains: val fill2: Long = 0  (0 = solid fill; otherwise top→bottom gradient from fill to fill2)

// SRC/engine/FrameRenderer.kt — stub in Task 0, real in Task 2
object FrameRenderer { fun apply(image: Bitmap, frame: FrameState): Bitmap }   // returns image unchanged when !frame.active

// SRC/ui/editor/tools/EffectPanel.kt, FramePanel.kt — stubs
@Composable fun EffectPanel(state: EditState, vm: EditorViewModel)
@Composable fun FramePanel(state: EditState, vm: EditorViewModel)
```
`EditorScreen`: tab mới `Effect("Hiệu ứng")`, `Frame("Khung")`. Ảnh xuất và ảnh bìa = `FrameRenderer.apply(withLayers(render), state.frame)`. Khi đang ở tab Khung và `frame.active`, vùng xem trước hiện ảnh ghép đã có khung (dựng lại 150 ms sau khi ngừng thao tác); ở các tab khác xem trước không có khung.

---

### Task 1: Hiệu ứng nghệ thuật (nhánh A) — spec 01 §1.13

**Files:**
- Create: `SRC/engine/Effects.kt`, `TEST/engine/EffectsTest.kt`
- Modify: `SRC/engine/Shaders.kt`, `SRC/engine/EditRenderer.kt`, `SRC/ui/editor/tools/EffectPanel.kt`

**Produces:**
```kotlin
object Effects {
    data class Effect(val id: String, val name: String, val code: Int, val amountLabel: String?)  // amountLabel null = no second slider
    val all: List<Effect>   // none(0) "Gốc", duotone(1) "Hai màu" [Sắc màu], halftone(2) "Chấm in" [Cỡ chấm], glitch(3) "Nhiễu sóng" [Độ lệch],
                            // posterize(4) "Áp phích" [Số mức], sketch(5) "Phác thảo" [Độ đậm nét], pixel(6) "Điểm ảnh" [Cỡ ô], mirror(7) "Đối xứng" (no amount)
    fun byId(id: String): Effect                        // unknown -> none
    fun clamp(e: EffectState): EffectState               // unknown id -> "none"; intensity, amount -> 0..1; NaN -> defaults (1f, 0.5f)
}
```
- [ ] **Step 1: Test** — `all` có 8 phần tử, `code` duy nhất và liên tiếp 0..7, `id` duy nhất; `byId("bogus").id == "none"`; `clamp(EffectState("bogus", Float.NaN, 9f))` = `EffectState("none", 1f, 1f)` (Review Focus 1); `clamp` giữ nguyên giá trị hợp lệ.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader/renderer**: uniform `uEffect` (int), `uEffectMix`, `uEffectAmount`. Áp **sau** bộ lọc LUT và phai màu, **trước** hạt và viền tối; kết quả `c = mix(c, hiệu_ứng(c), uEffectMix)`. Cách tính (toạ độ `o` là toạ độ ảnh ra 0..1, kích thước ô/chấm tính theo cạnh ngắn ảnh ra như bước hạt, để xem trước giống khi xuất):
  - duotone: luma → nội suy giữa màu tối và màu sáng lấy từ `hsv2rgb(amount, 0.7, 0.25)` và `hsv2rgb(fract(amount + 0.5), 0.35, 1.0)`.
  - halftone: lưới xoay 45°, bán kính chấm ∝ `1 − luma`; cỡ ô = `mix(0.004, 0.02, amount)` cạnh ngắn; chấm đen trên nền màu gốc nhạt.
  - glitch: lấy mẫu lại kênh R và B lệch ngang `±amount·0.02` (phải lấy mẫu `uSrc` qua cùng `canvasToSrc`, rồi chỉ thay R/B của `c` theo tỉ lệ luma để không bỏ qua các bước chỉnh màu) — cách đơn giản chấp nhận được: dịch R/B bằng đạo hàm `dFdx(c)` × hệ số; thêm sọc ngang mờ theo `hash(floor(o.y·120))`.
  - posterize: lượng tử mỗi kênh thành `mix(2, 8, amount)` mức.
  - sketch: biên từ `length(vec2(dFdx(luma), dFdy(luma)))` × hệ số theo `amount`, vẽ nét tối trên nền giấy `vec3(0.96)`.
  - pixel: lượng tử `o` theo ô `mix(0.005, 0.04, amount)` cạnh ngắn rồi dùng `dFdx/dFdy`-free cách: tính lại màu bằng cách gọi lại toàn bộ chuỗi là quá đắt → thay bằng lấy mẫu `uSrc` tại tâm ô và cho đi qua `tone()` + bão hoà; chấp nhận khác biệt nhỏ về màu so với ảnh không hiệu ứng.
  - mirror: phản chiếu nửa phải từ nửa trái: lấy mẫu `uSrc` tại `o.x → min(o.x, 1 − o.x)` qua `canvasToSrc`, cho qua `tone()`.
  Với `uEffect == 0` kết quả phải y như trước.
- [ ] **Step 6: `EffectPanel`**: hàng chip 8 hiệu ứng (`LazyRow`, khoá = id); thanh "Cường độ" (0..1) khi id ≠ none; thanh thứ hai với nhãn `amountLabel` khi có.
- [ ] **Step 7:** build. **Step 8:** commit `feat(effects): seven art effects`.

---

### Task 2: Khung và canvas cho ảnh đơn (nhánh B) — spec 02 §2.4, §2.6

**Files:**
- Create: `SRC/engine/FrameMath.kt`, `TEST/engine/FrameMathTest.kt`
- Modify: `SRC/engine/FrameRenderer.kt`, `SRC/ui/editor/tools/FramePanel.kt`

**Produces:**
```kotlin
object FrameMath {
    const val MAX_SIDE = 8192
    data class Layout(val canvasW: Int, val canvasH: Int, val left: Int, val top: Int, val imageW: Int, val imageH: Int)
    fun clamp(f: FrameState): FrameState     // padding 0..0.3, cornerRadius 0..0.2, unknown background -> "color", negative aspect -> 0, NaN -> defaults
    /** Canvas and image placement: the image keeps its aspect, is centred, and is inset by the padding. */
    fun layout(imageW: Int, imageH: Int, f: FrameState): Layout
}
```
Quy tắc `layout`: nếu `aspectW:aspectH` = 0:0, canvas cùng tỉ lệ ảnh; lề = `padding × cạnh ngắn canvas` mỗi phía; ảnh giữ kích thước gốc khi có thể (canvas lớn hơn ảnh), nhưng nếu canvas vượt `MAX_SIDE` thì thu đều cả canvas lẫn ảnh. Với tỉ lệ khác, canvas là hình chữ nhật nhỏ nhất có tỉ lệ đó chứa được ảnh + lề.
- [ ] **Step 1: Test** — `padding = 0`, 0:0 → canvas = ảnh, `left = top = 0`; `padding = 0.1`, ảnh 1000×500, 0:0 → ảnh nằm giữa, lề trái = lề trên (cùng pixel), tỉ lệ canvas ≈ tỉ lệ ảnh ± 1 px; tỉ lệ 1:1 với ảnh 1000×500 và `padding = 0` → canvas 1000×1000, `top = 250`; ảnh 8192×8192 + `padding = 0.3` → `canvasW ≤ 8192`, ảnh thu nhỏ, vẫn nằm giữa (Review Focus 3); ảnh 1×1, `padding = 0.3` → `imageW ≥ 1`, mọi giá trị ≥ 0 (Review Focus 2); `clamp` kẹp các trường và sửa `background` lạ; ảnh luôn nằm trọn trong canvas với 50 tổ hợp ngẫu nhiên (seed cố định).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `FrameRenderer.apply`** (Canvas phần mềm): nền `color`; `gradient` (trên→dưới `color`→`color2`); `blur` (chính ảnh phủ kín canvas, thu nhỏ dần còn cạnh dài 64 px rồi phóng lại hai bước ×4 bằng `createScaledBitmap(filter = true)`, phủ đen 15% — xem cách làm trong `collage/CollageRenderer.kt`). Bóng đổ (nếu bật): hình chữ nhật bo mờ đen 35% lệch xuống 1,5% cạnh ngắn. Ảnh vẽ với góc bo `cornerRadius × cạnh ngắn ảnh` (clipPath). Trả về bitmap mới; `!active` trả nguyên ảnh.
- [ ] **Step 6: `FramePanel`**: công tắc "Bật khung"; chip tỉ lệ "Theo ảnh", 1:1, 4:5, 3:4, 9:16, 16:9; thanh "Lề" (0..0.3), "Bo góc" (0..0.2); chip nền "Màu" / "Chuyển màu" / "Ảnh mờ"; 8 ô màu (trắng, đen, `0xFFF5EFE6`, `0xFF2B2B2B`, `0xFFE8D5C4`, `0xFFC9D6DF`, `0xFFFFE0E6`, `0xFFDFF5E1`) cho màu 1 và (khi chuyển màu) màu 2; công tắc "Bóng đổ".
- [ ] **Step 7:** build. **Step 8:** commit `feat(frame): canvas, padding and backgrounds for single photos`.

---

### Task 3: Sticker vector, kiểu chữ mẫu, tô chuyển màu (nhánh C) — spec 07 §7.2–7.4

**Files:**
- Create: `SRC/engine/StickerPack.kt`, `SRC/engine/TextStyles.kt`, `TEST/engine/StickerPackTest.kt`, `TEST/engine/TextStylesTest.kt`
- Modify: `SRC/engine/ShapeMath.kt`, `SRC/engine/LayerRenderer.kt`, `SRC/ui/editor/tools/LayersPanel.kt`, `TEST/engine/ShapeMathTest.kt`

**Produces:**
```kotlin
object StickerPack {
    data class Sticker(val id: String, val name: String, val outline: FloatArray)   // closed polygon in the unit box, like ShapeMath.outline
    val all: List<Sticker>   // 12 own designs: bubble "Khung thoại", badge "Huy hiệu", ribbon "Ruy băng", flower "Hoa", cloud "Mây", bolt "Tia sét",
                             // check "Dấu tích", cross "Dấu nhân", crown "Vương miện", moon "Trăng", sun "Mặt trời", drop "Giọt nước"
    fun byId(id: String): Sticker?
}
// ShapeMath.outline(shape) also resolves "sticker:<id>" via StickerPack; unknown ids fall back to rect.
object TextStyles {
    data class Style(val id: String, val name: String, val apply: (TextLayer) -> TextLayer)
    val all: List<Style>     // 6 own presets: "Tiêu đề", "Phụ đề", "Nhãn dán", "Viền nổi", "Bóng mềm", "Tối giản" — each sets font/bold/colour/stroke/shadow/background only
    fun byId(id: String): Style?
}
```
- [ ] **Step 1: Test** — `StickerPack.all` có 12 phần tử, id duy nhất, mỗi outline có số phần tử chẵn ≥ 8, mọi toạ độ trong −0.5..0.5, không NaN; `ShapeMath.outline("sticker:crown")` bằng outline của `crown`; `ShapeMath.outline("sticker:bogus")` bằng outline của `rect` (Review Focus 4); `TextStyles.all` có 6 phần tử; áp mỗi kiểu lên `TextLayer(id="t", text="Xin chào", cx=0.2f, cy=0.7f, scale=0.1f, rotation=12f)` giữ nguyên `id`, `text`, `cx`, `cy`, `scale`, `rotation`, `opacity`, `blend`; `strokeWidth` trong 0..0.2 và `shadow` trong 0..1; `TextStyles.byId("bogus") == null`.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `LayerRenderer`**: `ShapeLayer.fill2 != 0` → tô `LinearGradient` trên→dưới từ `fill` tới `fill2` trong hộp của hình; hình `sticker:*` vẽ như các hình outline khác.
- [ ] **Step 6: `LayersPanel`**: nút "Sticker" mở lưới 12 sticker (tạo `ShapeLayer(shape = "sticker:<id>")` màu tô `0xFFFFD54F`, viền `0xFF000000` dày 0.004); với `ShapeLayer` thêm hàng "Màu chuyển" (8 ô màu + "Không") đặt `fill2`; với `TextLayer` thêm hàng chip 6 "Kiểu mẫu".
- [ ] **Step 7:** build. **Step 8:** commit `feat(layers): vector stickers, text style presets and gradient fill`.

---

### Task 4: Template ghép ảnh của người dùng (nhánh D) — spec 08 §8.4

**Files:**
- Create: `SRC/data/CollageTemplateStore.kt`, `TEST/data/CollageTemplateStoreTest.kt`
- Modify: `SRC/ui/collage/CollageViewModel.kt`, `SRC/ui/collage/CollageScreen.kt`, `SRC/LumenApp.kt`

**Produces:**
```kotlin
@Serializable data class CollageTemplate(val id: String, val name: String, val count: Int, val style: CollageState)  // style.images holds placeholders with source = ""
class CollageTemplateStore(private val dir: File) {            // dir = filesDir/collage-templates
    fun list(count: Int): List<CollageTemplate>                 // only templates for exactly this many photos; skips unreadable files
    fun save(name: String, from: CollageState): CollageTemplate // strips sources; keeps layout, per-slot pose (free mode), mode, spacing, radius, background…
    fun delete(id: String)
    /** Layout and style from the template, photos (source, in slot order) from [to]. Returns [to] unchanged when the photo counts differ. */
    fun apply(template: CollageTemplate, to: CollageState): CollageState
}
// LumenApp: val collageTemplates: CollageTemplateStore by lazy { … }
```
- [ ] **Step 1: Test** (dùng `TemporaryFolder`) — `save` rồi `list(n)` trả đúng tên; `list` với số ảnh khác trả rỗng; file JSON hỏng trong thư mục bị bỏ qua (Review Focus 5); template đã lưu không chứa đường dẫn ảnh nào (mọi `source == ""`); `apply` giữ nguyên `source` theo thứ tự ô của trạng thái đích và lấy `mode`, `root`, `spacing`, `cornerRadius`, `background*` từ template; `apply` với số ảnh khác trả nguyên trạng thái đích; ở chế độ `Free`, `apply` mang theo `cx`, `cy`, `size`, `rotation` của từng ô; `delete` xoá khỏi `list`.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: UI** (tab "Bố cục"): chip nhóm "Mẫu có sẵn" / "Mẫu của tôi"; "Mẫu của tôi" có nút "Lưu bố cục hiện tại" (hộp thoại nhập tên), danh sách template cho đúng số ảnh hiện tại (chạm để áp qua `vm.applyStep`, giữ lâu để xoá); chưa có thì hiện "Chưa có mẫu nào cho N ảnh."
- [ ] **Step 6:** build. **Step 7:** commit `feat(collage): user layout templates`.

---

### Task 5: Gộp và chạy thử (tuần tự) — phiên điều phối
Gộp theo thứ tự Task 4, 3, 2, 1; test + build sau mỗi lần gộp; `lintDebug assembleRelease`; thử trên emulator: từng hiệu ứng (shader biên dịch, ảnh xuất khớp xem trước); bật khung với 3 kiểu nền và xuất; thêm sticker, tô chuyển màu, áp kiểu chữ mẫu; lưu và áp template ghép. Sửa lỗi, cập nhật `README.md` và `spec/STATUS.md`.
