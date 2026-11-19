# Lumen đợt 7 (P1, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm 5 nhóm P1: hiệu ứng ánh sáng; sửa méo ống kính + kéo dài; mở rộng khung không AI + cỡ canvas mẫu; histogram + gợi ý lần đầu; ô ghép đa giác.

**Architecture:** Task 0 (đã có trên `main`, commit `8d6c371`) tạo trường dữ liệu, hàm móc trong shader và stub. Task 1–5 song song, mỗi task một worktree, chỉ sửa file của mình. Task 6 gộp và chạy thử.

**Tech Stack:** Kotlin, Compose, OpenGL ES 3.0, kotlinx.serialization, JUnit 4.

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/` (README, 00–12, STATUS.md).

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen`. `SRC/` = `app/src/main/java/app/lumen/editor/`, `TEST/` = `app/src/test/java/app/lumen/editor/`.

## Quy tắc cho agent task 1–5
- Chỉ sửa file trong mục **Files** của task mình; cần file khác thì dừng và báo.
- Trước lần build đầu: `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .`
- Build/test: `zsh scripts/gradle.sh testDebugUnitTest assembleDebug` (ngoài sandbox). Không dùng emulator/adb.
- TDD: viết test trước, **chạy và thấy fail**, cài, thấy pass.
- Commit: `git -c user.name=lumen -c user.email=lumen@localhost commit`, Conventional Commits.
- **Shader:** Task 1 và 2 cùng sửa `Shaders.kt` nhưng mỗi task chỉ sửa **bên trong khối có đánh dấu** của mình (`// >>> light block` … `// <<< light block`, `// >>> lens block` … `// <<< lens block`); uniform của task khai báo trong khối đó. Không sửa chỗ gọi hàm móc hay phần còn lại của shader. Lỗi GLSL chỉ lộ khi chạy: đọc lại từng dòng; GLSL ES 3.00 không tự đổi int↔float; mọi uniform khai báo phải được đặt tên giống hệt trong binder.

## Global Constraints
- Clean-room: không đọc APK Xingtu, không chép code/shader/tài nguyên của Xingtu. Preset màu, kiểu rò sáng, mẫu ô ghép đều tự thiết kế.
- Offline: không thêm quyền vào manifest, không gọi mạng. Miễn phí: không VIP, không giới hạn, không watermark tự động.
- Không thêm thư viện. Trường mới trong lớp `@Serializable` phải có giá trị mặc định.
- Vị trí đặt trên ảnh lưu trong **toạ độ ảnh nguồn (uv 0..1)** để bám theo ảnh khi cắt/xoay (`Geometry.outputToSource` / `sourceToOutput`).
- Nhãn giao diện tiếng Việt; định danh và comment tiếng Anh; comment một dòng, giải thích "vì sao".
- minSdk 29. Logic thuần không import `android.*`. Khoá trong danh sách Lazy duy nhất. Panel cao tối đa ~270 dp và cuộn được; panel có nội dung thay đổi theo lựa chọn thì dùng **chiều cao cố định** 270 dp (tránh ảnh nhảy cỡ dưới ngón tay — lỗi đã gặp ở đợt 6). Hàng nút/chip ngang phải cuộn ngang được.
- Trạng thái mặc định (mọi cường độ 0 / "none") phải cho **kết quả giống hệt** trước đợt 7.

## Review Focus
1. **Giá trị cực trị / NaN trong nháp** (k1 = ±1, amount = 1, cường độ NaN, id preset lạ, quá nhiều điểm sáng) được kẹp/sửa, không crash, không tô đen → test Task 1, 2.
2. **Ánh xạ hình học đi–về** (`outputToSource` rồi `sourceToOutput`) vẫn khớp khi bật méo ống kính và kéo dài, để các overlay cũ (điểm cục bộ, cọ che, sao chép, hoá lỏng) vẫn đúng chỗ → test Task 2.
3. **Méo thùng mạnh không lộ góc đen** (tự phóng để góc ảnh vẫn nằm trong ảnh nguồn) → test Task 2.
4. **File gợi ý / histogram với đầu vào hỏng** (file JSON hỏng, ảnh rỗng) không crash → test Task 4.
5. **Ô đa giác thoái hoá** (kéo đường chia sát mép, khoảng cách lớn làm ô co về 0) không crash, ô vẫn có diện tích ≥ 0 và chạm không lỗi → test Task 5.

