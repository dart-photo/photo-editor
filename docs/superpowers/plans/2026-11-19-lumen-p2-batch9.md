# Lumen đợt 9 (P2: tách nền, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tách nền trên máy (06 §6.1–6.4): chạy model (U²-Netp cho chủ thể, MODNet cho chân dung), tinh chỉnh mask bằng cọ / nở-co / làm mềm / đảo, thay nền (trong suốt, màu, chuyển màu, làm mờ), viền + bóng chủ thể, và lưu chủ thể thành sticker dùng lại.

**Architecture:** Task 0 (đã có trên `main`, commit `fa1f686` + `2f0adcc`) thêm ONNX Runtime 1.32.0, hai model trong `assets/models` (xem `MODELS.md`), `ModelRunner` (đã cài đầy đủ), `CutoutState`, khối móc shader cuối pipeline và stub. Task 1–3 song song; Task 4 gộp và chạy thử.

**Tech Stack:** Kotlin, Compose, OpenGL ES 3.0, ONNX Runtime Android, kotlinx.serialization, JUnit 4.

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/06-cutout-bokeh-background.md` §6.1–6.4, `11-ai-models.md`.

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen`. `SRC/` = `app/src/main/java/app/lumen/editor/`, `TEST/` = `app/src/test/java/app/lumen/editor/`.

## Quy tắc cho agent task 1–3
- Chỉ sửa file trong mục **Files** của task mình; cần file khác thì dừng và báo.
- Trước lần build đầu: `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .`
- Build/test: `zsh scripts/gradle.sh testDebugUnitTest assembleDebug` (ngoài sandbox). Không dùng emulator/adb.
- TDD cho phần logic thuần: viết test trước, **chạy và thấy fail**, cài, thấy pass. ONNX Runtime và `Bitmap` không chạy được trong unit test JVM → tách phần tính toán ra hàm thuần trên `FloatArray`/`ByteArray`/`IntArray`.
- Commit: `git -c user.name=lumen -c user.email=lumen@localhost commit`, Conventional Commits.

## Global Constraints
- **Offline tuyệt đối:** không thêm quyền, không gọi mạng. Manifest đã gỡ `INTERNET`/`ACCESS_NETWORK_STATE` và provider telemetry của ONNX Runtime — không được đưa lại.
- Clean-room; miễn phí; không thêm thư viện ngoài ONNX Runtime đã có. Trường `@Serializable` mới phải có mặc định.
- Mask lấy mẫu theo **uv ảnh nguồn** (giống mask cọ che), nên bám theo cắt/xoay/hoá lỏng. Nét cọ tinh chỉnh lưu theo uv nguồn (`Geometry.outputToSource`).
- Mặc định (`background = "keep"`, viền 0, bóng 0) và khi chưa có mask: **ảnh giống hệt** trước đợt 9.
- Suy luận chạy ngoài luồng chính (`ModelRunner` đã dùng `Dispatchers.Default`); không chặn UI; báo lỗi bằng tiếng Việt.
- Nhãn tiếng Việt; định danh/comment tiếng Anh, một dòng, giải thích "vì sao". minSdk 29. Panel có nội dung đổi theo trạng thái: **cao cố định 270 dp**, cuộn được; hàng chip cuộn ngang.

## Review Focus
1. **Ảnh không có chủ thể** (mask gần rỗng, < 0,5 % điểm > 0,5) → báo "Không tìm thấy chủ thể", không lưu mask rỗng → test Task 1.
2. **Tỉ lệ ảnh lạ** (ảnh rất dài 1:4, ảnh 1×1 px) → kích thước tensor hợp lệ (MODNet: bội số 32, ≥ 32), không chia 0 → test Task 1.
3. **Nháp tham chiếu mask đã mất / file hỏng** → `MaskStore.load` trả null, trình chỉnh sửa vẫn mở, tách nền coi như chưa chạy → test Task 1.
4. **Xuất ảnh nền trong suốt sang JPEG** → không ra nền đen; PNG/WebP giữ alpha → Task 2.
5. **Nở/co, làm mềm cực trị** (shift ±1, feather 1) trên mask nhỏ → không vượt biên mảng, kết quả trong 0..255 → test Task 1.

---

### Task 0: Nền tảng (đã làm trên `main`)

