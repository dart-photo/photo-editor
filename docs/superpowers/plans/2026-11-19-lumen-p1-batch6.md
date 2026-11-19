# Lumen đợt 6 (P1, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm 4 nhóm P1: hoá lỏng + chỉnh dáng thủ công; sao chép / vá ảnh; mask hình cho layer; sửa hàng loạt nhiều ảnh.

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
- Clean-room: không đọc APK Xingtu, không chép code/shader/tài nguyên của Xingtu.
- Offline: không thêm quyền vào manifest, không gọi mạng.
- Miễn phí: không cờ VIP/Pro, không giới hạn số lần, không watermark tự động, không quảng cáo.
- Không thêm thư viện.
- Trường mới trong lớp `@Serializable` phải có giá trị mặc định.
- Tham số không gian lưu dạng chuẩn hoá. Nét cọ trên ảnh lưu trong **toạ độ ảnh nguồn (uv 0..1)** để bám theo ảnh khi cắt/xoay (dùng `Geometry.outputToSource` như cọ che `MosaicMask.toSource`).
- Nhãn giao diện tiếng Việt; định danh và comment tiếng Anh; comment một dòng, giải thích "vì sao".
- minSdk 29: không dùng API mới hơn 29 nếu không kiểm tra `Build.VERSION.SDK_INT`.
- Khoá trong danh sách Lazy phải duy nhất. Logic thuần không import `android.*`. Panel công cụ cao tối đa ~270 dp, cuộn được; hàng nút nằm ngang phải cuộn ngang được.

## Review Focus
1. **Trường dịch chuyển cực mạnh** (nhiều nét đẩy chồng nhau) không được làm điểm lấy mẫu chạy ra ngoài ảnh tạo vệt đen hay NaN → test Task 1.
2. **Nét sao chép có nguồn nằm ngoài ảnh** (độ lệch đưa vùng nguồn ra ngoài 0..1) phải kẹp, không crash, không đọc ngoài bitmap → test Task 2.
3. **Mask lạ trong nháp** (tên mask không biết) rơi về "none" → test Task 3.
4. **Sửa hàng loạt với ảnh hỏng / không đọc được** bỏ qua ảnh đó, báo số ảnh lỗi, vẫn xuất các ảnh còn lại → test Task 4.
5. **Hoàn tác** sau hoá lỏng / sao chép trả ảnh về đúng trạng thái trước (trạng thái là dữ liệu thuần, không sửa bitmap gốc tại chỗ) → test Task 1, 2.

---

### Task 0: Nền tảng (đã làm trên `main`)

