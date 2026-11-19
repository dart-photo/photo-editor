# Lumen đợt 3 (P1, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm 5 nhóm P1: cọ vẽ (layer nét vẽ), phối cảnh + viền tối có hình dạng + vùng sáng/tối cục bộ, ghép tự do (scrapbook), cài đặt + lưới công cụ ở trang chủ, tự động tăng chất lượng.

**Architecture:** Giống đợt 2: Task 0 tuần tự tạo kiểu dữ liệu và điểm nối; Task 1–5 song song, mỗi task một worktree, chỉ sửa file của mình; Task 6 gộp và chạy thử trên emulator.

**Tech Stack:** như đợt 2 (Kotlin, Compose, OpenGL ES 3.0, kotlinx.serialization, JUnit 4).

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/` (README, 00–12, STATUS.md).

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen`. `SRC/` = `app/src/main/java/app/lumen/editor/`, `TEST/` = `app/src/test/java/app/lumen/editor/`.

## Quy tắc cho agent task 1–5
- Chỉ sửa file trong mục **Files** của task mình; cần file khác thì dừng và báo.
- Trước lần build đầu trong worktree: `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .`
- Build/test: `zsh scripts/gradle.sh testDebugUnitTest assembleDebug` (chạy ngoài sandbox). Không dùng emulator/adb.
- TDD: viết test trước, thấy fail, cài, thấy pass.
- Commit trên nhánh worktree: `git -c user.name=lumen -c user.email=lumen@localhost commit`, thông điệp Conventional Commits.

## Global Constraints
- Clean-room: không đọc APK Xingtu, không chép code/shader/tài nguyên của Xingtu.
- Offline: không thêm quyền nào vào manifest, không gọi mạng.
- Miễn phí: không cờ VIP/Pro, không giới hạn số lần, không watermark tự động, không quảng cáo.
- Không thêm thư viện.
- Trường mới trong lớp `@Serializable` phải có giá trị mặc định (nháp cũ phải mở được).
- Tham số không gian lưu dạng chuẩn hoá, không lưu pixel.
- Nhãn giao diện tiếng Việt; định danh và comment tiếng Anh; comment một dòng, giải thích "vì sao".
- Android API: minSdk 29 — không dùng API mới hơn 29 nếu không có nhánh kiểm tra `Build.VERSION.SDK_INT` (đợt 2 đã dính lỗi `readNBytes` cần API 33).
- Danh sách Compose (`LazyColumn/LazyRow`): mọi `key` phải duy nhất trong toàn danh sách (đợt 1 đã crash vì trùng key).

## Review Focus
1. **Nét vẽ suy biến** (1 điểm, điểm trùng nhau, NaN, hàng nghìn điểm) không được crash và phải vẽ được chấm tròn cho nét 1 điểm → test Task 1.
2. **Phối cảnh cực đại** (±1 cả hai trục) không được chia cho 0 hay lật ảnh; ánh xạ ngược phải khớp → test Task 2.
3. **Ảnh ghép tự do kéo ra ngoài canvas / tỉ lệ cực nhỏ** phải được kẹp → test Task 3.
4. **File cài đặt hỏng hoặc thiếu trường** phải trả về mặc định, không crash → test Task 4.
5. **Ảnh đơn sắc / toàn đen / toàn trắng** qua "Tự động" không được sinh NaN hay giá trị ngoài −1..1 → test Task 5.

---

### Task 0: Nền tảng (tuần tự) — do phiên điều phối tự làm

**Produces** (đã có trên `main` trước khi các nhánh bắt đầu):

