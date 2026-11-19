# Lumen đợt 8 (P1 cuối, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Hoàn tất P1: mask cục bộ chung (vùng tròn / tuyến tính / cọ, mỗi vùng có bộ chỉnh màu riêng); bánh xe màu trung tông; trợ năng.

**Architecture:** Task 0 (đã có trên `main`, commit `98c3d8f`) tạo kiểu dữ liệu, hai khối móc trong shader và stub. Task 1–3 song song, mỗi task một worktree, chỉ sửa file của mình. Task 4 gộp và chạy thử.

**Tech Stack:** Kotlin, Compose, OpenGL ES 3.0, kotlinx.serialization, JUnit 4.

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/` (01 §1.5, §1.7; 10 §10.8; STATUS.md).

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen`. `SRC/` = `app/src/main/java/app/lumen/editor/`, `TEST/` = `app/src/test/java/app/lumen/editor/`.

## Quy tắc cho agent task 1–3
- Chỉ sửa file trong mục **Files** của task mình; cần file khác thì dừng và báo.
- Trước lần build đầu: `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .`
- Build/test: `zsh scripts/gradle.sh testDebugUnitTest assembleDebug` (ngoài sandbox). Không dùng emulator/adb.
- TDD: viết test trước, **chạy và thấy fail**, cài, thấy pass.
- Commit: `git -c user.name=lumen -c user.email=lumen@localhost commit`, Conventional Commits.
- **Shader:** Task 1 chỉ sửa trong `// >>> region block` … `// <<< region block`, Task 2 chỉ trong `// >>> wheel block` … `// <<< wheel block`; uniform khai báo trong khối của mình. GLSL ES 3.00: không tự đổi int↔float, số thực phải có dấu chấm, `half` là từ khoá dành riêng, mảng uniform kích thước hằng; mọi uniform khai báo phải được binder đặt đúng tên. Đọc lại từng dòng trước khi commit (lỗi chỉ lộ khi chạy).

## Global Constraints
- Clean-room: không đọc APK Xingtu, không chép code/shader/tài nguyên của Xingtu.
- Offline; miễn phí; không thêm thư viện. Trường mới trong lớp `@Serializable` phải có giá trị mặc định.
- Vị trí trên ảnh lưu trong **toạ độ ảnh nguồn (uv 0..1)**; overlay chuyển đổi bằng `previewBox(…, fullCanvas = false)` + `Geometry.outputToSource` / `sourceToOutput` (đã gồm méo ống kính và kéo dài).
- Nhãn tiếng Việt; định danh/comment tiếng Anh, comment một dòng giải thích "vì sao". minSdk 29. Logic thuần không import `android.*`.
- Panel có nội dung đổi theo lựa chọn dùng **chiều cao cố định 270 dp**, cuộn được; hàng chip ngang cuộn ngang.
- Trạng thái mặc định (không vùng nào, `midAmount = 0`) phải cho **kết quả giống hệt** trước đợt 8.

## Review Focus
1. **Vùng trong nháp có giá trị hỏng** (kind lạ, NaN, bán kính 0, 9 vùng) được sửa / cắt còn 4, không crash, không tô đen → test Task 1.
2. **Mask cọ bám ảnh khi cắt/xoay** (nét lưu theo uv nguồn; texture mask theo không gian nguồn) → test Task 1.
3. **Bánh xe trung tông không đổi độ sáng** (giữ luminance) và không ảnh hưởng vùng đen/trắng thuần → test Task 2.
4. **Phông chữ lớn (fontScale 1.3)** không làm nhãn thanh trượt hay tab công cụ bị cắt chữ → Task 3 (kiểm tra bằng đọc code và Preview không bắt buộc).
5. **Đảo vùng (invert)** cho đúng phần bù: tổng trọng số vùng + vùng đảo = 1 tại mọi điểm → test Task 1.

---

### Task 0: Nền tảng (đã làm trên `main`)