```kotlin
// SRC/model/EditState.kt — EditState gains: val warp: WarpState = WarpState(), val clone: CloneState = CloneState()
@Serializable data class WarpStroke(
    val mode: String = "push",          // push | bloat | pinch | restore
    val radius: Float = 0.08f,          // fraction of the source short side, 0.01..0.4
    val strength: Float = 0.5f,         // 0..1
    val points: List<Float> = emptyList(), // x0,y0,x1,y1… in SOURCE uv
)
@Serializable data class Reshape(       // manual body/face reshape: scale the inside of an ellipse
    val cx: Float, val cy: Float,       // SOURCE uv
    val rx: Float = 0.15f, val ry: Float = 0.25f, // fractions of the source short side
    val rotation: Float = 0f,           // degrees
    val amount: Float = 0f,             // -1 (shrink) .. 1 (enlarge)
)
@Serializable data class WarpState(val strokes: List<WarpStroke> = emptyList(), val reshapes: List<Reshape> = emptyList())
@Serializable data class CloneStroke(
    val mode: String = "clone",          // clone | heal
    val width: Float = 0.05f,            // fraction of the source short side
    val hardness: Float = 0.5f,          // 0..1
    val dx: Float = 0f, val dy: Float = 0f, // source offset in SOURCE uv: pixels are copied from (p + d)
    val points: List<Float> = emptyList(),  // SOURCE uv
)
@Serializable data class CloneState(val strokes: List<CloneStroke> = emptyList())

// SRC/model/Layers.kt — Layer gains: abstract val mask: String   ("none" | "circle" | "rect" | "heart" | "star"), and maskFeather: Float (0..0.5) on every layer type, default "none"/0.

// SRC/engine/WarpField.kt — stub (Task 1 fills it)
object WarpField { const val SIZE = 256; fun build(warp: WarpState, srcAspect: Float): FloatArray /* SIZE*SIZE*2 offsets in source uv, zeros */ }
// SRC/engine/ClonePatch.kt — stub (Task 2 fills it)
object ClonePatch { fun apply(source: Bitmap, clone: CloneState): Bitmap /* returns source unchanged */ }

// SRC/ui/editor/EditorScreen.kt — Tool gains Liquify("Hoá lỏng"), Reshape("Chỉnh dáng"), Clone("Sao chép"); state `warpBrush: WarpStroke`, `cloneBrush: CloneStroke`;
// overlays drawn when the tool is active; "hold to compare" off for these tools.
@Composable fun LiquifyPanel(state: EditState, vm: EditorViewModel, brush: WarpStroke, onBrush: (WarpStroke) -> Unit)
@Composable fun LiquifyOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: WarpStroke, modifier: Modifier)
@Composable fun ReshapePanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit)
@Composable fun ReshapeOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, selected: Int?, onSelect: (Int?) -> Unit, modifier: Modifier)
@Composable fun ClonePanel(state: EditState, vm: EditorViewModel, brush: CloneStroke, onBrush: (CloneStroke) -> Unit)
@Composable fun CloneOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: CloneStroke, onBrush: (CloneStroke) -> Unit, modifier: Modifier)
// MainActivity: Screen.Batch(paths: List<String>); HomeScreen gains onOpenBatch: (List<String>) -> Unit (no UI entry yet); BatchScreen stub in SRC/ui/batch/BatchScreen.kt:
@Composable fun BatchScreen(paths: List<String>, onClose: () -> Unit)
```

---

### Task 1: Hoá lỏng và chỉnh dáng thủ công (nhánh A) — spec 04 §4.4, §4.6

**Files:**
- Modify: `SRC/engine/WarpField.kt`, `SRC/engine/Shaders.kt`, `SRC/engine/EditRenderer.kt`
- Modify: `SRC/ui/editor/tools/LiquifyPanel.kt`, `LiquifyOverlay.kt`, `ReshapePanel.kt`, `ReshapeOverlay.kt`
- Create: `TEST/engine/WarpFieldTest.kt`