```kotlin
// SRC/model/Layers.kt
@Serializable data class Stroke(
    val brush: String = "solid",       // solid | neon | dashed | eraser
    val color: Long = 0xFFFFFFFF,
    val width: Float = 0.01f,          // fraction of the output short side, 0.002..0.1
    val opacity: Float = 1f,
    val points: List<Float> = emptyList(), // x0,y0,x1,y1… normalised in the OUTPUT image
)
@Serializable @SerialName("paint") data class PaintLayer(
    override val id: String, val strokes: List<Stroke> = emptyList(),
    override val cx: Float = 0.5f, override val cy: Float = 0.5f, override val scale: Float = 1f,
    override val rotation: Float = 0f, override val opacity: Float = 1f,
) : Layer()   // always covers the whole output; cx/cy/scale/rotation are unused and stay at defaults

// SRC/model/EditState.kt
// CropState gains: val perspectiveH: Float = 0f, val perspectiveV: Float = 0f   // -1..1
// Adjustments + AdjustKey gain (group Effect): vignetteRoundness "Độ tròn viền" -1..1, vignetteFeather "Độ mềm viền" -1..1
// Adjustments gain (no AdjustKey change needed for Task 2): nothing else

// SRC/data/SettingsStore.kt  (stub body in Task 0; real body in Task 4)
@Serializable data class AppSettings(val exportFormat: ExportFormat = ExportFormat.Jpeg, val exportQuality: Int = 95,
                                     val editorExportSize: Int = Int.MAX_VALUE, val collageExportSize: Int = 3000)
class SettingsStore(private val dir: File) { fun load(): AppSettings; fun save(settings: AppSettings) }
// LumenApp: val settings: SettingsStore by lazy { SettingsStore(File(filesDir, "settings")) }
// ExportDialog(sizes, defaults: ExportOptions, onDismiss, onExport) — chọn sẵn theo defaults; EditorScreen và CollageScreen truyền từ settings.

// SRC/ui/editor/EditorScreen.kt
@Composable fun EditorScreen(vm: EditorViewModel, onClose: () -> Unit, initialTool: String? = null) // Tool.name
// Tool enum gains Paint("Vẽ"); khi tool == Paint: PaintOverlay tương tác, lớp "giữ để so" tắt.

// SRC/ui/editor/tools/PaintPanel.kt, PaintOverlay.kt — stub
@Composable fun PaintPanel(state: EditState, vm: EditorViewModel, brush: Stroke, onBrush: (Stroke) -> Unit)
@Composable fun PaintOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, brush: Stroke, modifier: Modifier)
// EditorScreen giữ `var brush by remember { mutableStateOf(Stroke()) }` và truyền xuống cả hai.
```
`LayerMath`, `LayerRenderer`, `LayerOverlay`, `LayersPanel` được vá tối thiểu để `when` trên `Layer` vẫn đủ nhánh (PaintLayer: giữ nguyên / bỏ qua / không chọn được).

---

### Task 1: Cọ vẽ (nhánh A) — spec 05 §5.5, 00 §7

**Files:**
- Create: `SRC/engine/StrokeMath.kt`, `TEST/engine/StrokeMathTest.kt`
- Modify: `SRC/engine/LayerRenderer.kt`, `SRC/ui/editor/tools/PaintPanel.kt`, `SRC/ui/editor/tools/PaintOverlay.kt`

**Interfaces — Produces:**
```kotlin
object StrokeMath {
    fun clamp(s: Stroke): Stroke                      // width 0.002..0.1, opacity 0..1, drops NaN points, keeps an even count, coords 0..1
    fun append(s: Stroke, x: Float, y: Float, minDist: Float = 0.002f): Stroke // skips points closer than minDist to the last one
    fun simplify(s: Stroke, maxPoints: Int = 400): Stroke // even subsampling, always keeps first and last point
    fun addStroke(layers: List<Layer>, stroke: Stroke, newId: () -> String): List<Layer> // appends to the top PaintLayer, or creates one on top
    fun undoLastStroke(layers: List<Layer>): List<Layer>  // removes the last stroke of the top PaintLayer; removes the layer when it becomes empty
}
```