```kotlin
// SRC/model/EditState.kt
// EditState gains: val regions: List<MaskedRegion> = emptyList()
@Serializable data class MaskedRegion(
    val kind: String = "radial",            // radial | linear | brush
    val x: Float = 0.5f, val y: Float = 0.5f, val x2: Float = 0.5f, val y2: Float = 0.8f,   // SOURCE uv
    val rx: Float = 0.25f, val ry: Float = 0.25f, val rotation: Float = 0f,                 // radial: radii as fractions of the source short side, degrees
    val feather: Float = 0.5f, val invert: Boolean = false,
    val strokes: List<Stroke> = emptyList(),  // brush: Stroke.points in SOURCE uv; Stroke.width = fraction of the source short side; brush "eraser" removes
    val exposure: Float = 0f, val contrast: Float = 0f, val highlights: Float = 0f, val shadows: Float = 0f,
    val saturation: Float = 0f, val temperature: Float = 0f, val tint: Float = 0f, val clarity: Float = 0f,  // all -1..1
) { companion object { const val MAX = 4 } }
// SplitTone gains: midHue: Float = 0.08f (0..1), midAmount: Float = 0f (0..1). SplitTone.isIdentity is unchanged (shadows/highlights only).

// SRC/engine/Shaders.kt — hooks (identity today):
//   vec3 regionFx(vec3 c, vec2 uv, vec2 o)   right after applyLocal (after tone, shadows/highlights, contrast; before HSL/selective/saturation)
//   vec3 wheelFx(vec3 c)                      right after the split-tone block, before curves
// SRC/engine/EditRenderer.kt: onContextCreated() calls RegionUniforms.onContextCreated(); draw() calls RegionUniforms.bind(::loc, s, srcW, srcH) and WheelUniforms.bind(::loc, s).
object RegionUniforms { fun onContextCreated(); fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) }   // stub, Task 1 (texture unit 5 is free)
object WheelUniforms { fun bind(loc: (String) -> Int, s: EditState) }                                                     // stub, Task 2

// SRC/ui/editor/EditorScreen.kt — Tool gains Region("Vùng"); state regionSelected: Int?, regionBrush: Stroke (width 0.06); "hold to compare" off for Region.
@Composable fun RegionPanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, onBrush: (Stroke) -> Unit)
@Composable fun RegionOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, selected: Int?, onSelect: (Int?) -> Unit, brush: Stroke, modifier: Modifier)
```

---

### Task 1: Mask cục bộ chung (nhánh A) — spec 01 §1.7

**Files:**
- Create: `SRC/engine/RegionMask.kt`, `TEST/engine/RegionMaskTest.kt`
- Modify: `SRC/engine/RegionUniforms.kt`, `SRC/engine/Shaders.kt` (**chỉ region block**), `SRC/ui/editor/tools/RegionPanel.kt`, `SRC/ui/editor/tools/RegionOverlay.kt`

