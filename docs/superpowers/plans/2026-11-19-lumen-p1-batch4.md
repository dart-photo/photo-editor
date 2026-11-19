# Lumen đợt 4 (P1, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm 4 nhóm P1: hình khối + chế độ hoà trộn + watermark lặp; cọ che (mosaic / làm mờ); chép–dán chỉnh sửa + xuất/nhập công thức; nền ảnh ghép + nối kiểu phụ đề phim.

**Architecture:** Task 0 (đã có trên `main`) tạo kiểu dữ liệu và điểm nối. Task 1–4 chạy song song, mỗi task một worktree, chỉ sửa file của mình. Task 5 gộp và chạy thử.

**Tech Stack:** Kotlin, Compose, OpenGL ES 3.0, kotlinx.serialization, JUnit 4.

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/` (README, 00–12, STATUS.md).

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen`. `SRC/` = `app/src/main/java/app/lumen/editor/`, `TEST/` = `app/src/test/java/app/lumen/editor/`.

## Quy tắc cho agent task 1–4
- Chỉ sửa file trong mục **Files** của task mình; cần file khác thì dừng và báo.
- Trước lần build đầu: `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .`
- Build/test: `zsh scripts/gradle.sh testDebugUnitTest assembleDebug` (ngoài sandbox). Không dùng emulator/adb.
- TDD: viết test trước, thấy fail, cài, thấy pass.
- Commit: `git -c user.name=lumen -c user.email=lumen@localhost commit`, Conventional Commits.

## Global Constraints
- Clean-room: không đọc APK Xingtu, không chép code/shader/tài nguyên của Xingtu.
- Offline: không thêm quyền vào manifest, không gọi mạng.
- Miễn phí: không cờ VIP/Pro, không giới hạn số lần, không watermark tự động, không quảng cáo.
- Không thêm thư viện.
- Trường mới trong lớp `@Serializable` phải có giá trị mặc định.
- Tham số không gian lưu dạng chuẩn hoá.
- Nhãn giao diện tiếng Việt; định danh và comment tiếng Anh; comment một dòng, giải thích "vì sao".
- minSdk 29: không dùng API mới hơn 29 nếu không kiểm tra `Build.VERSION.SDK_INT`.
- Khoá trong `LazyColumn/LazyRow/LazyVerticalGrid` phải duy nhất trong toàn danh sách.
- Logic thuần (toán, phân tích, đọc/ghi file) không import `android.*`, để chạy được trong unit test.

## Review Focus
1. **Hình khối suy biến** (tỉ lệ 0, NaN, kích thước cực nhỏ) không crash, được kẹp → test Task 1.
2. **Chế độ hoà trộn không hợp lệ** (chuỗi lạ trong nháp cũ) rơi về `normal` → test Task 1.
3. **Nét che ngoài ảnh / sau khi cắt-xoay** vẫn bám đúng vùng ảnh gốc → test Task 2.
4. **File công thức nhập vào bị hỏng, sai phiên bản hoặc quá lớn** bị từ chối kèm lý do, không crash → test Task 3.
5. **Dán chỉnh sửa** không được ghi đè vùng cắt, layer hay nét che của ảnh đích → test Task 3.

---

### Task 0: Nền tảng (đã làm trên `main`)