---

### Task 0: Nền tảng (đã làm trên `main`)

```kotlin
// SRC/model/EditState.kt
// CropState gains: lensK1, lensK2 (-1..1, source space, k1 > 0 removes barrel), lensVignette (-1..1, > 0 brightens corners),
//   stretchTop = 0.55f, stretchBottom = 0.95f (band in the CROPPED, UNSTRETCHED output, 0..1), stretchAmount = 0f (0..1: band grows by up to 100 %).
//   fun fullCanvas(): CropState  // no crop and no stretch; used by the Crop tab (EditRenderer.drawToScreen, previewBox)
// EditState gains: val light: LightState = LightState()
@Serializable data class LightState(val rays: RayLight = RayLight(), val ambient: AmbientLight = AmbientLight(), val spots: List<SpotLight> = emptyList(), val leak: LeakLight = LeakLight())
@Serializable data class RayLight(val x: Float = 0.2f, val y: Float = 0.1f, val angle: Float = 60f /* deg, 0 = right, 90 = down */, val spread: Float = 0.4f /* 0..1, 1 = 180° */, val length: Float = 0.9f /* of source diagonal, 0.1..1.5 */, val intensity: Float = 0f, val color: Long = 0xFFFFF1D6)
@Serializable data class AmbientLight(val id: String = "none", val intensity: Float = 0.5f, val angle: Float = 45f)
@Serializable data class SpotLight(val x: Float, val y: Float, val radius: Float = 0.2f /* of source short side */, val exposure: Float = 0.5f, val warmth: Float = 0f) { companion object { const val MAX = 4 } }
@Serializable data class LeakLight(val id: String = "none", val intensity: Float = 0.6f, val x: Float = 0.85f, val y: Float = 0.15f)
// EditClipboard.paste also takes light.ambient and light.leak (rays and spots stay with the photo).

// SRC/engine/Shaders.kt — hook functions (identity today), each inside its marked block:
//   vec2 lensSrc(vec2 uv)             end of canvasToSrc: source uv after canvas mapping -> uv to sample
//   vec2 stretchOut(vec2 o)           start of main: final (stretched) output coord -> unstretched output coord (all later code uses the unstretched o)
//   vec3 lensTone(vec3 c, vec2 uv)    wraps the first source sample in main
//   vec3 lightFx(vec3 c, vec2 o, vec2 uv)  after fade, before art effects; o = unstretched output coord, uv = source uv (after warp)
// SRC/engine/EditRenderer.kt draw(): LensUniforms.bind(::loc, s, srcW, srcH); LightUniforms.bind(::loc, s, srcW, srcH)
object LensUniforms { fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) }   // stub, Task 2
object LightUniforms { fun bind(loc: (String) -> Int, s: EditState, srcW: Int, srcH: Int) }  // stub, Task 1

// SRC/ui/editor/EditorScreen.kt — Tool gains LightFx("Hiệu ứng sáng"), Lens("Ống kính"), Stretch("Kéo dài"); "hold to compare" off for LightFx and Stretch.
// state lightTarget: String?  ("rays" | "ambient" | "spots" | "spot:<index>" | "leak"; null = nothing picked)
@Composable fun LightPanel(state: EditState, vm: EditorViewModel, target: String?, onTarget: (String?) -> Unit)
@Composable fun LightOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, target: String?, onTarget: (String?) -> Unit, modifier: Modifier)
@Composable fun LensPanel(state: EditState, vm: EditorViewModel)
@Composable fun StretchPanel(state: EditState, vm: EditorViewModel)
@Composable fun StretchOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, modifier: Modifier)
// Above the panel: HintBanner("compare", …) on Adjust, HintBanner("curve-points", …) on Curves; HistogramStrip(previewView, state, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) on Adjust and Curves.
@Composable fun HistogramStrip(previewView: PreviewView, state: EditState, modifier: Modifier = Modifier)  // SRC/ui/editor/HistogramStrip.kt, stub
@Composable fun HintBanner(id: String, text: String, modifier: Modifier = Modifier)                        // SRC/ui/common/HintBanner.kt, stub
```