- [ ] **Step 1: Test**
```kotlin
class StrokeMathTest {
    @Test fun clampRepairs() {                         // Review Focus 1
        val s = StrokeMath.clamp(Stroke(width = 9f, opacity = -1f, points = listOf(0.5f, Float.NaN, 2f, -1f, 0.3f)))
        assertEquals(0.1f, s.width); assertEquals(0f, s.opacity); assertEquals(listOf(1f, 0f), s.points)
    }
    @Test fun appendSkipsNearDuplicates() {
        var s = Stroke(); s = StrokeMath.append(s, 0.5f, 0.5f); s = StrokeMath.append(s, 0.5005f, 0.5f); s = StrokeMath.append(s, 0.6f, 0.5f)
        assertEquals(4, s.points.size)
    }
    @Test fun simplifyKeepsEnds() {
        val pts = (0 until 2000).flatMap { listOf(it / 2000f, 0.5f) }
        val s = StrokeMath.simplify(Stroke(points = pts), 400)
        assertTrue(s.points.size <= 800); assertEquals(0f, s.points[0]); assertEquals(1999 / 2000f, s.points[s.points.size - 2])
    }
    @Test fun addStrokeReusesTopPaintLayer() {
        var l = StrokeMath.addStroke(emptyList(), Stroke(points = listOf(0f, 0f, 1f, 1f))) { "p1" }
        l = StrokeMath.addStroke(l, Stroke(points = listOf(0f, 1f, 1f, 0f))) { "p2" }
        assertEquals(1, l.size); assertEquals(2, (l[0] as PaintLayer).strokes.size)
        l = l + TextLayer(id = "t", text = "x")
        l = StrokeMath.addStroke(l, Stroke(points = listOf(0f, 0f, 1f, 1f))) { "p3" }
        assertEquals(3, l.size); assertEquals("p3", l.last().id)
    }
    @Test fun undoRemovesStrokeThenLayer() {
        var l = StrokeMath.addStroke(emptyList(), Stroke(points = listOf(0f, 0f, 1f, 1f))) { "p" }
        l = StrokeMath.undoLastStroke(l); assertTrue(l.isEmpty()); assertTrue(StrokeMath.undoLastStroke(l).isEmpty())
    }
}
```
- [ ] **Step 2:** chạy, thấy fail. **Step 3:** cài `StrokeMath`. **Step 4:** chạy, thấy pass.
- [ ] **Step 5: `LayerRenderer`** vẽ `PaintLayer` trên một `saveLayer` riêng (để tẩy chỉ xoá nét vẽ, không xoá ảnh): mỗi nét là `Path` nối các điểm bằng `quadTo` qua trung điểm; nét 1 điểm vẽ chấm tròn; bề rộng = `width × min(w, h)`; đầu và khớp tròn. `solid`: màu đặc. `neon`: vẽ 2 lần — quầng (màu nét, rộng ×2,2, `BlurMaskFilter` bán kính = bề rộng) rồi lõi trắng (rộng ×0,45). `dashed`: `DashPathEffect(2×bề rộng, 2×bề rộng)`. `eraser`: `PorterDuff.Mode.CLEAR`.
- [ ] **Step 6: `PaintOverlay`**: vẽ nét đang kéo (xem trước trực tiếp) trong vùng `previewBox`; chạm–kéo một ngón tạo nét (`StrokeMath.append`), thả tay: `simplify` → `vm.applyStep { it.copy(layers = StrokeMath.addStroke(it.layers, stroke) { UUID… }) }`. Chạm không kéo tạo nét 1 điểm. Hai ngón không vẽ.
- [ ] **Step 7: `PaintPanel`**: chip cọ "Nét", "Neon", "Nét đứt", "Tẩy"; 8 ô màu (trắng, đen, `0xFFE53935`, `0xFFFB8C00`, `0xFFFDD835`, `0xFF43A047`, `0xFF1E88E5`, `0xFFD81B60`); thanh "Cỡ" (0.002..0.1), "Độ trong" (0..1); nút "Hoàn tác nét" (`undoLastStroke`), "Xoá hết nét vẽ" (bỏ mọi `PaintLayer`).
- [ ] **Step 8:** build → `BUILD SUCCESSFUL`. **Step 9:** commit `feat(paint): freehand brush layer with neon, dashed and eraser`.