```kotlin
// SRC/model/Layers.kt
// Layer gains: abstract val blend: String   — "normal" | "multiply" | "screen" | "overlay" | "softlight" | "darken" | "lighten"
// TextLayer gains: blend = "normal", tile: Boolean = false, tileGap: Float = 0.15f  // watermark repeat; gap as fraction of output short side, 0.02..0.5
// ImageLayer, PaintLayer gain: blend = "normal"
@Serializable @SerialName("shape") data class ShapeLayer(
    override val id: String,
    val shape: String = "rect",            // rect | ellipse | star | heart | arrow | line
    val fill: Long = 0xFFFFFFFF,           // 0 = no fill
    val strokeColor: Long = 0xFF000000,
    val strokeWidth: Float = 0f,           // fraction of the output short side, 0..0.05
    val aspect: Float = 1f,                // width / height, 0.2..5
    override val blend: String = "normal",
    override val cx: Float = 0.5f, override val cy: Float = 0.5f,
    override val scale: Float = 0.3f,      // width / output width, 0.03..2
    override val rotation: Float = 0f, override val opacity: Float = 1f,
) : Layer()

// SRC/model/EditState.kt
@Serializable data class MosaicState(
    val style: String = "pixel",           // pixel | blur
    val size: Float = 0.03f,               // cell size or blur radius, fraction of the source short side, 0.005..0.1
    val strokes: List<Stroke> = emptyList(), // points in SOURCE uv (0..1); width = fraction of the source short side; brush "solid" adds, "eraser" removes
)
// EditState gains: val mosaic: MosaicState = MosaicState()

// SRC/data/EditClipboard.kt — stub body in Task 0, real body in Task 3
object EditClipboard {
    val hasContent: Boolean
    fun copy(state: EditState)
    fun paste(into: EditState): EditState
}
// EditorScreen: menu "⋯" trên thanh trên có "Sao chép chỉnh sửa" (EditClipboard.copy(state)) và "Dán chỉnh sửa" (vm.applyStep { EditClipboard.paste(it) }, chỉ bật khi hasContent).
// EditorScreen: Tool.Mosaic("Che"); giữ `mosaicBrush: Stroke`; khi tool == Mosaic vẽ MosaicOverlay, tắt "giữ để so".

// SRC/ui/editor/tools/MosaicPanel.kt, MosaicOverlay.kt — stub
@Composable fun MosaicPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit)
@Composable fun MosaicOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier)
```
`LayerMath`, `LayerRenderer`, `LayersPanel` đã được vá tối thiểu cho `ShapeLayer` (kẹp cơ bản / không vẽ / không có điều khiển riêng).

---

### Task 1: Hình khối, hoà trộn, watermark lặp (nhánh A) — spec 07 §7.1, §7.4, §7.5

**Files:**
- Create: `SRC/engine/ShapeMath.kt`, `TEST/engine/ShapeMathTest.kt`
- Modify: `SRC/engine/LayerMath.kt`, `SRC/engine/LayerRenderer.kt`, `SRC/ui/editor/tools/LayersPanel.kt`, `TEST/engine/LayerMathTest.kt`

**Produces:**
```kotlin
object ShapeMath {
    val SHAPES = listOf("rect", "ellipse", "star", "heart", "arrow", "line")
    val BLENDS = listOf("normal", "multiply", "screen", "overlay", "softlight", "darken", "lighten")
    fun blendOrNormal(name: String): String            // unknown -> "normal"
    /** Closed outline in a unit box (-0.5..0.5 on both axes) as x0,y0,x1,y1…; "ellipse" and "rect" return 4 corner points. */
    fun outline(shape: String): FloatArray               // unknown shape -> rect
    /** Centres (x, y in 0..1) of a staggered watermark grid covering the output; always contains at least one point. */
    fun tileCentres(gap: Float, aspect: Float): List<Pair<Float, Float>>
}
```
- [ ] **Step 1: Test** — `blendOrNormal("bogus") == "normal"`, mọi phần tử của `BLENDS` trả về chính nó (Review Focus 2); `outline` của mọi shape có số phần tử chẵn ≥ 8, mọi toạ độ trong −0.5..0.5, shape lạ trả outline của `rect`; `star` có 10 đỉnh; `tileCentres(0.15f, 1f)` không rỗng, mọi điểm trong −0.1..1.1, hàng lẻ lệch nửa bước so với hàng chẵn; `tileCentres(NaN hoặc 0f, …)` vẫn trả ≥ 1 điểm và không quá 400 điểm. Trong `LayerMathTest` thêm: `clamp(ShapeLayer(id="s", aspect = 0f, scale = 99f, strokeWidth = Float.NaN))` → `aspect = 0.2f`, `scale = 2f`, `strokeWidth = 0f` (Review Focus 1); `move`/`transform` hoạt động với `ShapeLayer`.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `LayerRenderer`**: vẽ `ShapeLayer` (rect bo góc 0, ellipse bằng `drawOval`, các hình khác dựng `Path` từ `outline`; fill rồi stroke; bề rộng viền = `strokeWidth × min(w,h)`; `line` chỉ vẽ viền, mặc định dày 0,006 nếu `strokeWidth == 0`). `measure` cho `ShapeLayer` = nửa kích thước theo `scale` và `aspect`. **Hoà trộn:** mỗi layer vẽ trong `saveLayer` với `Paint().blendMode` tương ứng (`BlendMode.MULTIPLY/SCREEN/OVERLAY/SOFT_LIGHT/DARKEN/LIGHTEN`, API 29) khi `blend != "normal"`. **Watermark lặp:** `TextLayer.tile == true` → vẽ khối chữ tại mọi điểm của `tileCentres(tileGap, w/h)` với cùng góc xoay và độ trong; `cx/cy` bị bỏ qua.
- [ ] **Step 6: `LayersPanel`**: nút "Thêm hình" (mở hàng chip 6 hình: Chữ nhật, Elip, Sao, Tim, Mũi tên, Đường thẳng). Điều khiển `ShapeLayer`: 8 ô màu tô + "Không tô", màu viền, thanh "Viền", "Tỉ lệ", "Cỡ", "Độ trong". Mọi loại layer đang chọn có hàng chip "Hoà trộn" (Thường, Nhân, Sáng màn, Phủ, Sáng dịu, Tối hơn, Sáng hơn). `TextLayer` có công tắc "Lặp toàn ảnh (watermark)" và thanh "Khoảng cách" khi bật.
- [ ] **Step 7:** build. **Step 8:** commit `feat(layers): shapes, blend modes and tiled watermark`.