**Produces:**
```kotlin
object WarpField {
    const val SIZE = 256
    /** Backward-mapping offsets: the pixel at grid uv samples the source at uv + offset. Pure Kotlin.
     *  push: along each segment, adds (previous point − current point) × strength × falloff, so content follows the finger.
     *  bloat / pinch: radial offset towards / away from each point (bloat enlarges).
     *  restore: multiplies existing offsets by (1 − strength × falloff).
     *  reshapes: inside each ellipse, offset = (centre − uv) × amount × 0.5 × smooth falloff to the rim (amount > 0 enlarges).
     *  Falloff: (1 − (d/r)²)² inside r, 0 outside. Distances use the source aspect so circles stay round. */
    fun build(warp: WarpState, srcAspect: Float): FloatArray
    /** Largest |offset| allowed, in source uv; larger values are clamped so samples cannot leave the image far. */
    const val MAX_OFFSET = 0.25f
    fun clampStroke(s: WarpStroke): WarpStroke   // radius 0.01..0.4, strength 0..1, unknown mode -> push, NaN points dropped
}
```
- [ ] **Step 1: Test** — trạng thái rỗng → toàn 0; một nét `push` ngang qua giữa ảnh tạo offset có thành phần x ngược chiều kéo tại điểm giữa nét và 0 ở góc ảnh; `restore` với strength 1 tại cùng chỗ đưa offset về ≈ 0; `bloat` tại tâm → offset tại điểm lệch tâm hướng *về* tâm (lấy mẫu gần tâm hơn = phóng to); `pinch` ngược dấu; 50 nét `push` chồng nhau → mọi |offset| ≤ `MAX_OFFSET`, không NaN (Review Focus 1); `Reshape(amount = 1)` → offset trong elip hướng về tâm, ngoài elip = 0; mảng trả về có đúng `SIZE*SIZE*2` phần tử; `clampStroke` kẹp và sửa mode lạ. Tính lại `build` từ cùng trạng thái cho kết quả giống hệt (Review Focus 5: hoàn tác chỉ là bỏ nét khỏi danh sách).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Shader/renderer** — texture `RG16F` (`GL_RG16F`, `GL_RG`, `GL_HALF_FLOAT` — hoặc `GL_RG32F`/`GL_FLOAT` nếu đơn giản hơn; lọc tuyến tính chỉ hợp lệ với RG16F) kích thước `SIZE×SIZE`, đơn vị texture 4 (0–3 đã dùng), tải lại khi `state.warp` đổi (so sánh tham chiếu) hoặc tỉ lệ ảnh đổi. Uniform `uUseWarp`. Ngay sau khi tính `uv` (trước kiểm tra ngoài ảnh): `if (uUseWarp) uv = uv + texture(uWarp, uv).rg;` rồi kẹp `uv` vào 0..1 (không tô đen vùng bị kéo vào). Không có nét → không đổi kết quả.
- [ ] **Step 6: `LiquifyOverlay` / `LiquifyPanel`** — kéo một ngón vẽ nét (toạ độ ra → nguồn qua `Geometry.outputToSource`), thả tay → `vm.applyStep { warp = warp.copy(strokes = strokes + nét) }`; vòng tròn hiện bán kính cọ khi chạm. Panel: chip "Đẩy", "Phình", "Co", "Khôi phục"; thanh "Cỡ cọ", "Độ mạnh"; nút "Hoàn tác nét", "Đặt lại hoá lỏng".
- [ ] **Step 7: `ReshapeOverlay` / `ReshapePanel`** — chạm ảnh tạo `Reshape` tại điểm chạm (tối đa 5) và chọn nó; vẽ elip của mọi reshape, elip chọn màu `0xFFF4B860`; kéo trong elip để dời; chụm 2 ngón để đổi `rx/ry`. Panel: khi chọn, thanh "Thu / Phóng" (`amount`), "Rộng", "Cao", "Xoay"; nút "Xoá vùng"; khi chưa có: "Chạm vào vùng cần chỉnh (tối đa 5)."
- [ ] **Step 8:** build. **Step 9:** commit `feat(warp): liquify brush and ellipse reshape via a displacement field`.

---

### Task 2: Sao chép và vá ảnh (nhánh B) — spec 05 §5.1

**Files:**
- Modify: `SRC/engine/ClonePatch.kt`, `SRC/ui/editor/EditorViewModel.kt`, `SRC/ui/editor/tools/ClonePanel.kt`, `SRC/ui/editor/tools/CloneOverlay.kt`
- Create: `SRC/engine/CloneMath.kt`, `TEST/engine/CloneMathTest.kt`