---

### Task 2: Phối cảnh, viền tối có hình dạng, vùng sáng/tối cục bộ (nhánh B) — spec 02 §2.2, 01 §1.1

**Files:**
- Modify: `SRC/engine/Shaders.kt`, `SRC/engine/EditRenderer.kt`, `SRC/engine/Geometry.kt`, `SRC/ui/editor/tools/CropPanel.kt`
- Test: `TEST/engine/PerspectiveTest.kt`

**Interfaces — Consumes:** `CropState.perspectiveH/V`, `Adjustments.vignetteRoundness/vignetteFeather`, `Geometry.outputToSource/sourceToOutput` hiện có (đợt 2).
**Produces:**
```kotlin
// Geometry
/** Perspective warp of a canvas point (pixels) around the canvas centre; identity when h == v == 0. */
fun perspective(x: Float, y: Float, canvas: Size, h: Float, v: Float): Pair<Float, Float>
fun perspectiveInverse(x: Float, y: Float, canvas: Size, h: Float, v: Float): Pair<Float, Float>
```
Định nghĩa: với `u = (x − cx)/(W/2)`, `w = (y − cy)/(H/2)`, `k = 0.35`, `d = 1 + k·(h·u + v·w)`; điểm ra `u' = u/d`, `w' = w/d`. `outputToSource` áp `perspective` **sau** bước crop và **trước** bước xoay chỉnh thẳng; `sourceToOutput` áp `perspectiveInverse` ở vị trí đối xứng. Shader `canvasToSrc` làm đúng như vậy (uniform `uPersp` vec2).

- [ ] **Step 1: Test**
```kotlin
class PerspectiveTest {
    private val c = Geometry.Size(400f, 300f)
    @Test fun identityWhenZero() { val p = Geometry.perspective(123f, 45f, c, 0f, 0f); assertEquals(123f, p.first, 1e-4f); assertEquals(45f, p.second, 1e-4f) }
    @Test fun centreIsFixed() { val p = Geometry.perspective(200f, 150f, c, 1f, -1f); assertEquals(200f, p.first, 1e-4f); assertEquals(150f, p.second, 1e-4f) }
    @Test fun inverseRoundTripsAtExtremes() {          // Review Focus 2
        for (h in listOf(-1f, 0.3f, 1f)) for (v in listOf(-1f, 0f, 1f)) for ((x, y) in listOf(0f to 0f, 400f to 300f, 37f to 280f)) {
            val p = Geometry.perspective(x, y, c, h, v); val q = Geometry.perspectiveInverse(p.first, p.second, c, h, v)
            assertTrue(p.first.isFinite() && p.second.isFinite()); assertEquals(x, q.first, 0.05f); assertEquals(y, q.second, 0.05f)
        }
    }
    @Test fun outputSourceRoundTripWithPerspective() {
        val crop = CropState(0.1f, 0.1f, 0.9f, 0.9f, quarterTurns = 1, flipH = true, straighten = 7f, perspectiveH = 0.6f, perspectiveV = -0.4f)
        val s = Geometry.outputToSource(0.3f, 0.7f, 400, 300, crop); val o = Geometry.sourceToOutput(s.first, s.second, 400, 300, crop)
        assertEquals(0.3f, o.first, 1e-3f); assertEquals(0.7f, o.second, 1e-3f)
    }
}
```
- [ ] **Step 2–4:** fail → cài `Geometry` → pass (các test `GeometryMappingTest` cũ vẫn phải pass).
- [ ] **Step 5: Shader + renderer**
  - `canvasToSrc`: thêm phối cảnh theo định nghĩa trên; điểm rơi ngoài ảnh vẫn tô đen như hiện tại.
  - **Viền tối:** thay công thức hiện tại bằng: `p = (o − 0.5) × 2`; `roundness r ∈ −1..1` nội suy giữa hình chữ nhật bo (r = −1: `max(|p.x|, |p.y|)`), elip theo khung (r = 0: `length(p)/1.414`), và hình tròn theo cạnh ngắn (r = 1: nhân trục dài với tỉ lệ khung trước khi lấy `length`); `feather f ∈ −1..1` đổi điểm bắt đầu của `smoothstep` từ 0,35 thành `0.35 − 0.25·f`. Với r = f = 0 kết quả phải y như trước.
  - **Vùng sáng/tối cục bộ:** trọng số của hai thanh lấy theo độ sáng của ảnh đã làm mờ (`textureLod` mức `lodFor(0.04)`) đã đi qua cùng phơi sáng/mức đen-trắng/độ sáng (viết một hàm GLSL `tone(vec3)` dùng chung cho điểm ảnh và mẫu mờ), thay cho độ sáng của chính điểm ảnh. Biên độ giữ như cũ (0,35).
  - `EditRenderer`: đẩy `uPersp`, `uVigRound`, `uVigFeather`.