---

### Task 1: Hiệu ứng ánh sáng (nhánh A) — spec 01 §1.12

**Files:**
- Create: `SRC/engine/LightFx.kt`, `TEST/engine/LightFxTest.kt`
- Modify: `SRC/engine/LightUniforms.kt`, `SRC/engine/Shaders.kt` (**chỉ trong light block**)
- Modify: `SRC/ui/editor/tools/LightPanel.kt`, `LightOverlay.kt`

**Produces:**
```kotlin
object LightFx {
    data class Ambient(val id: String, val label: String, val colorA: Long, val colorB: Long)
    data class Leak(val id: String, val label: String, val code: Int)   // code > 0 is passed to the shader
    val AMBIENTS: List<Ambient>   // ≥ 6 self-designed pairs: e.g. "sunset" Hoàng hôn, "golden" Nắng vàng, "dawn" Bình minh, "neon" Neon, "forest" Rừng, "cool" Lạnh
    val LEAKS: List<Leak>         // ≥ 4: e.g. "warm" Rò sáng ấm, "rose" Hồng, "rainbow" Cầu vồng, "flare" Loé ống kính
    /** Repairs a draft: intensities 0..1, ray length 0.1..1.5, spread 0..1, angle wrapped to -180..180, spot radius 0.03..0.6,
     *  exposure/warmth -1..1, positions -0.5..1.5, NaN -> default, unknown ids -> "none", at most SpotLight.MAX spots (keep the first). */
    fun clamp(l: LightState): LightState
    /** True when nothing would change the image (rays.intensity 0, ambient "none" or 0, no spots, leak "none" or 0). */
    fun isIdentity(l: LightState): Boolean
}
```
- [ ] **Step 1: Test** — `clamp`: NaN cường độ → mặc định, id lạ → "none", 6 spot → giữ 4 spot đầu, góc 400° → 40°, bán kính 5 → 0.6 (Review Focus 1); `isIdentity(LightState())` đúng, có 1 spot thì sai, ambient "sunset" cường độ 0 thì vẫn đúng; id trong `AMBIENTS` và `LEAKS` là duy nhất, nhãn không rỗng, `code` của leak khác 0 và duy nhất.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader (light block) + `LightUniforms`** — `bind` dùng `LightFx.clamp`; khi `isIdentity` đặt `uLightOn = 0` và `lightFx` trả `c` ngay. Khoảng cách tính theo cạnh ngắn ảnh nguồn (dùng tỉ lệ `srcW/srcH`) để hình tròn vẫn tròn. Gợi ý xử lý (tự cài, không chép):
  - **Tia sáng:** với pixel ở `uv`, vector từ nguồn sáng tới pixel; trọng số nón = `smoothstep` theo góc lệch so với `angle` (nửa độ rộng = `spread × 90°`); suy giảm theo khoảng cách/`length`; cường độ tia = trung bình ~16–24 mẫu độ sáng đã ngưỡng (`smoothstep(0.55, 0.95, L)` trên `textureLod` mờ) dọc đoạn từ pixel về nguồn, cộng một vân tia theo góc (`hash` theo góc lượng tử) để có tia cả khi ảnh không có vùng sáng. Cộng `color × …× intensity` (kiểu screen).
  - **Không khí:** gradient `colorA → colorB` theo `angle` trên toàn ảnh (toạ độ `o`), trộn screen + soft-light với `intensity`.
  - **Điểm sáng:** tối đa 4; trong vòng `radius` (suy giảm mượt): phơi sáng `× 2^(exposure × w)`, ấm/lạnh dịch R/B theo `warmth × w`.
  - **Rò sáng:** mỗi `code` một hàm thủ tục từ điểm neo (vệt màu ấm mờ; vệt hồng; dải cầu vồng; loé ống kính = lõi sáng + vài vòng "bóng ma" dọc đường qua tâm ảnh), trộn screen với `intensity`.