---

### Task 2: Cọ che — mosaic và làm mờ (nhánh B) — spec 05 §5.4

**Files:**
- Create: `SRC/engine/MosaicMask.kt`, `TEST/engine/MosaicMaskTest.kt`
- Modify: `SRC/engine/Shaders.kt`, `SRC/engine/EditRenderer.kt`, `SRC/ui/editor/tools/MosaicPanel.kt`, `SRC/ui/editor/tools/MosaicOverlay.kt`

**Consumes:** `MosaicState`, `Stroke`, `Geometry.outputToSource/sourceToOutput`, `previewBox`, `StrokeMath.append/simplify` (đợt 3).
**Produces:**
```kotlin
object MosaicMask {
    const val SIZE = 512
    /** Rasterises strokes into a SIZE×SIZE coverage mask (0..255, row-major, source uv space). Pure Kotlin: stamps round dots along each segment; "eraser" strokes clear. */
    fun rasterize(strokes: List<Stroke>, srcAspect: Float): ByteArray
    fun clamp(m: MosaicState): MosaicState                  // size 0.005..0.1, unknown style -> "pixel"
    /** Converts an output-space stroke (points 0..1 in the cropped image) into source uv using the current crop. */
    fun toSource(stroke: Stroke, srcW: Int, srcH: Int, crop: CropState): Stroke
}
```
- [ ] **Step 1: Test** — danh sách rỗng → mask toàn 0; một nét ngang giữa ảnh rộng 0.1 → điểm giữa = 255, góc trên trái = 0; nét `eraser` sau đó cắt qua → giao điểm = 0; nét 1 điểm tạo đĩa tròn; điểm ngoài 0..1 không ném lỗi; với `srcAspect = 2f` đĩa vẫn tròn trong không gian ảnh (bán kính theo x tính bằng texel bằng nửa bán kính theo y); `clamp` kẹp `size` và sửa `style` lạ; `toSource` với crop mặc định giữ nguyên điểm, với `flipH` thì `x → 1 − x`, với `quarterTurns = 1` khớp `Geometry.outputToSource` (Review Focus 3).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader/renderer**: texture mask R8 (`GL_R8`, `GL_RED`, lọc tuyến tính) tải lại khi `state.mosaic.strokes` đổi (so sánh tham chiếu như LUT/curve); uniform `uUseMosaic`, `uMosaicStyle` (0 pixel, 1 blur), `uMosaicSize`. Trong `main`, ngay sau khi tính `uv` và trước mọi chỉnh màu: `m = texture(uMask, uv).r`; nếu `m > 0`: pixel → lấy mẫu `textureLod(uSrc, (floor(uv·cells) + 0.5)/cells, 0)` với `cells = vec2(1/size)` đã chỉnh theo tỉ lệ ảnh để ô vuông; blur → `textureLod(uSrc, uv, lodFor(size))`; `c = mix(c, che, smoothstep(0.35, 0.65, m))`. Không đổi kết quả khi không có nét.
- [ ] **Step 6: `MosaicOverlay`**: kéo một ngón tạo nét (toạ độ ra → `MosaicMask.toSource`), thả tay → `vm.applyStep { it.copy(mosaic = it.mosaic.copy(strokes = it.mosaic.strokes + stroke)) }`; trong lúc kéo vẽ đường xem trước bán trong suốt. **`MosaicPanel`**: chip "Ô vuông" / "Làm mờ"; chip "Che" / "Tẩy"; thanh "Cỡ cọ" (0.01..0.15), "Mức che" (`size`, 0.005..0.1); nút "Hoàn tác nét", "Xoá hết".
- [ ] **Step 7:** build. **Step 8:** commit `feat(mosaic): pixelate and blur brush with a source-space mask`.