- [ ] **Step 6: `CropPanel`**: thêm 2 thanh "Phối cảnh ngang", "Phối cảnh dọc" (−1..1). Khi đổi phối cảnh hoặc chỉnh thẳng, vùng cắt đặt lại về khung giữa lớn nhất không lộ góc đen: giữ cách tính hiện có cho chỉnh thẳng rồi nhân thêm hệ số `1/(1 + 0.35·(|h| + |v|))` cho cả hai chiều. "Đặt lại" đưa cả hai về 0.
- [ ] **Step 7:** build. **Step 8:** commit `feat(geometry): perspective correction, shaped vignette, local shadows/highlights`.

---

### Task 3: Ghép tự do (nhánh C) — spec 08 §8.3

**Files:**
- Create: `SRC/collage/FreeLayout.kt`, `TEST/collage/FreeLayoutTest.kt`
- Modify: `SRC/model/Collage.kt`, `SRC/collage/CollageRenderer.kt`, `SRC/ui/collage/CollageViewModel.kt`, `SRC/ui/collage/CollageScreen.kt`

**Produces:**
```kotlin
// model/Collage.kt
// CollageMode gains: Free
// CellImage gains: cx: Float = 0.5f, cy: Float = 0.5f, size: Float = 0.45f /* width / canvas width, 0.1..1.5 */, rotation: Float = 0f
// CollageState gains: freeBorder: Float = 0.012f /* white border, fraction of canvas short side, 0..0.05 */, freeShadow: Boolean = true
object FreeLayout {
    /** Deterministic starting arrangement: a loose grid with small alternating tilts (±4°), all inside the canvas. */
    fun arrange(images: List<CellImage>, canvasAspect: Float): List<CellImage>
    fun clamp(image: CellImage): CellImage                       // cx, cy 0..1; size 0.1..1.5; NaN -> defaults
    fun hitTest(images: List<CellImage>, aspects: List<Float>, x: Float, y: Float, canvasAspect: Float): Int? // topmost index
    fun bringToFront(images: List<CellImage>, index: Int): List<CellImage>
}
```
- [ ] **Step 1: Test** — `arrange` cho 2..9 ảnh: mọi tâm trong 0..1, mọi `size` trong 0.1..1.5, không hai ảnh nào trùng tâm, gọi hai lần cho kết quả giống nhau; `clamp(CellImage("s", cx = 5f, cy = Float.NaN, size = 0f))` → `cx = 1f, cy = 0.5f, size = 0.1f` (Review Focus 3); `hitTest` trả ảnh trên cùng tại điểm chồng nhau và `null` ở chỗ trống; `hitTest` tôn trọng `rotation = 90f`; `bringToFront` đưa phần tử về cuối và giữ thứ tự còn lại.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: Renderer/ViewModel**: chế độ `Free` vẽ nền rồi từng ảnh theo thứ tự danh sách: bóng đổ mờ (nếu bật), viền trắng `freeBorder`, ảnh giữ nguyên tỉ lệ, xoay quanh tâm. Lần đầu chuyển sang `Free` gọi `FreeLayout.arrange`. Xuất dùng chung `draw`.
- [ ] **Step 6: `CollageScreen`**: thêm chip "Tự do" cạnh "Lưới / Nối dọc / Nối ngang". Ở chế độ này: chạm chọn và đưa ảnh lên trên cùng; kéo để dời; chụm 2 ngón để phóng và xoay; tab "Viền" có thêm thanh "Viền ảnh" và công tắc "Bóng đổ"; tab "Tỉ lệ" vẫn dùng được; nút "Xếp lại" gọi `arrange`.
- [ ] **Step 7:** build. **Step 8:** commit `feat(collage): free-form scrapbook mode`.