- [ ] **Step 6: `LightPanel` (chiều cao cố định 270 dp)** — hàng chip mục: "Tia sáng", "Không khí", "Điểm sáng", "Rò sáng" (đặt `target` = "rays" / "ambient" / "spots" / "leak"). Tia sáng: "Cường độ", "Độ rộng", "Độ dài", 6 ô màu. Không khí: chip preset (gồm "Không"), "Cường độ", "Hướng". Điểm sáng: khi `target = "spot:<i>"` có "Phơi sáng", "Ấm / lạnh", "Bán kính", nút "Xoá điểm"; khi chưa chọn: "Chạm vào ảnh để thêm điểm sáng (tối đa 4)." Rò sáng: chip kiểu (gồm "Không"), "Cường độ". Kéo thanh = `vm.update`, thả = `vm.commit`; chọn chip = `vm.applyStep`.
- [ ] **Step 7: `LightOverlay`** — chuyển toạ độ qua `previewBox(…, fullCanvas = false)` + `Geometry.outputToSource` / `sourceToOutput`. "rays": tay cầm tròn ở nguồn sáng (kéo để dời) và tay cầm ở cuối đường hướng (kéo để đổi `angle` và `length`). "spots"/"spot:<i>": vẽ vòng của mọi điểm; chạm chỗ trống thêm điểm (nếu < 4) và chọn nó; chạm vào vòng để chọn; kéo vòng đang chọn để dời. "leak": tay cầm ở điểm neo. Mỗi lần thả tay `vm.commit()`; thêm điểm dùng `vm.applyStep`.
- [ ] **Step 8:** build. **Step 9:** commit `feat(light): rays, ambient wash, light spots and leaks`.

---

### Task 2: Sửa méo ống kính và kéo dài (nhánh B) — spec 02 §2.3, 04 §4.5

**Files:**
- Modify: `SRC/engine/Geometry.kt`, `SRC/engine/LensUniforms.kt`, `SRC/engine/Shaders.kt` (**chỉ trong lens block**)
- Modify: `SRC/ui/editor/tools/LensPanel.kt`, `StretchPanel.kt`, `StretchOverlay.kt`
- Create: `TEST/engine/LensStretchTest.kt`