**Produces:**
```kotlin
object RegionMask {
    const val TEX = 256   // brush mask texture side; 4 regions share one RGBA texture, one channel each
    /** Repairs a draft region: unknown kind -> "radial", radii 0.02..1.5, feather 0..1, adjustments -1..1, NaN -> default, positions -0.5..1.5. */
    fun clamp(r: MaskedRegion): MaskedRegion
    /** Repaired list, at most MaskedRegion.MAX (keep the first). */
    fun clampAll(list: List<MaskedRegion>): List<MaskedRegion>
    /** Weight 0..1 of a region at source uv (same formula as the shader): radial = 1 inside the ellipse, smooth fade over `feather` × radius outside;
     *  linear = 1 before (x, y), smooth fade to 0 at (x2, y2) along that direction; brush = value of the rasterised mask; invert -> 1 - w. Distances use the source aspect. */
    fun weight(r: MaskedRegion, u: Float, v: Float, srcAspect: Float, brushMask: FloatArray? = null): Float
    /** RGBA bytes TEX×TEX×4: channel i = brush mask of region i (0 for non-brush regions). Round soft dabs along each stroke; "eraser" strokes subtract. */
    fun rasterize(regions: List<MaskedRegion>, srcAspect: Float): ByteArray
}
```
- [ ] **Step 1: Test** — `clampAll` cắt 9 vùng còn 4, kind lạ → radial, NaN sửa (Review Focus 1); radial: tâm = 1, xa ngoài = 0, bán kính 0 không NaN; linear: trước điểm đầu = 1, sau điểm cuối = 0, giữa trong (0,1) và đơn điệu; `invert`: w + w_invert = 1 tại 20 điểm ngẫu nhiên có seed (Review Focus 5); `rasterize`: một nét qua tâm cho kênh 0 > 0 tại tâm và = 0 ở góc, kênh 1 = 0; nét "eraser" sau đó đưa về 0; mảng đúng `TEX*TEX*4`.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader + `RegionUniforms`** — tối đa 4 vùng: kiểu, tham số hình học, đảo, 8 tham số chỉnh (pack vào `vec4` hai mảng hoặc mảng float). Texture mask cọ (RGBA, `RegionMask.TEX`) trên unit 5, tải lại khi danh sách nét đổi (so sánh tham chiếu) hoặc tỉ lệ đổi; `onContextCreated` xoá id/cache. Trong `regionFx`: với mỗi vùng tính trọng số `w` như `RegionMask.weight`, áp `exposure` (×2^(e·w)), `contrast`, `highlights/shadows` (theo luma), `saturation`, `temperature/tint` (dịch R/B và G), `clarity` (độ tương phản cục bộ dùng `textureLod` mờ như khối chi tiết) — mỗi thứ nhân với `w`. Không vùng nào → trả `c`.
- [ ] **Step 6: `RegionPanel` (cao cố định 270 dp)** — hàng nút "＋ Tròn", "＋ Tuyến tính", "＋ Cọ" (tối đa 4; thêm = `vm.applyStep`, chọn vùng mới); hàng chip chọn vùng "Vùng 1…4"; khi chọn: 8 thanh (Phơi sáng, Tương phản, Vùng sáng, Vùng tối, Bão hoà, Nhiệt độ, Sắc thái, Rõ nét), "Độ mềm" (feather, không có cho cọ), công tắc "Đảo vùng", nút "Xoá vùng"; vùng cọ thêm chip "Vẽ" / "Tẩy" và thanh "Cỡ cọ" (qua `onBrush`). Chưa có vùng: "Thêm vùng để chỉnh riêng một phần ảnh."
- [ ] **Step 7: `RegionOverlay`** — radial: elip của vùng chọn + tay cầm tâm (kéo dời) + tay cầm cạnh (kéo đổi rx/ry); linear: hai tay cầm đầu/cuối và ba đường song song (đầu, giữa, cuối); brush: kéo một ngón vẽ nét vào vùng chọn (`vm.applyStep` khi thả), vòng tròn cỡ cọ. Chạm vào vùng khác (gần tâm / tay cầm) để chọn. Vẽ cắt theo khung ảnh. Mọi kéo: `vm.update` khi kéo, `vm.commit` khi thả.
- [ ] **Step 8:** build. **Step 9:** commit `feat(regions): radial, linear and brush local masks`.

---

### Task 2: Bánh xe màu trung tông (nhánh B) — spec 01 §1.5

**Files:**
- Create: `SRC/engine/ColorWheel.kt`, `TEST/engine/ColorWheelTest.kt`
- Modify: `SRC/engine/WheelUniforms.kt`, `SRC/engine/Shaders.kt` (**chỉ wheel block**), `SRC/ui/editor/tools/ColorPanel.kt`