---

### Task 4: Cài đặt và lưới công cụ ở trang chủ (nhánh D) — spec 10 §10.1, §10.7

**Files:**
- Modify: `SRC/data/SettingsStore.kt`, `SRC/ui/home/HomeScreen.kt`, `SRC/MainActivity.kt`
- Create: `SRC/ui/settings/SettingsScreen.kt`, `TEST/data/SettingsStoreTest.kt`

**Consumes:** `AppSettings`, `SettingsStore` (chữ ký ở Task 0), `EditorScreen(vm, onClose, initialTool)`, `DraftStore.storageBytes/cleanOrphanSources`, `LutStore.list`, `PresetStore.list`.

- [ ] **Step 1: Test** — lưu rồi đọc lại cho đúng giá trị; thư mục trống → `AppSettings()`; file `settings.json` chứa `{` → `AppSettings()` (Review Focus 4); file thiếu trường (`{"exportQuality":80}`) → `exportQuality = 80`, các trường khác mặc định; `exportQuality` ngoài 70..100 bị kẹp khi `save`.
- [ ] **Step 2–4:** fail → cài `SettingsStore` (một file JSON, ghi tạm rồi đổi tên) → pass.
- [ ] **Step 5: `SettingsScreen`** (`@Composable fun SettingsScreen(onClose: () -> Unit)`): mục "Lưu ảnh" (định dạng mặc định, chất lượng, kích thước mặc định cho ảnh chỉnh và ảnh ghép); mục "Bộ nhớ" (dung lượng nháp, số LUT và công thức của người dùng, nút "Dọn bộ nhớ"); mục "Giới thiệu" (tên, phiên bản lấy từ `PackageManager`, dòng "Hoạt động hoàn toàn offline. Không quảng cáo, không thu thập dữ liệu."). Mỗi thay đổi lưu ngay.
- [ ] **Step 6: `MainActivity`**: thêm `Screen.Settings`; `Screen.Editor(draftId, tool: String? = null)` truyền `initialTool`.
- [ ] **Step 7: `HomeScreen`**: nút biểu tượng "Cài đặt" ở góc trên phải; dưới hai nút chính thêm lưới "Công cụ" 4 cột, mỗi ô chọn ảnh rồi mở thẳng công cụ: Cắt (`Crop`), Chỉnh (`Adjust`), Bộ lọc (`Filter`), Màu (`Color`), Cục bộ (`Local`), Chữ & ảnh (`Layers`), Vẽ (`Paint`), Đường cong (`Curves`). `onOpenEditor` đổi thành `(draftId: String, tool: String?) -> Unit`.
- [ ] **Step 8:** build. **Step 9:** commit `feat(app): settings screen, export defaults and tool grid`.

---