**Produces (Geometry, công thức phải giống hệt shader):**
```kotlin
object Geometry {
    /** Source uv -> lens-corrected source uv to sample. d = (uv - 0.5) scaled by the source aspect so circles stay round,
     *  r = |d| / |corner d| (1 at the corners); f(r) = 1 + 0.3·k1·r² + 0.15·k2·r⁴; s = max(f(1), 1) so corners never sample outside;
     *  result = 0.5 + (uv - 0.5) · f(r) / s. Identity when k1 = k2 = 0. k1, k2 are clamped to -1..1 (NaN -> 0). */
    fun lensMap(u: Float, v: Float, k1: Float, k2: Float, srcAspect: Float): Pair<Float, Float>
    /** Inverse of [lensMap] by a few Newton/fixed-point steps; error < 1e-4 inside the image. */
    fun lensUnmap(u: Float, v: Float, k1: Float, k2: Float, srcAspect: Float): Pair<Float, Float>
    /** Height factor of the stretched output: 1 + amount · (bottom - top). Repairs the band: top/bottom clamped 0..1 and ordered, gap ≥ 0.02; amount clamped 0..1, NaN -> 0. */
    fun stretchFactor(crop: CropState): Float
    /** Final (stretched) output y (0..1) -> unstretched output y; piecewise linear, monotonic, 0 -> 0, 1 -> 1. */
    fun unstretchY(y: Float, crop: CropState): Float
    fun stretchY(y: Float, crop: CropState): Float   // inverse
}
// Changes to existing functions:
//  outputSize: height × stretchFactor (then the maxSide cap). Every caller (renderer, export, overlays, frames, layers) picks it up.
//  outputToSource: oy = unstretchY(oy) first; lensMap last.   sourceToOutput: lensUnmap first; stretchY last.
```
- [ ] **Step 1: Test** — mặc định: `lensMap` là đồng nhất, `stretchFactor = 1`, `outputSize` không đổi; `amount = 1, top 0.5, bottom 0.9` → chiều cao ×1.4; `unstretchY` đơn điệu, 0→0, 1→1, điểm dưới dải dịch đúng; đi–về `outputToSource`→`sourceToOutput` sai số < 1e-3 trên lưới 9×9 với k1 = 0.8, k2 = −0.5, amount = 0.6, kết hợp xoay 90° và phối cảnh (Review Focus 2); k1 = 1 → `lensMap` của 4 góc nằm trong 0..1 (Review Focus 3); NaN / k1 = 5 / top > bottom được sửa (Review Focus 1).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader (lens block) + `LensUniforms`** — uniform cho k1, k2, tỉ lệ nguồn, vignette ống kính và dải kéo dài (top, bottom, amount, factor); `lensSrc` = `lensMap`; `stretchOut` = `unstretchY` trên trục y; `lensTone`: `c × (1 + 0.8 · lensVignette · r²)` (r như trên, tính tại `uv`), kẹp 0..1. Đồng nhất khi mọi giá trị 0.
- [ ] **Step 6: `LensPanel`** — thanh "Méo thùng / gối" (k1), "Méo bậc cao" (k2), "Tối góc ống kính" (lensVignette), nút "Đặt lại ống kính".
- [ ] **Step 7: `StretchOverlay` + `StretchPanel`** — hai đường ngang (vị trí hiển thị = `stretchY` của top và của bottom, trong khung ảnh của `previewBox`), kéo từng đường để đổi `stretchTop` / `stretchBottom` (đổi ngược về toạ độ chưa kéo dài; giữ khoảng cách ≥ 0.02), tô mờ nhẹ vùng dải. Panel (chiều cao cố định): "Kéo dài" (amount), nút "Đặt lại", dòng "Kéo hai đường để chọn vùng cần kéo dài."
- [ ] **Step 8:** build. **Step 9:** commit `feat(geometry): lens correction and band stretch`.

---

### Task 3: Mở rộng khung không AI và cỡ canvas mẫu (nhánh C) — spec 02 §2.4, §2.5

**Files:**
- Modify: `SRC/engine/FrameMath.kt`, `SRC/engine/FrameRenderer.kt`, `SRC/ui/editor/tools/FramePanel.kt`, `TEST/engine/FrameMathTest.kt`

**Produces:**
```kotlin
// FrameState.background gains two values (no model change): "mirror" (reflect the photo into the padding) and "edge" (stretch the outermost pixels outward, then blur).
object FrameMath {
    data class SizePreset(val label: String, val w: Int, val h: Int)
    /** Self-defined list: Gốc (0:0), 1:1, 4:5, 3:4, 2:3, 9:16, 16:9, "Ảnh bìa FB" 820×312, "Story" 1080×1920, "Bài đăng" 1080×1350, "A4" 1000×1414, "Bưu thiếp" 3×2. */
    val SIZE_PRESETS: List<SizePreset>
    /** Reflects x into 0..size (…, 2, 1, 0 | 0, 1, 2 … size | size, size-1 …); used for the mirror fill. NaN -> 0. */
    fun mirror(x: Float, size: Float): Float
}
```
- [ ] **Step 1: Test** — `SIZE_PRESETS`: nhãn duy nhất, `w,h ≥ 0`, có "Gốc"; `mirror(-3, 10) = 3`, `mirror(12, 10) = 8`, `mirror(25, 10) = 5`, `mirror(NaN, 10) = 0`; test FrameMath cũ vẫn pass.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `FrameRenderer`** — nền "mirror": vẽ ảnh và 8 bản lật (ngang/dọc/cả hai) quanh nó, cùng tỉ lệ và vị trí với ảnh đặt trong khung, để nội dung nối tiếp qua mép; "edge": kéo dãn dải biên ngoài cùng (vài pixel) ra lề rồi làm mờ (cùng kỹ thuật thu nhỏ/phóng lại như nền "blur"). Bo góc và bóng vẫn áp lên ảnh chính. Khung cũ ("color", "gradient", "blur") không đổi.
- [ ] **Step 6: `FramePanel`** — chip tỉ lệ lấy từ `SIZE_PRESETS` (cuộn ngang); chip nền thêm "Gương" và "Kéo biên"; mục "Tuỳ chỉnh": hai ô số rộng × cao (px, 1..20000) đặt `aspectW/aspectH`.
- [ ] **Step 7:** build. **Step 8:** commit `feat(frame): mirror and edge fills, size presets`.