**Produces:**
```kotlin
object ColorWheel {
    /** Midtone weight for luma 0..1: a bell centred at 0.5 that is 0 at 0 and 1 (e.g. 4·L·(1-L), squared for a narrower band). Same formula in GLSL. */
    fun midWeight(luma: Float): Float
    /** Applies the midtone tint to one RGB colour (0..1): add (hue colour − its luma) × amount × 0.3 × midWeight, then restore the original luma. Pure, same as the shader. */
    fun applyMid(r: Float, g: Float, b: Float, hue: Float, amount: Float): FloatArray
    /** (hue 0..1, amount 0..1) from a point inside a unit wheel (centre 0,0, radius 1): angle -> hue, distance -> amount (clamped to 1). */
    fun fromWheel(x: Float, y: Float): Pair<Float, Float>
    fun toWheel(hue: Float, amount: Float): Pair<Float, Float>
}
```
- [ ] **Step 1: Test** — `midWeight(0) = midWeight(1) = 0`, `midWeight(0.5) = 1`, đối xứng; `applyMid` giữ luma (sai số < 1e-3) cho 20 màu, đen và trắng thuần không đổi, `amount 0` không đổi (Review Focus 3); `fromWheel(toWheel(h, a)) ≈ (h, a)`; điểm ngoài vòng → amount 1.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader + `WheelUniforms`** — `uMidHue`, `uMidAmount`; `wheelFx` dùng cùng công thức (`hsv2rgb` sẵn có); `midAmount == 0` → trả `c`.
- [ ] **Step 6: `ColorPanel`** — mục "Bánh xe màu": ba bánh xe tròn nhỏ "Vùng tối", "Trung tông", "Vùng sáng" (Canvas: vòng màu hue + chấm vị trí); kéo trong bánh xe đổi hue + amount (`vm.update`, thả = `vm.commit`); chạm đúp bánh xe để đặt lại. Bánh "Vùng tối"/"Vùng sáng" sửa `shadowHue/shadowAmount`, `highlightHue/highlightAmount` sẵn có; giữ thanh "Cân bằng". Các thanh tách tông cũ có thể giữ hoặc thay bằng bánh xe — không mất chức năng. Mỗi bánh có `contentDescription`.
- [ ] **Step 7:** build. **Step 8:** commit `feat(color): midtone colour wheel`.

---

### Task 3: Trợ năng (nhánh C) — spec 10 §10.8

**Files:**
- Modify: `SRC/ui/editor/EditorPanels.kt`, `SRC/ui/editor/EditorScreen.kt` (**chỉ thanh trên cùng và hàng tab công cụ**), `SRC/ui/collage/CollageScreen.kt` (**chỉ thanh trên cùng và hàng tab**), `SRC/ui/home/HomeScreen.kt`
- Create: `TEST/ui/A11yLabelsTest.kt` (logic thuần, xem dưới)

**Produces:**
```kotlin
// SRC/ui/editor/EditorPanels.kt
object A11yLabels {
    /** Spoken value for a slider: label + rounded shown value + unit, e.g. "Phơi sáng, 25" or "Hướng, 45 độ". */
    fun slider(label: String, shown: Int, unit: String): String
}
```
- [ ] **Step 1: Test** — `A11yLabels.slider("Phơi sáng", 25, "")` = "Phơi sáng, 25"; unit "°" đọc thành "độ"; số âm đọc "âm 30".
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5:** `LabeledSlider`: `semantics { contentDescription = A11yLabels.slider(...) }` trên Slider; nhãn có thể chạm đúp để đặt lại → thêm `onClickLabel = "Đặt lại"`; hàng nhãn dùng `heightIn(min = 32.dp)` và chữ không cắt khi phông lớn (cho phép xuống dòng nhãn, giá trị không xuống dòng). `ToolTab`: vùng chạm tối thiểu 48 dp (`heightIn(min = 48.dp)`), `semantics { role = Role.Tab; selected = … }`.
- [ ] **Step 6:** Nút chỉ có ký hiệu ("↶", "↷", "⋯", "‹ Xong", ô ảnh nháp, ô công cụ ở trang chủ…) có `contentDescription` tiếng Việt ("Hoàn tác", "Làm lại", "Thêm", "Xong", "Nháp chỉnh ảnh, sửa lúc …"); vùng chạm ≥ 48 dp. Không đổi bố cục hay hành vi khác.
- [ ] **Step 7:** build. **Step 8:** commit `feat(a11y): talkback labels and 48 dp touch targets`.

---

### Task 4: Gộp và chạy thử (tuần tự) — phiên điều phối
- [ ] Gộp theo thứ tự 3, 2, 1 (`--no-ff`), test sau mỗi lần gộp.
- [ ] `testDebugUnitTest lintDebug assembleDebug assembleRelease`.
- [ ] Emulator: thêm vùng tròn / tuyến tính / cọ, chỉnh phơi sáng trong vùng, đảo vùng, xuất ảnh; bánh xe trung tông; TalkBack đọc tên nút (kiểm tra bằng `uiautomator dump` content-desc); phông chữ 1.3 (`adb shell settings put system font_scale 1.3`, nhớ trả về 1.0).
- [ ] Sửa lỗi, cập nhật `spec/STATUS.md` và README, commit.