### Task 5: Tự động tăng chất lượng (nhánh E) — spec 01 §1.9

**Files:**
- Create: `SRC/engine/AutoEnhance.kt`, `TEST/engine/AutoEnhanceTest.kt`
- Modify: `SRC/ui/editor/tools/AdjustPanel.kt`

**Produces:**
```kotlin
object AutoEnhance {
    /** Analyses ARGB pixels (any size; sub-samples to ≤ 256×256 internally) and proposes adjustments. Only sets:
     *  exposure, whites, blacks, shadows, highlights, temperature, tint, vibrance. Every value is finite and within its AdjustKey range. */
    fun analyze(pixels: IntArray, width: Int, height: Int): Adjustments
    /** Keeps the user's other sliders; overwrites only the fields analyze() sets. */
    fun merge(current: Adjustments, auto: Adjustments): Adjustments
}
```
Quy tắc (giá trị là của mình, có thể tinh chỉnh nhưng test phải giữ nguyên dấu và khoảng):
- Mức đen/trắng: phân vị 0,5% và 99,5% của luma → `blacks`, `whites` sao cho dải kéo giãn tối đa; ảnh đã phủ kín dải thì ≈ 0.
- Phơi sáng: đưa luma trung vị về 0,45, kẹp ±0,5.
- Ngược sáng: nếu > 25% điểm ảnh có luma < 0,2 **và** > 10% có luma > 0,8 → `shadows` = +0,4, `highlights` = −0,3.
- Cân bằng trắng (gray-world, bỏ điểm bão hoà > 0,6 và điểm quá tối/quá sáng): lệch R–B → `temperature`, lệch G so với trung bình R,B → `tint`, mỗi cái kẹp ±0,5.
- `vibrance` = +0,15 nếu độ bão hoà trung bình < 0,25, ngược lại 0.

- [ ] **Step 1: Test** — ảnh xám đều 128 → mọi giá trị trong khoảng và hữu hạn, `temperature ≈ 0`, `tint ≈ 0`; ảnh toàn đen, toàn trắng, 1×1 điểm, mảng rỗng (`width = 0`) → không ném lỗi, mọi giá trị hữu hạn trong khoảng (Review Focus 5); ảnh tối (mọi luma ≤ 0,3) → `exposure > 0`; ảnh ám xanh lam (B cao hơn R đều 40 mức) → `temperature > 0`; ảnh ngược sáng tổng hợp (40% điểm tối 20, 20% điểm sáng 240, còn lại 128) → `shadows > 0` và `highlights < 0`; `merge` giữ nguyên `contrast`, `grain`, `sharpen` của người dùng.
- [ ] **Step 2–4:** fail → cài → pass.
- [ ] **Step 5: `AdjustPanel`**: hàng trên cùng có nút "Tự động" (đọc điểm ảnh của `vm.preview` trên `Dispatchers.Default`, rồi `vm.applyStep { it.copy(adjust = AutoEnhance.merge(it.adjust, auto)) }`) và nút "Đặt lại" (đưa mọi thanh về 0). Trong lúc phân tích nút bị vô hiệu.
- [ ] **Step 6:** build. **Step 7:** commit `feat(adjust): one-tap auto enhance`.

---

### Task 6: Gộp và chạy thử (tuần tự) — do phiên điều phối tự làm
Gộp theo thứ tự Task 5, 4, 3, 2, 1; sau mỗi lần gộp chạy test + build; rồi `lintDebug assembleRelease`; chạy thử trên emulator: vẽ 4 loại cọ và tẩy, lưu ảnh có nét vẽ; phối cảnh ±, viền tối 3 hình dạng, vùng tối cục bộ; ghép tự do và xuất; đổi mặc định lưu ảnh rồi kiểm tra hộp thoại; mở công cụ từ lưới trang chủ; "Tự động" trên ảnh mẫu. Sửa lỗi, cập nhật `README.md` và `spec/STATUS.md`.