**Produces:**
```kotlin
object CloneMath {   // pure Kotlin on ARGB IntArray, so it is unit-testable
    /** Applies strokes to [pixels] (w×h ARGB, modified in place). clone: copy from p + (dx,dy) with a soft brush.
     *  heal: copy texture from the offset area, but replace its low-frequency colour with the destination's
     *  (destination blur − source blur added back), so the patch matches the surroundings. Source samples are clamped inside the image. */
    fun apply(pixels: IntArray, w: Int, h: Int, strokes: List<CloneStroke>)
    fun clampStroke(s: CloneStroke): CloneStroke   // width 0.005..0.3, hardness 0..1, unknown mode -> clone
}
object ClonePatch { fun apply(source: Bitmap, clone: CloneState): Bitmap }   // copies the bitmap, runs CloneMath on it, returns the copy; never mutates source
// EditorViewModel: keeps the unpatched preview; whenever state.clone changes (commit/undo/redo/load), recomputes the patched preview off the main thread
// and publishes it via `preview`; loadFullRes() returns the patched full-resolution bitmap.
```
- [ ] **Step 1: Test** — ảnh 64×64 nửa trái đỏ nửa phải lam: một nét `clone` ở nửa trái với `dx = +0.5` làm điểm dưới nét thành lam, điểm xa nét giữ đỏ; `hardness = 0` làm biên mềm (điểm ở rìa nét là màu pha); `dx` đưa nguồn ra ngoài ảnh → không ném lỗi, màu lấy từ biên ảnh (Review Focus 2); `heal` trên nền xám đều với nguồn là vùng có chấm đen nhỏ → kết quả giữ chấm (kết cấu) nhưng mức xám trung bình ≈ đích; danh sách rỗng → mảng không đổi; `clampStroke` kẹp và sửa mode lạ; gọi `apply` hai lần trên hai bản sao của cùng ảnh cho kết quả giống hệt (Review Focus 5).
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `ClonePatch` + `EditorViewModel`** — như Produces. Bản xem trước được vá lại trên `Dispatchers.Default`, huỷ việc cũ khi có thay đổi mới.
- [ ] **Step 6: `CloneOverlay` / `ClonePanel`** — chế độ "Chọn nguồn": chạm một điểm làm điểm nguồn (vẽ dấu ⊕); sau đó kéo vẽ nét; `dx, dy` = nguồn − điểm bắt đầu nét (cố định suốt nét); trong lúc kéo vẽ vòng tròn nguồn đi theo. Thả tay → `vm.applyStep { clone = clone.copy(strokes = strokes + nét) }`. Panel: chip "Sao chép" / "Vá"; nút "Chọn nguồn"; thanh "Cỡ cọ", "Độ cứng"; "Hoàn tác nét", "Xoá hết". Chưa chọn nguồn thì hiện "Chạm 'Chọn nguồn' rồi chạm vào vùng mẫu."
- [ ] **Step 7:** build. **Step 8:** commit `feat(clone): clone stamp and healing brush`.

---

### Task 3: Mask hình cho layer (nhánh C) — spec 07 §7.1

**Files:**
- Create: `SRC/engine/LayerMask.kt`, `TEST/engine/LayerMaskTest.kt`
- Modify: `SRC/engine/LayerRenderer.kt`, `SRC/engine/LayerMath.kt`, `SRC/ui/editor/tools/LayersPanel.kt`

**Produces:**
```kotlin
object LayerMask {
    val NAMES = listOf("none", "circle", "rect", "heart", "star")
    fun nameOrNone(name: String): String
    /** Closed outline (unit box −0.5..0.5) for a mask; reuses ShapeMath outlines for heart/star; null for "none". */
    fun outline(name: String): FloatArray?
}
// LayerMath.clamp also repairs mask (unknown -> "none") and maskFeather (0..0.5).
```
- [ ] **Step 1: Test** — `nameOrNone("bogus") == "none"` (Review Focus 3); `outline("none") == null`; các mask khác có outline hợp lệ (chẵn, ≥ 8, trong −0.5..0.5); `LayerMath.clamp` sửa mask lạ và kẹp `maskFeather` cho cả 4 loại layer.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `LayerRenderer`** — layer có mask ≠ none: vẽ nội dung trong `saveLayer`, rồi vẽ hình mask (theo hộp của layer, đã xoay) với `PorterDuff.Mode.DST_IN`; `maskFeather > 0` → `BlurMaskFilter(feather × cạnh ngắn hộp)` trên paint của mask. Áp cho ảnh, chữ, hình (không áp cho `PaintLayer`).
- [ ] **Step 6: `LayersPanel`** — với layer đang chọn (trừ nét vẽ): hàng chip "Mask" (Không, Tròn, Chữ nhật, Tim, Sao) và thanh "Viền mềm" khi mask ≠ none.
- [ ] **Step 7:** build. **Step 8:** commit `feat(layers): shape masks with soft edges`.