---

### Task 3: Chép–dán chỉnh sửa, xuất/nhập công thức (nhánh C) — spec 08 §8.5, 01 §1.8

**Files:**
- Modify: `SRC/data/EditClipboard.kt`, `SRC/data/PresetStore.kt`, `SRC/ui/editor/tools/FilterPanel.kt`, `TEST/data/PresetStoreTest.kt`
- Create: `TEST/data/EditClipboardTest.kt`

**Produces:**
```kotlin
object EditClipboard {   // in-memory, process lifetime
    val hasContent: Boolean
    fun copy(state: EditState)
    /** Takes adjust, curves, hsl, splitTone, selective and filter from the copied state; keeps the target's crop, localPoints, layers and mosaic. */
    fun paste(into: EditState): EditState
    fun clear()
}
// PresetStore
fun exportJson(preset: Preset): String                 // {"lumenPreset":1, "name":…, "adjust":…, "curves":…, "hsl":…, "splitTone":…, "filter":…}
fun importJson(text: String): Result<Preset>           // saves it under a new id; never throws
const val MAX_IMPORT_BYTES = 256 * 1024
```
- [ ] **Step 1: Test** — `paste` trước khi `copy` trả về nguyên trạng thái; sau `copy`, `paste` lấy đúng 6 nhóm và giữ `crop`, `localPoints`, `layers`, `mosaic` của đích (Review Focus 5); `clear` đặt `hasContent = false`. `exportJson` rồi `importJson` cho preset tương đương (khác `id`); `importJson` thất bại với: chuỗi rỗng, JSON hỏng, thiếu `"lumenPreset"`, `"lumenPreset": 2`, chuỗi dài hơn `MAX_IMPORT_BYTES` (Review Focus 4); bộ lọc `user:*` không có trên máy được đổi thành `none` khi nhập; preset nhập trùng tên được thêm hậu tố " (2)".
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `FilterPanel`** (nhóm "Công thức"): mỗi công thức có thêm "Xuất" (`ActivityResultContracts.CreateDocument("application/json")`, tên gợi ý `<tên>.lumenpreset.json`) trong menu giữ lâu cùng "Xoá"; nút "Nhập công thức" (`OpenDocument`, đọc theo khối, tối đa `MAX_IMPORT_BYTES`); lỗi hiện Toast "Không nhập được công thức: <lý do>".
- [ ] **Step 6:** build. **Step 7:** commit `feat(presets): copy/paste edits and preset file export/import`.

---

### Task 4: Nền ảnh ghép và nối kiểu phụ đề (nhánh D) — spec 08 §8.1, §8.2

**Files:**
- Create: `SRC/collage/CollageBackground.kt`, `TEST/collage/CollageBackgroundTest.kt`
- Modify: `SRC/model/Collage.kt`, `SRC/collage/StitchLayout.kt`, `SRC/collage/CollageRenderer.kt`, `SRC/ui/collage/CollageViewModel.kt`, `SRC/ui/collage/CollageScreen.kt`, `TEST/collage/StitchLayoutTest.kt`