---

### Task 4: Histogram và gợi ý lần đầu (nhánh D) — spec 01 (histogram), 10 §10.8

**Files:**
- Create: `SRC/engine/Histogram.kt`, `SRC/data/HintStore.kt`, `TEST/engine/HistogramTest.kt`, `TEST/data/HintStoreTest.kt`
- Modify: `SRC/ui/editor/HistogramStrip.kt`, `SRC/ui/common/HintBanner.kt`

**Produces:**
```kotlin
class Histogram(val r: IntArray, val g: IntArray, val b: IntArray, val luma: IntArray /* 256 bins each */, val total: Int) {
    val clippedShadows: Float     // fraction of pixels with luma bin 0
    val clippedHighlights: Float  // fraction with luma bin 255
    companion object {
        /** ARGB pixels; luma = round(0.2126 R + 0.7152 G + 0.0722 B). Empty input -> all zeros, total 0, fractions 0. */
        fun of(argb: IntArray): Histogram
    }
}
class HintStore(private val file: java.io.File) {   // JSON list of dismissed ids; pure JVM
    fun isDismissed(id: String): Boolean
    fun dismiss(id: String)                          // persists immediately; unreadable/corrupt file = nothing dismissed, overwritten on next dismiss
}
```
- [ ] **Step 1: Test** — `Histogram.of`: ảnh toàn đen → `luma[0] = N`, `clippedShadows = 1`; ảnh trộn biết trước → đúng số đếm từng kênh; mảng rỗng → không chia cho 0 (Review Focus 4). `HintStore`: dismiss rồi tạo instance mới cùng file → vẫn dismissed; file rác → không ném lỗi, coi như chưa dismiss; id có dấu ngoặc kép/Unicode.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `HistogramStrip`** — `LaunchedEffect(state)`: chờ ~250 ms (gom thay đổi), `previewView.render(null, 256)` trong `runCatching` (GL chưa sẵn sàng → bỏ qua), tính `Histogram.of` trên `Dispatchers.Default`, `recycle` bitmap. Vẽ cao 56 dp: vùng luma xám + 3 đường R/G/B mờ, chuẩn hoá theo bin cao nhất (bỏ bin 0 và 255 khi chuẩn hoá để vùng cắt không đè bẹp phần còn lại); hai tam giác nhỏ ở góc sáng lên khi phần cắt > 0.5 %. Có `contentDescription` "Biểu đồ histogram".
- [ ] **Step 6: `HintBanner`** — `HintStore(File(context.filesDir, "hints.json"))` nhớ qua `remember`; nếu chưa dismiss: hàng chữ nhỏ + nút "Đã hiểu" (dismiss rồi ẩn ngay). Không chiếm chỗ khi đã ẩn.
- [ ] **Step 7:** build. **Step 8:** commit `feat(editor): live histogram and one-time hints`.

---

### Task 5: Ô ghép đa giác (nhánh E) — spec 08 §8.1

**Files:**
- Modify: `SRC/model/Collage.kt`, `SRC/collage/CollageTemplates.kt`, `SRC/collage/CollageRenderer.kt`, `SRC/ui/collage/CollageScreen.kt`, `SRC/ui/collage/CollageViewModel.kt`
- Create: `SRC/collage/PolyLayout.kt`, `TEST/collage/PolyLayoutTest.kt`
- (Đọc thêm `CollageLayout.kt`, `TemplateRanking.kt`, `data/CollageTemplateStore.kt` để hiểu; được sửa `CollageLayout.kt` nếu cần chung đường tính ô.)