---

### Task 4: Sửa hàng loạt nhiều ảnh (nhánh D) — spec 08 §8.5

**Files:**
- Modify: `SRC/ui/batch/BatchScreen.kt`, `SRC/ui/home/HomeScreen.kt`, `SRC/MainActivity.kt`
- Create: `SRC/ui/batch/BatchViewModel.kt`, `SRC/data/BatchPlan.kt`, `TEST/data/BatchPlanTest.kt`

**Produces:**
```kotlin
// data/BatchPlan.kt — pure Kotlin
data class BatchItem(val path: String, val status: String = "pending")   // pending | done | failed
object BatchPlan {
    const val MAX_PHOTOS = 50
    /** The edit applied to every photo: colour, curves, HSL, split tone, selective, filter and effect from [recipe]; geometry, layers, mosaic, warp, clone and frame are reset. */
    fun stateFor(recipe: EditState): EditState
    fun summary(items: List<BatchItem>): Triple<Int, Int, Int>   // done, failed, pending
}
// BatchViewModel(store: DraftStore, presets: PresetStore, paths: List<String>): source of the recipe = EditClipboard if it has content, else a chosen preset;
// processes photos one by one (decode full-res capped at 4096, render, save with the user's export settings), marks failures and continues.
```
- [ ] **Step 1: Test** — `stateFor` giữ `adjust/curves/hsl/splitTone/selective/filter/effect` và đặt `crop/layers/mosaic/warp/clone/frame` về mặc định; `summary` đếm đúng; `MAX_PHOTOS == 50`.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: UI** — `HomeScreen`: nút "Sửa hàng loạt" dưới hai nút chính → `PickMultipleVisualMedia(MAX_PHOTOS)` → `onOpenBatch(paths)` (ảnh được nhập vào bộ nhớ app qua `DraftStore.importSource`). `BatchScreen`: lưới thumbnail các ảnh có trạng thái (đang chờ / xong ✓ / lỗi !); chọn công thức: "Chỉnh sửa đã sao chép" (bật khi `EditClipboard.hasContent`) hoặc một công thức đã lưu (chip); nút "Áp dụng và lưu tất cả" → chạy, thanh tiến trình "Đã lưu k/N"; xong hiện "Đã lưu N ảnh, lỗi M ảnh" (Review Focus 4). Render dùng một `PreviewView` ẩn (AndroidView 1×1 dp) và `previewView.render(fullRes, maxSide)` sau `setState(stateFor(recipe), false)`; ảnh không decode được → đánh dấu lỗi, tiếp tục.
- [ ] **Step 6:** build. **Step 7:** commit `feat(batch): apply one recipe to many photos and save them all`.

---

### Task 5: Gộp và chạy thử (tuần tự) — phiên điều phối
Gộp theo thứ tự Task 4, 3, 2, 1; test + build sau mỗi lần gộp; `lintDebug assembleRelease`; thử trên emulator: đẩy/phình/co/khôi phục và chỉnh dáng elip (shader biên dịch, xuất khớp xem trước); sao chép và vá một vùng; mask tròn/tim cho layer ảnh và chữ; sửa hàng loạt 3 ảnh với chỉnh sửa đã sao chép. Sửa lỗi, cập nhật `README.md` và `spec/STATUS.md`.