**Produces:**
```kotlin
// model/Collage.kt — CollageState gains:
//   backgroundKind: String = "color"        // color | gradient | blur
//   background2: Long = 0xFFE8D5C4          // second gradient colour
//   gradientAngle: Float = 90f              // degrees, 0 = left→right, 90 = top→bottom
//   blurSlot: Int = 0                       // which photo is blurred for the "blur" background
//   subtitleBand: Float = 0f                // 0 = off; otherwise the fraction (0.08..0.5) of each later photo kept at the bottom, vertical stitch only
object CollageBackground {
    val GRADIENTS: List<Pair<Long, Long>>     // 8 preset colour pairs, own design
    /** Start and end points (x0, y0, x1, y1 in 0..1) of a linear gradient across the canvas for [angle]. */
    fun gradientLine(angle: Float): FloatArray
    fun clamp(state: CollageState): CollageState   // unknown kind -> "color", blurSlot into range, subtitleBand 0 or 0.08..0.5, NaN angle -> 90
}
// StitchLayout.compute gains a last parameter: subtitleBand: Float = 0f — when > 0 and vertical, every cell after the first keeps only the bottom band of its photo (cell height = scaled photo height × band). Result gains: val sourceTop: List<Float>  // per cell, fraction of the photo height where the visible part starts (0 for full photos).
```
- [ ] **Step 1: Test** — `gradientLine(0f)` = `(0, 0.5, 1, 0.5)`, `gradientLine(90f)` = `(0.5, 0, 0.5, 1)`, mọi góc cho toạ độ trong 0..1 và hai đầu đối xứng qua tâm; `clamp` sửa kind lạ, `blurSlot` âm/vượt số ảnh, `subtitleBand = 0.9f → 0.5f`, `0.01f → 0.08f`, NaN → 0; `GRADIENTS.size == 8`. `StitchLayoutTest`: với `subtitleBand = 0.2f` dọc, ảnh 1 giữ nguyên chiều cao, ảnh 2..n cao bằng 20% chiều cao đã co, `sourceTop = [0, 0.8, 0.8…]`; `subtitleBand` bị bỏ qua khi nối ngang; các test cũ vẫn pass (tham số mới có mặc định).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Renderer/ViewModel**: nền `gradient` (`LinearGradient` theo `gradientLine`), nền `blur` (ảnh `blurSlot` phủ kín canvas, thu nhỏ còn cạnh dài 64 px rồi phóng lại bằng lọc song tuyến, phủ thêm lớp đen 15% — không dùng `RenderEffect`, vì cần cả API 29 và canvas phần mềm khi xuất). Nối phụ đề: vẽ phần dưới của ảnh theo `sourceTop`.
- [ ] **Step 6: `CollageScreen`** (tab "Viền"): hàng chip nền "Màu" / "Chuyển màu" / "Ảnh mờ"; "Chuyển màu" hiện 8 cặp màu + thanh "Góc"; "Ảnh mờ" dùng ô đang chọn (hoặc ô đầu). Ở chế độ "Nối dọc" thêm công tắc "Kiểu phụ đề phim" và thanh "Chiều cao dải" (0.08..0.5).
- [ ] **Step 7:** build. **Step 8:** commit `feat(collage): gradient and blurred backgrounds, subtitle stitch`.

---

### Task 5: Gộp và chạy thử (tuần tự) — phiên điều phối
Gộp theo thứ tự Task 4, 3, 2, 1; test + build sau mỗi lần gộp; `lintDebug assembleRelease`; thử trên emulator: thêm hình + đổi hoà trộn + watermark lặp và xuất; che mosaic/làm mờ, xoay ảnh rồi kiểm tra vùng che bám đúng; chép chỉnh sửa từ nháp A dán sang nháp B; xuất rồi nhập lại công thức; nền chuyển màu và ảnh mờ cho ảnh ghép; nối phụ đề. Sửa lỗi, cập nhật `README.md` và `spec/STATUS.md`.