**Produces:**
```kotlin
// model/Collage.kt — CollageState gains: val poly: PolyLayout? = null   (non-null: Grid mode uses these polygon cells instead of `root`)
@Serializable data class PolyLayout(
    val points: List<Float>,          // x0, y0, x1, y1 … normalised to the canvas (0..1)
    val cells: List<List<Int>>,       // each cell = point indices in order; cell i shows image slot i
    val handles: List<PolyHandle> = emptyList(),
)
@Serializable data class PolyHandle(val points: List<Int>, val axis: String /* "x" | "y" */, val min: Float = 0.1f, val max: Float = 0.9f)
// collage/PolyLayout.kt (pure):
object PolyLayouts {
    val TEMPLATES: Map<Int, List<Pair<String, PolyLayout>>>   // photo count (2..5) -> (templateId, layout); ≥ 8 self-designed diagonal/slanted layouts in total
    fun cellPolygon(layout: PolyLayout, cell: Int, aspect: Float, spacing: Float): FloatArray  // canvas-normalised polygon inset by spacing (short-side fraction); a cell that collapses returns its centroid repeated (area 0), never NaN
    fun contains(poly: FloatArray, x: Float, y: Float): Boolean                                  // even-odd
    fun bounds(poly: FloatArray): FloatArray                                                     // minX, minY, maxX, maxY
    fun drag(layout: PolyLayout, handle: Int, value: Float): PolyLayout                          // moves the handle's points along its axis to `value`, clamped to min..max
}
```
- [ ] **Step 1: Test** — mỗi mẫu: số ô = số ảnh, chỉ số điểm hợp lệ, tổng diện tích các ô (spacing 0) ≈ 1 (±0.01), không ô nào âm; `contains` đúng với tam giác/tứ giác; `cellPolygon` với spacing 0.2 không NaN, diện tích ≥ 0 (Review Focus 5); `drag` kẹp vào `min..max` và chỉ dời đúng các điểm của handle; trạng thái cũ không có `poly` vẫn đọc được (JSON không có trường `poly`).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Mẫu + render** — thêm mẫu đa giác vào danh sách mẫu của số ảnh tương ứng (chọn mẫu đa giác → `poly` khác null, chọn mẫu cây → `poly = null`). `CollageRenderer` cắt mỗi ảnh theo `Path` của `cellPolygon` (bo góc bằng `CornerPathEffect` theo `cornerRadius`), ảnh phủ kín hình bao của ô rồi áp zoom/pan/lật/xoay như ô chữ nhật. Xem trước và xuất dùng cùng đường.
- [ ] **Step 6: Tương tác** — chạm chọn ô bằng `contains`; kéo/chụm trong ô như ô thường; giữ lâu rồi kéo sang ô khác để đổi chỗ (dùng lại logic sẵn có); chấm tròn tại trung điểm mỗi handle, kéo để `drag`. Thêm `HintBanner("collage-divider", "Kéo chấm tròn để đổi cỡ ô.")` trên màn ghép ở chế độ lưới.
- [ ] **Step 7:** build. **Step 8:** commit `feat(collage): polygon and diagonal cell layouts`.

---

### Task 6: Gộp và chạy thử (tuần tự) — phiên điều phối
- [ ] Gộp theo thứ tự 5, 4, 3, 2, 1 (`--no-ff`), test sau mỗi lần gộp; xung đột trong `Shaders.kt` chỉ có thể ở hai khối đánh dấu.
- [ ] `testDebugUnitTest lintDebug assembleDebug assembleRelease`.
- [ ] Emulator: tia sáng / không khí / điểm sáng / rò sáng (shader biên dịch, kéo tay cầm); méo ống kính ±, kéo dài (ảnh cao lên, overlay cũ vẫn đúng chỗ, xuất đúng cỡ); khung "Gương" và "Kéo biên", cỡ mẫu; histogram đổi khi kéo phơi sáng; gợi ý hiện một lần; ghép đa giác (chọn mẫu, kéo handle, đổi chỗ, xuất).
- [ ] Sửa lỗi, cập nhật `spec/STATUS.md` và README, commit.