```kotlin
// assets/models/u2netp.onnx (input "input.1" 1×3×320×320; first output "1959" 1×1×320×320), assets/models/modnet.onnx
// (input "input" 1×3×H×W, H/W multiples of 32, short side 512; output "output" 1×1×H×W alpha 0..1). Preprocessing: assets/models/MODELS.md.
class ModelRunner(context: Context) {   // SRC/engine/ai/ModelRunner.kt — implemented; LumenApp.models
    suspend fun run(model: String, inputName: String, input: FloatArray, shape: LongArray, outputName: String): FloatArray
    fun close()
}
class Mask(val width: Int, val height: Int, val alpha: ByteArray)   // SRC/engine/ai/Mask.kt; 255 = subject; laid out like the SOURCE image
object Segmenter { suspend fun segment(runner: ModelRunner, source: Bitmap, mode: String): Mask }      // stub, Task 1
object MaskRefine { fun compose(base: Mask, state: CutoutState, srcAspect: Float): Mask }              // stub, Task 1
class MaskStore(dir: File) { fun save(mask: Mask): String; fun load(id: String): Mask?; fun delete(id: String) }  // stub, Task 1; LumenApp.masks
object CutoutUniforms { fun onContextCreated(); fun bind(loc: (String) -> Int, s: EditState, mask: Mask?, offscreen: Boolean, showMask: Boolean) }  // stub, Task 2
object CutoutActions { suspend fun makeSticker(context: Context, vm: EditorViewModel): String }        // stub, Task 3 (returns a Vietnamese status)

// SRC/model/EditState.kt — EditState gains `cutout: CutoutState = CutoutState()`:
@Serializable data class CutoutState(
    val mode: String = "subject",            // subject (U²-Netp) | portrait (MODNet)
    val maskId: String? = null,              // MaskStore id, null until the model ran
    val strokes: List<Stroke> = emptyList(), // refine brush: "solid" adds, "eraser" removes; points SOURCE uv, width = fraction of source short side
    val feather: Float = 0.2f, val shift: Float = 0f, val invert: Boolean = false,
    val background: String = "keep",         // keep | transparent | color | gradient | blur
    val color: Long = 0xFFFFFFFF, val color2: Long = 0xFF8EC5FC, val angle: Float = 90f, val blur: Float = 0.6f,
    val outlineWidth: Float = 0f, val outlineColor: Long = 0xFFFFFFFF, val shadow: Float = 0f,
)

// SRC/ui/editor/EditorViewModel.kt — constructor gains masks: MaskStore?, models: ModelRunner?; public
//   var cutoutMask: Mask?  (refined mask for renderer/overlay), var cutoutBusy: Boolean, fun runCutout(mode: String)  — stubs, Task 1.
// SRC/engine/Shaders.kt — main ends with `fragColor = cutoutFx(clamp(c, 0.0, 1.0), uv, o);` hook inside `// >>> cutout block`.
// EditRenderer: @Volatile cutoutMask, showCutoutMask; draw() calls CutoutUniforms.bind(::loc, s, cutoutMask, offscreen, showMask = showCutoutMask && !offscreen);
//   onContextCreated() calls CutoutUniforms.onContextCreated(). EditorScreen passes vm.cutoutMask and (tool == Cutout) every update.
// Tool Cutout("Tách nền"); state cutoutBrush: Stroke (width 0.05); "hold to compare" off for it.
@Composable fun CutoutPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit)
@Composable fun CutoutOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier)
```

---

### Task 1: Mô hình tách, tinh chỉnh mask, lưu mask (nhánh A) — 06 §6.1–6.2

**Files:**
- Modify: `SRC/engine/ai/Segmenter.kt`, `SRC/engine/ai/MaskRefine.kt`, `SRC/data/MaskStore.kt`, `SRC/ui/editor/EditorViewModel.kt`
- Create: `SRC/engine/ai/SegmenterMath.kt`, `TEST/engine/ai/SegmenterMathTest.kt`, `TEST/engine/ai/MaskRefineTest.kt`, `TEST/data/MaskStoreTest.kt`

**Produces:**
```kotlin
object SegmenterMath {   // pure
    data class Spec(val model: String, val inputName: String, val outputName: String, val fixed: Int?, val shortSide: Int, val multiple: Int,
                    val mean: FloatArray, val std: FloatArray, val scaleByMax: Boolean, val minMaxOutput: Boolean)
    val SUBJECT: Spec   // u2netp.onnx, "input.1", "1959", fixed 320, ImageNet mean/std, scaleByMax true, minMaxOutput true
    val PORTRAIT: Spec  // modnet.onnx, "input", "output", fixed null, shortSide 512, multiple 32, mean/std 0.5, scaleByMax false, minMaxOutput false
    fun specFor(mode: String): Spec                                   // unknown -> SUBJECT
    fun inputSize(spec: Spec, w: Int, h: Int): Pair<Int, Int>         // fixed -> (fixed, fixed); else short side -> shortSide, both rounded DOWN to `multiple`, min `multiple`
    fun toTensor(argb: IntArray, w: Int, h: Int, spec: Spec): FloatArray     // argb already resized to inputSize; NCHW float, normalised per spec
    fun toMask(out: FloatArray, w: Int, h: Int, spec: Spec): ByteArray       // min-max (if set) or clamp 0..1 -> 0..255
    fun coverage(alpha: ByteArray): Float                              // fraction of pixels > 127
    /** Upsamples [mask] to the guide size and refines edges with a fast guided filter on the guide's luma (radius ~ 0.6% of the short side, eps 1e-3). */
    fun guidedUpsample(mask: ByteArray, mw: Int, mh: Int, guideLuma: FloatArray, gw: Int, gh: Int): ByteArray
}
object MaskRefine {
    /** Strokes (soft round dabs; solid = max, eraser = min) at mask resolution, then grow/shrink by |shift| × 1.5 % of the short side
     *  (max/min filter), feather by feather × 1.5 % (box blur ×2), then invert. Returns [base] itself when nothing applies. Pure. */
    fun compose(base: Mask, state: CutoutState, srcAspect: Float): Mask
}
class MaskStore(dir: File) {   // pure JVM: file = 8-byte header (w, h big-endian int) + GZIP'd alpha; id = random UUID; corrupt / missing -> null
    fun save(mask: Mask): String; fun load(id: String): Mask?; fun delete(id: String)
}
```
- [ ] **Step 1: Test** — `inputSize`: U²-Netp luôn 320×320; MODNet 1000×4000 → (512, 2048), 10×10 → (32, 32), cả hai bội số 32 (Review Focus 2); `toTensor` 1 điểm trắng/đen ra đúng giá trị chuẩn hoá ở đúng kênh (NCHW); `toMask` min-max đưa [0.2, 0.6] về [0, 255]; `coverage`; `guidedUpsample` giữ biên cứng của mask khi guide có cùng biên, kích thước ra đúng `gw×gh`. `MaskRefine`: không nét/shift 0/feather 0/invert false → trả đúng `base`; nét "solid" tô vào → tâm nét 255; "eraser" → 0; shift +1 nở vùng (coverage tăng), −1 co; feather 1 trên mask 8×8 không vượt biên, giá trị 0..255 (Review Focus 5); invert đảo. `MaskStore`: save/load khứ hồi đúng; id lạ / file rác → null (Review Focus 3).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `Segmenter.segment`** — thu `source` về `inputSize` (`Bitmap.createScaledBitmap`, lọc), `getPixels`, `toTensor`, `runner.run`, `toMask`, rồi `guidedUpsample` lên kích thước tối đa 1024 cạnh dài theo luma của ảnh thu nhỏ đó. Trả `Mask`.
- [ ] **Step 6: `EditorViewModel`** — khi nạp nháp: `masks?.load(state.cutout.maskId)`; mỗi khi `state.cutout` (hoặc mask gốc) đổi: tính `MaskRefine.compose` trên `Dispatchers.Default` (huỷ job cũ, như re-patch của sao chép), gán `cutoutMask`. `runCutout(mode)`: nếu `models`/`masks` null hoặc chưa có `preview` → `error`; `cutoutBusy = true`; `Segmenter.segment(models, preview, mode)`; `coverage < 0.005` → `error = "Không tìm thấy chủ thể"` (không lưu); ngược lại `masks.save` rồi `applyStep { cutout = cutout.copy(mode = mode, maskId = id, strokes = emptyList()) }`; lỗi model → `error = "Tách nền thất bại: …"`; luôn tắt `cutoutBusy`. Hoàn tác về trước khi chạy → `maskId` cũ → mask cũ (hoặc null).
- [ ] **Step 7:** build. **Step 8:** commit `feat(cutout): on-device segmentation, mask refine and mask store`.

---

### Task 2: Shader thay nền, panel, cọ tinh chỉnh, xuất trong suốt (nhánh B) — 06 §6.2–6.4

**Files:**
- Modify: `SRC/engine/CutoutUniforms.kt`, `SRC/engine/Shaders.kt` (**chỉ cutout block**), `SRC/ui/editor/tools/CutoutPanel.kt`, `SRC/ui/editor/tools/CutoutOverlay.kt`, `SRC/data/ImageIO.kt`
- Create: `SRC/engine/CutoutLook.kt`, `TEST/engine/CutoutLookTest.kt`

**Produces:**
```kotlin
object CutoutLook {   // pure
    val BACKGROUNDS: List<String>        // keep, transparent, color, gradient, blur
    /** Repairs a draft: unknown mode -> subject, unknown background -> keep, feather/blur/outline/shadow 0..1, shift -1..1, angle wrapped, NaN -> default. */
    fun clamp(c: CutoutState): CutoutState
    /** True when the cutout changes nothing in the render (no mask, or background keep with outline 0 and shadow 0). */
    fun isIdentity(c: CutoutState, hasMask: Boolean): Boolean
    /** True when the export should keep alpha (background transparent). */
    fun needsAlpha(c: CutoutState): Boolean
}
```
- [ ] **Step 1: Test** — `clamp` sửa giá trị lạ/NaN; `isIdentity` đúng khi không mask hoặc keep+0+0, sai khi viền > 0; `needsAlpha` chỉ đúng với "transparent".
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `CutoutUniforms` + shader** — texture `GL_R8` (đơn vị 6, `GL_UNPACK_ALIGNMENT 1`, lọc tuyến tính, có mipmap để lấy mẫu mờ cho bóng); tải lại khi tham chiếu `Mask` đổi; `onContextCreated` xoá id/cache; khôi phục `GL_TEXTURE0`. Trong `cutoutFx`: `a = texture(mask, uv).r` (uv nguồn sau hoá lỏng). Nền: keep → `c`; color → `mix(color, c, a)`; gradient → hai màu theo `angle` trên `o`; blur → `mix(regrade(textureLod(uSrc, uv, lodFor(0.01 + 0.06·blur))), c, a)` (dùng hàm `regrade` sẵn có để nền mờ cũng được chỉnh màu); transparent → alpha = a (khi offscreen trả màu **premultiplied** `c·a`, vì `Bitmap.copyPixelsFromBuffer` coi dữ liệu là premultiplied; trên màn hình trộn với ô bàn cờ xám). Viền: lấy max của mask tại 8 điểm trên vòng bán kính `outlineWidth × 2 %` cạnh ngắn → dải viền ở ngoài chủ thể, màu `outlineColor`. Bóng: mask lấy mẫu lệch (+1 %, +1,5 %) ở LOD mờ → làm tối nền theo `shadow`. `showMask` (đang mở công cụ, chỉ trên màn hình): phủ đỏ 35 % lên vùng `a < 0.5`. Không mask hoặc `isIdentity` → `vec4(c, 1.0)` (`uCutoutOn = 0`).
- [ ] **Step 6: `ImageIO`** — khi lưu JPEG một bitmap có alpha: vẽ lên nền trắng trước (Review Focus 4); PNG/WebP giữ alpha (WebP lossy vẫn giữ alpha trên API 30+).
- [ ] **Step 7: `CutoutPanel` (cao cố định 270 dp)** — chưa có mask: hai nút "Tách chủ thể" (`vm.runCutout("subject")`) và "Tách chân dung" (`"portrait"`), vòng xoay khi `vm.cutoutBusy`, dòng "Chạy trên máy, không gửi ảnh đi đâu." Có mask: chip "Thêm" / "Xoá" (cọ solid/eraser, qua `onBrush`) + "Cỡ cọ"; "Mềm viền" (feather), "Nở / co" (shift, `scale` 100), công tắc "Đảo vùng", nút "Tách lại" (chạy lại cùng chế độ) và "Đặt lại tinh chỉnh" (xoá nét, feather 0.2, shift 0, invert false); chip nền "Giữ nguyên", "Trong suốt", "Màu", "Chuyển màu", "Làm mờ" (+ ô màu / thanh "Độ mờ"); "Viền" (độ dày + 6 ô màu); "Bóng"; nút "Thành sticker" gọi `CutoutActions.makeSticker(context, vm)` trong coroutine và hiện chuỗi kết quả bên dưới. Chọn chip/nút = `vm.applyStep`; thanh = `vm.update` khi kéo, `vm.commit` khi thả.
- [ ] **Step 8: `CutoutOverlay`** — chỉ khi đã có mask: kéo một ngón vẽ nét với `brush` (toạ độ ra → nguồn qua `previewBox` + `Geometry.outputToSource`, width theo cạnh ngắn nguồn), thả tay → `vm.applyStep { cutout = cutout.copy(strokes = strokes + nét) }`; vẽ đường nét đang kéo và vòng tròn cỡ cọ. Không vẽ phủ mask (shader đã tô qua `showMask`).
- [ ] **Step 9:** build. **Step 10:** commit `feat(cutout): background replace, outline, shadow and refine brush`.

---

### Task 3: Sticker từ chủ thể (nhánh C) — 06 §6.2 "Thành sticker"

**Files:**
- Modify: `SRC/ui/editor/tools/CutoutActions.kt`, `SRC/ui/editor/tools/LayersPanel.kt`
- Create: `SRC/engine/CutoutSticker.kt`, `SRC/data/StickerLibrary.kt`, `TEST/engine/CutoutStickerTest.kt`, `TEST/data/StickerLibraryTest.kt`

**Produces:**
```kotlin
object CutoutSticker {   // pure
    /** Bounding box (x0, y0, x1, y1 exclusive) of alpha > 8 in [alpha] (w×h); null when empty. */
    fun bounds(alpha: ByteArray, w: Int, h: Int): IntArray?
    /** ARGB pixels of the photo cut to the box with alpha from the mask sampled bilinearly at photo resolution; a small transparent margin (2 % of the box). */
    fun cut(photo: IntArray, pw: Int, ph: Int, mask: Mask): Pair<IntArray, IntArray>?   // (pixels, intArrayOf(w, h)); null when the mask is empty
}
class StickerLibrary(dir: File) {   // pure JVM file list: PNG files written by the caller; newest first
    fun newFile(): File; fun list(): List<File>; fun delete(file: File): Boolean
}
```
- [ ] **Step 1: Test** — `bounds` của mask rỗng = null, của một ô vuông đúng toạ độ; `cut` cho kích thước = hộp + lề, alpha ngoài mask = 0, trong = 255, điểm ảnh đúng màu ảnh gốc; mask nhỏ hơn ảnh (lấy mẫu song tuyến) vẫn đúng hộp tỉ lệ. `StickerLibrary`: `newFile` trong `dir`, tên không trùng; `list` mới nhất trước, bỏ qua file không phải `.png`; `delete`.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `CutoutActions.makeSticker`** — `vm.preview` + `vm.cutoutMask` (null → "Chưa tách nền"), `getPixels` → `CutoutSticker.cut` → `Bitmap` ARGB → PNG vào `StickerLibrary(File(context.filesDir, "my-stickers")).newFile()` trên `Dispatchers.IO` → trả "Đã lưu vào Sticker của tôi". Lỗi → "Không lưu được sticker".
- [ ] **Step 6: `LayersPanel`** — mục "Sticker của tôi" (chỉ hiện khi có file): hàng ngang thumbnail (≤ 64 dp, khoá = đường dẫn file); chạm → `vm.addImageLayer(Uri.fromFile(file))`; giữ lâu → hỏi "Xoá sticker này?" rồi xoá. Đọc danh sách khi panel mở và sau khi xoá.
- [ ] **Step 7:** build. **Step 8:** commit `feat(cutout): save the subject as a reusable sticker`.

---

### Task 4: Gộp và chạy thử (tuần tự) — phiên điều phối
- [ ] Gộp theo thứ tự 3, 2, 1 (`--no-ff`), test sau mỗi lần gộp. `testDebugUnitTest lintDebug assembleDebug assembleRelease`; kiểm tra lại manifest gộp không có quyền nào.
- [ ] Emulator: tách chủ thể và chân dung, thời gian suy luận, tinh chỉnh cọ, nở/co/mềm, các kiểu nền, viền, bóng, xuất PNG trong suốt và JPEG, thành sticker rồi chèn vào ảnh khác; hoàn tác/làm lại; mở lại nháp.
- [ ] Sửa lỗi, cập nhật `spec/STATUS.md` và README (kèm giấy phép model), commit.
