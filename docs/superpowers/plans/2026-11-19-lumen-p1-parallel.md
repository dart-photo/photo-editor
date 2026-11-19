# Lumen P1 (đợt 2, chạy song song) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thêm 5 nhóm tính năng P1 vào Lumen cùng lúc: layer chữ/ảnh, LUT `.cube` + công thức, màu chọn lọc + chỉnh cục bộ theo điểm, ghép ảnh nâng cao, quản lý nháp.

**Architecture:** Task 0 (tuần tự) tạo git, hạ tầng test, toàn bộ kiểu dữ liệu mới và các "điểm nối" (file stub) để 5 nhánh sau đó chỉ sửa file của riêng mình. Task 1–5 chạy **song song**, mỗi nhánh một git worktree và một agent Sonnet 5.5. Task 6 (tuần tự) gộp nhánh, build và chạy thử trên emulator.

**Tech Stack:** Kotlin 2.4.21, Jetpack Compose (BOM 2026.09.00), OpenGL ES 3.0, kotlinx.serialization 1.13.0, JUnit 4.13.2, AGP 9.5.1, Gradle 9.9.1.

**Spec:** `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/` (README + 00–12, STATUS.md). Mỗi task ghi mục spec tương ứng; người thực hiện đọc mục đó trước khi làm.

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen` (gốc mã nguồn: `app/src/main/java/app/lumen/editor/`, viết tắt `SRC/` bên dưới; test: `app/src/test/java/app/lumen/editor/`, viết tắt `TEST/`).

## Cách chạy song song

1. Một agent làm **Task 0** trên nhánh `main`, commit, xong mới sang bước 2.
2. Điều phối viên phát **5 agent Sonnet 5.5 trong cùng một lượt** (Agent tool: `model: "sonnet"`, `isolation: "worktree"`), mỗi agent một task 1–5. Prompt của mỗi agent: đường dẫn file kế hoạch này, số task, và câu "chỉ sửa các file trong mục Files của task; không sửa file khác".
3. Khi cả 5 agent xong, một agent làm **Task 6**.

Quy tắc cho agent task 1–5:
- Chỉ tạo/sửa file liệt kê trong **Files** của task mình. Cần đổi file khác thì dừng và báo lại, không tự sửa.
- Không dùng emulator (chỉ có một máy ảo, dành cho Task 6).
- Build và test bằng `scripts/gradle.sh` (Task 0 tạo). Lệnh này phải chạy **ngoài sandbox** vì Gradle cần mạng và ghi `~/.gradle`.
- Trong worktree mới, chạy `cp /Users/tonyh/Documents/_project/Tool/pic-edit/lumen/local.properties .` trước lần build đầu.

## Global Constraints

- Clean-room: không đọc APK Xingtu, không chép code/shader/LUT/sticker/font/giá trị cấu hình của Xingtu. Chỉ làm theo spec.
- Offline: không thêm quyền `INTERNET`, không gọi mạng. Manifest hiện không khai báo quyền nào; giữ nguyên.
- Miễn phí: không có cờ VIP/Pro, không giới hạn số lần dùng, không watermark tự động, không quảng cáo.
- Không thêm thư viện ngoài JUnit 4.13.2 (chỉ `testImplementation`).
- minSdk 29, compileSdk/targetSdk 37, Java 17.
- Mọi trường mới trong lớp `@Serializable` phải có giá trị mặc định, để nháp cũ vẫn mở được.
- Tham số không gian (bán kính, cỡ chữ, vị trí) lưu dạng chuẩn hoá (tỉ lệ), không lưu pixel.
- Nhãn giao diện bằng tiếng Việt; tên định danh và comment trong code bằng tiếng Anh.
- Comment chỉ một dòng, giải thích "vì sao".
- Commit theo Conventional Commits: `feat(scope): …`, `test(scope): …`, `chore: …`.

## Review Focus

1. **Nháp cũ thiếu trường mới** phải mở được, không mất dữ liệu → test ở Task 0.
2. **File `.cube` hỏng hoặc quá lớn** (thiếu dòng, số không hợp lệ, size > 65) phải bị từ chối kèm thông báo, không crash → test ở Task 2.
3. **Nháp JSON hỏng** không được làm rỗng danh sách nháp, và không bị xoá âm thầm → test ở Task 5.
4. **Toạ độ ngoài khoảng / NaN, chữ rỗng** (layer kéo ra ngoài ảnh, điểm chỉnh cục bộ ngoài ảnh) phải được kẹp về khoảng hợp lệ → test ở Task 1 và Task 3.
5. **Ghép dài quá lớn** (20 ảnh cao) không được tạo bitmap vượt 30.000 px cạnh dài → test ở Task 4.

---

### Task 0: Nền tảng (tuần tự, làm trước)

**Files:**
- Create: `.gitignore` (sửa), `scripts/gradle.sh`
- Modify: `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts`
- Modify: `SRC/model/EditState.kt`
- Create: `SRC/model/Layers.kt`, `SRC/engine/LayerRenderer.kt`, `SRC/ui/editor/PreviewBox.kt`
- Create: `SRC/ui/editor/tools/{AdjustPanel,CropPanel,CurvesPanel,ColorPanel,FilterPanel,SelectivePanel,LocalPanel,LocalOverlay,LayersPanel,LayerOverlay}.kt`
- Modify: `SRC/ui/editor/EditorPanels.kt` (chỉ còn `LabeledSlider`, `ToolTab`), `SRC/ui/editor/EditorScreen.kt`
- Test: `TEST/model/EditStateCompatTest.kt`

**Interfaces — Produces** (các task sau dựa vào đúng các tên này):

```kotlin
// SRC/model/EditState.kt — thêm vào EditState, giữ nguyên các trường cũ
val selective: SelectiveColor = SelectiveColor(),
val localPoints: List<LocalPoint> = emptyList(),
val layers: List<Layer> = emptyList(),

@Serializable data class SelectiveColor(
    val active: Boolean = false,
    val hue: Float = 0f,        // picked hue, 0..1
    val range: Float = 0.15f,   // 0.05..0.5
    val hueShift: Float = 0f,   // -1..1 = ±60°
    val saturation: Float = 0f, // -1..1
    val luminance: Float = 0f,  // -1..1
)

@Serializable data class LocalPoint(
    val x: Float, val y: Float,   // normalised in the SOURCE image, 0..1
    val radius: Float = 0.25f,    // fraction of the source short side, 0.05..1
    val exposure: Float = 0f, val contrast: Float = 0f,
    val saturation: Float = 0f, val temperature: Float = 0f, // all -1..1
) { companion object { const val MAX = 8 } }

// SRC/model/Layers.kt — positions are normalised in the OUTPUT (cropped) image
@Serializable sealed class Layer {
    abstract val id: String
    abstract val cx: Float; abstract val cy: Float  // centre, 0..1
    abstract val scale: Float
    abstract val rotation: Float                    // degrees
    abstract val opacity: Float                     // 0..1
}
@Serializable @SerialName("text") data class TextLayer(
    override val id: String, val text: String,
    val color: Long = 0xFFFFFFFF, val font: String = "sans", // sans | serif | mono
    val bold: Boolean = false, val italic: Boolean = false,
    val align: Int = 1,                 // 0 left, 1 centre, 2 right
    val strokeColor: Long = 0xFF000000, val strokeWidth: Float = 0f, // 0..0.2 of font size
    val shadow: Float = 0f,             // 0..1
    val background: Long = 0,           // 0 = none
    override val cx: Float = 0.5f, override val cy: Float = 0.5f,
    override val scale: Float = 0.08f,  // font size / output short side, 0.02..0.5
    override val rotation: Float = 0f, override val opacity: Float = 1f,
) : Layer()
@Serializable @SerialName("image") data class ImageLayer(
    override val id: String, val source: String, val flipH: Boolean = false,
    override val cx: Float = 0.5f, override val cy: Float = 0.5f,
    override val scale: Float = 0.4f,   // width / output width, 0.05..3
    override val rotation: Float = 0f, override val opacity: Float = 1f,
) : Layer()

// SRC/engine/LayerRenderer.kt — stub body in Task 0, real body in Task 1
object LayerRenderer {
    fun draw(canvas: android.graphics.Canvas, width: Float, height: Float,
             layers: List<Layer>, image: (String) -> android.graphics.Bitmap?) { }
}

// SRC/ui/editor/PreviewBox.kt
/** Where the rendered image sits inside the preview area (same maths as EditRenderer.drawToScreen). */
fun previewBox(viewW: Float, viewH: Float, srcW: Int, srcH: Int, crop: CropState, fullCanvas: Boolean): Geometry.Box

// SRC/ui/editor/tools/*.kt — one public composable per file
@Composable fun AdjustPanel(state: EditState, vm: EditorViewModel)
@Composable fun CropPanel(state: EditState, canvas: Geometry.Size?, vm: EditorViewModel)
@Composable fun CurvesPanel(state: EditState, vm: EditorViewModel)
@Composable fun ColorPanel(state: EditState, vm: EditorViewModel)      // HSL + tách tông (trước là HslPanel)
@Composable fun FilterPanel(state: EditState, vm: EditorViewModel)
@Composable fun SelectivePanel(state: EditState, vm: EditorViewModel, onPick: (Boolean) -> Unit) // stub
@Composable fun LocalPanel(state: EditState, vm: EditorViewModel, selected: Int?, onSelect: (Int?) -> Unit) // stub
@Composable fun LocalOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, picking: Boolean, onPicked: () -> Unit,
                             selected: Int?, onSelect: (Int?) -> Unit, modifier: Modifier) // stub
@Composable fun LayersPanel(state: EditState, vm: EditorViewModel, selected: String?, onSelect: (String?) -> Unit) // stub
@Composable fun LayerOverlay(state: EditState, vm: EditorViewModel, preview: Bitmap, interactive: Boolean,
                             selected: String?, onSelect: (String?) -> Unit, modifier: Modifier) // stub
```

- [ ] **Step 1: Khởi tạo git và script build**

`git init -b main` tại gốc repo. Thêm `docs/` không bị ignore; thêm `.claude/` vào `.gitignore`. Tạo `scripts/gradle.sh` (chmod +x):

```bash
#!/bin/zsh
# Runs ./gradlew in the current checkout with this machine's JDK, SDK and Cloudflare-aware truststore.
export JAVA_HOME=/Users/tonyh/.asdf/installs/java/temurin-25.0.4+101.0.LTS
export ANDROID_HOME=$HOME/Library/Android/sdk
T=/Users/tonyh/Documents/_project/Tool/pic-edit/.certs/truststore.p12
exec ./gradlew --console=plain -Djavax.net.ssl.trustStore=$T -Djavax.net.ssl.trustStorePassword=changeit -Djavax.net.ssl.trustStoreType=PKCS12 "$@"
```

Trong `gradle.properties` đổi `org.gradle.jvmargs` thành `-Xmx2g -Dfile.encoding=UTF-8` (5 build chạy cùng lúc ở bước song song). Commit: `chore: init repository and build script`.

- [ ] **Step 2: Thêm JUnit**

`libs.versions.toml`: `junit = "4.13.2"`, `junit = { module = "junit:junit", version.ref = "junit" }`. `app/build.gradle.kts`: `testImplementation(libs.junit)` và trong `android { }` thêm `testOptions { unitTests.isReturnDefaultValues = true }`.

- [ ] **Step 3: Viết test tương thích nháp cũ (Review Focus 1)**

```kotlin
class EditStateCompatTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test fun legacyDraftWithoutNewFieldsDecodes() {
        val legacy = """{"crop":{"left":0.1,"top":0.0,"right":1.0,"bottom":1.0,"quarterTurns":1,"flipH":true,"straighten":5.0,"aspect":null},"adjust":{"exposure":0.5},"filter":{"id":"film","intensity":0.7}}"""
        val s = json.decodeFromString<EditState>(legacy)
        assertEquals(0.5f, s.adjust.exposure); assertEquals("film", s.filter.id); assertEquals(1, s.crop.quarterTurns)
        assertFalse(s.selective.active); assertTrue(s.localPoints.isEmpty()); assertTrue(s.layers.isEmpty())
    }

    @Test fun layersRoundTripKeepsConcreteTypes() {
        val s = EditState(layers = listOf(TextLayer(id = "t", text = "Xin chào"), ImageLayer(id = "i", source = "/x")))
        val back = json.decodeFromString<EditState>(json.encodeToString(s))
        assertEquals(s, back); assertTrue(back.layers[0] is TextLayer); assertTrue(back.layers[1] is ImageLayer)
    }
}
```

- [ ] **Step 4: Chạy test, xác nhận fail**

Run: `scripts/gradle.sh testDebugUnitTest --tests '*EditStateCompatTest'` — Expected: FAIL, lỗi biên dịch "Unresolved reference: selective / TextLayer".

- [ ] **Step 5: Thêm kiểu dữ liệu** theo khối Interfaces (`EditState.kt`, `Layers.kt`). `EditState.original()` giữ nguyên: chỉ còn `crop`.

- [ ] **Step 6: Tách `EditorPanels.kt` thành `ui/editor/tools/*.kt`** — di chuyển nguyên văn từng panel sang file riêng (package `app.lumen.editor.ui.editor.tools`), đổi tên `HslPanel` → `ColorPanel`. Tạo 5 file stub với đúng chữ ký ở Interfaces; thân stub chỉ hiện `Text("Sắp có")` (panel) hoặc rỗng (overlay). Tạo `PreviewBox.kt` và `LayerRenderer.kt` (stub).

- [ ] **Step 7: Nối vào `EditorScreen.kt`**
  - `Tool` enum: `Crop("Cắt"), Adjust("Chỉnh"), Curves("Đường cong"), Color("Màu"), Selective("Màu chọn"), Local("Cục bộ"), Filter("Bộ lọc"), Layers("Chữ & ảnh")`.
  - Thanh tab: cuộn ngang (`horizontalScroll`), mỗi tab `padding(horizontal = 14.dp)`, một dòng, không chia đều nữa.
  - State cấp màn hình: `var picking by remember { mutableStateOf(false) }`, `var localSelected by remember { mutableStateOf<Int?>(null) }`, `var layerSelected by remember { mutableStateOf<String?>(null) }`.
  - Trong `Box` xem trước, khi `preview != null`: luôn vẽ `LayerOverlay(..., interactive = tool == Tool.Layers, ...)`; vẽ `LocalOverlay` khi `tool == Tool.Local || (tool == Tool.Selective && picking)`, truyền `onPicked = { picking = false }`; `SelectivePanel` nhận `onPick = { picking = it }`. Lớp "giữ để so ảnh gốc" chỉ bật khi tool không thuộc `Crop, Local, Layers` và `!picking`.
  - Xuất ảnh và ảnh bìa: sau `previewView.render(...)`, nếu `state.layers` không rỗng thì `LayerRenderer.draw(Canvas(out), out.width.toFloat(), out.height.toFloat(), state.layers) { path -> vm.layerBitmap(path) }`. Thêm vào `EditorViewModel` hàm stub `fun layerBitmap(path: String): Bitmap? = null` (Task 1 cài thật).

- [ ] **Step 8: Chạy test và build**

Run: `scripts/gradle.sh testDebugUnitTest assembleDebug` — Expected: `BUILD SUCCESSFUL`, 2 test pass.

- [ ] **Step 9: Commit**

`git add -A && git commit -m "feat(editor): data model and tool seams for P1 tracks"`

---

### Task 1: Layer chữ và ảnh (nhánh song song A) — spec 07 §7.1–7.3, 00 §2

**Files:**
- Create: `SRC/engine/LayerMath.kt`, `TEST/engine/LayerMathTest.kt`
- Modify: `SRC/engine/LayerRenderer.kt`, `SRC/ui/editor/tools/LayersPanel.kt`, `SRC/ui/editor/tools/LayerOverlay.kt`, `SRC/ui/editor/EditorViewModel.kt`

**Interfaces:**
- Consumes: `Layer`, `TextLayer`, `ImageLayer`, `EditState.layers`, `previewBox(...)`, chữ ký `LayerRenderer.draw`, `LayersPanel`, `LayerOverlay` (Task 0).
- Produces:

```kotlin
object LayerMath {
    /** Half extents (hw, hh) of a layer, normalised to output width and height. */
    data class Extent(val hw: Float, val hh: Float)
    fun clamp(layer: Layer): Layer           // cx, cy -> 0..1; scale -> range per type; opacity -> 0..1; NaN -> defaults
    fun move(layer: Layer, dx: Float, dy: Float): Layer        // then clamp
    fun transform(layer: Layer, zoom: Float, rotateDeg: Float): Layer // then clamp; rotation snaps to 0/90/180/270 within 3°
    fun hitTest(layers: List<Layer>, x: Float, y: Float, aspect: Float, extent: (Layer) -> Extent): String? // topmost id
    fun reorder(layers: List<Layer>, id: String, toIndex: Int): List<Layer>
    fun replace(layers: List<Layer>, layer: Layer): List<Layer>
}
// EditorViewModel
fun layerBitmap(path: String): Bitmap?                 // cached decode, long side ≤ 1024 for preview
suspend fun addImageLayer(uri: Uri): String            // imports via DraftStore.importSource, returns layer id
// LayerRenderer
fun measure(layer: Layer, width: Float, height: Float, image: (String) -> Bitmap?): LayerMath.Extent
```

- [ ] **Step 1: Viết test**

```kotlin
class LayerMathTest {
    private val t = TextLayer(id = "t", text = "A")
    private val ext: (Layer) -> LayerMath.Extent = { LayerMath.Extent(0.1f, 0.05f) }

    @Test fun moveClampsCentreInsideImage() {
        val m = LayerMath.move(t, 2f, -3f); assertEquals(1f, m.cx); assertEquals(0f, m.cy)
    }
    @Test fun clampRepairsNaNAndOutOfRange() {          // Review Focus 4
        val c = LayerMath.clamp(t.copy(cx = Float.NaN, scale = 9f, opacity = -1f)) as TextLayer
        assertEquals(0.5f, c.cx); assertEquals(0.5f, c.scale); assertEquals(0f, c.opacity)
    }
    @Test fun imageScaleRange() {
        assertEquals(0.05f, LayerMath.clamp(ImageLayer(id = "i", source = "/x", scale = 0f)).scale)
        assertEquals(3f, LayerMath.clamp(ImageLayer(id = "i", source = "/x", scale = 10f)).scale)
    }
    @Test fun rotationSnapsNearRightAngles() {
        assertEquals(90f, LayerMath.transform(t.copy(rotation = 86f), 1f, 2f).rotation)
        assertEquals(45f, LayerMath.transform(t.copy(rotation = 40f), 1f, 5f).rotation)
    }
    @Test fun hitTestReturnsTopmostAndRespectsRotation() {
        val a = t.copy(id = "a"); val b = t.copy(id = "b")
        assertEquals("b", LayerMath.hitTest(listOf(a, b), 0.5f, 0.5f, 1f, ext))
        assertNull(LayerMath.hitTest(listOf(a), 0.5f, 0.62f, 1f, ext))
        assertEquals("a", LayerMath.hitTest(listOf(a.copy(rotation = 90f)), 0.5f, 0.58f, 1f, ext))
    }
    @Test fun reorderMovesAndClampsIndex() {
        val l = listOf(t.copy(id = "a"), t.copy(id = "b"), t.copy(id = "c"))
        assertEquals(listOf("b", "c", "a"), LayerMath.reorder(l, "a", 99).map { it.id })
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail** — `scripts/gradle.sh testDebugUnitTest --tests '*LayerMathTest'` → FAIL "Unresolved reference: LayerMath".

- [ ] **Step 3: Cài `LayerMath`.** `hitTest`: đưa điểm về hệ toạ độ của layer (trừ tâm, nhân `aspect` cho trục x để về đơn vị vuông, xoay ngược `rotation`), so với nửa kích thước; duyệt từ cuối danh sách.

- [ ] **Step 4: Chạy, xác nhận pass.**

- [ ] **Step 5: Cài `LayerRenderer.draw` và `measure`** bằng `android.graphics.Canvas`.
  - Chữ: `TextPaint` + `StaticLayout`, cỡ chữ = `scale × min(width, height)`, nhiều dòng theo `\n`, căn theo `align`; thứ tự vẽ: nền (bo góc 20% chiều cao dòng, padding 25% cỡ chữ) → bóng (`setShadowLayer`, bán kính và độ lệch = `shadow × 0.15 × cỡ chữ`) → viền (`Paint.Style.STROKE`, bề rộng = `strokeWidth × cỡ chữ`) → chữ. Font: `sans` = `Typeface.SANS_SERIF`, `serif`, `mono` = `MONOSPACE`. Chữ rỗng thì bỏ qua.
  - Ảnh: bề rộng = `scale × width`, giữ tỉ lệ ảnh; ảnh không đọc được thì bỏ qua (không ném lỗi).
  - Áp `opacity`, xoay quanh tâm, `flipH`.

- [ ] **Step 6: Cài `EditorViewModel`**: `layerBitmap` (cache `HashMap<String, Bitmap?>`, decode đồng bộ bằng `BitmapFactory` có `inSampleSize` để cạnh dài ≤ 1024), `addImageLayer`. Trong `afterChange`, `sources` của nháp = ảnh gốc + mọi `ImageLayer.source` đang dùng.

- [ ] **Step 7: Cài `LayerOverlay`** (Compose `Canvas` phủ lên xem trước, vẽ bằng `LayerRenderer.draw` trong vùng `previewBox`):
  - `interactive = false`: chỉ vẽ.
  - `interactive = true`: chạm chọn layer (`LayerMath.hitTest`), kéo để dời, chụm 2 ngón để phóng/xoay (`calculateZoom`, `calculateRotation`); khung nét đứt quanh layer đang chọn; chạm vùng trống bỏ chọn. Trong lúc kéo gọi `vm.update`, thả tay gọi `vm.commit()`.

- [ ] **Step 8: Cài `LayersPanel`**
  - Hàng nút: "Thêm chữ" (tạo `TextLayer(text = "Chữ")`, chọn nó), "Thêm ảnh" (`PickVisualMedia` → `vm.addImageLayer`).
  - Khi chọn `TextLayer`: ô nhập nội dung; chip font (Không chân / Có chân / Đơn cách); bật tắt Đậm, Nghiêng; căn Trái / Giữa / Phải; 8 ô màu chữ (trắng, đen, đỏ `0xFFE53935`, cam `0xFFFB8C00`, vàng `0xFFFDD835`, lục `0xFF43A047`, lam `0xFF1E88E5`, hồng `0xFFD81B60`); thanh Cỡ chữ, Viền, Bóng, Độ trong; nền chữ Không / Đen 60% / Trắng 60%.
  - Khi chọn `ImageLayer`: thanh Cỡ, Độ trong; nút Lật.
  - Chung: "Lên trên", "Xuống dưới", "Nhân bản", "Xoá".
  - Mọi nút dùng `vm.applyStep`; thanh trượt dùng `vm.update` + `vm.commit`.

- [ ] **Step 9: Build** — `scripts/gradle.sh testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`.

- [ ] **Step 10: Commit** — `git commit -m "feat(layers): text and image layers with transform gestures"`

---

### Task 2: LUT `.cube`, yêu thích, công thức (nhánh song song B) — spec 01 §1.8

**Files:**
- Create: `SRC/data/CubeLut.kt`, `SRC/data/LutStore.kt`, `SRC/data/PresetStore.kt`
- Modify: `SRC/engine/Looks.kt`, `SRC/ui/editor/tools/FilterPanel.kt`, `SRC/LumenApp.kt`
- Test: `TEST/data/CubeLutTest.kt`, `TEST/data/PresetStoreTest.kt`

**Interfaces:**
- Consumes: `Looks.N = 33`, bố cục texture LUT hiện có (`Looks.texture(id)`: RGBA, rộng `N×N`, cao `N`, toạ độ `x = r + b·N`, `y = g`), `EditState`, `FilterState`.
- Produces:

```kotlin
class CubeLut(val size: Int, val rgb: FloatArray) {          // rgb.size == size³·3, red varies fastest
    fun sample(r: Float, g: Float, b: Float): FloatArray      // trilinear, inputs clamped to 0..1
    fun toLooksTexture(): ByteBuffer                          // resampled to Looks.N, Looks layout
    companion object {
        const val MAX_SIZE = 65
        fun parse(text: String): Result<CubeLut>              // never throws
    }
}
class LutStore(private val dir: File) {                       // dir = filesDir/luts
    data class Entry(val id: String, val name: String)        // id = "user:<fileName>"
    fun list(): List<Entry>
    fun import(name: String, text: String): Result<Entry>     // validates with CubeLut.parse, then saves
    fun delete(id: String)
    fun load(id: String): CubeLut?
}
@Serializable data class Preset(val id: String, val name: String, val adjust: Adjustments, val curves: CurvesState,
                                val hsl: HslState, val splitTone: SplitTone, val filter: FilterState)
class PresetStore(private val dir: File) {                    // dir = filesDir/presets; also stores favourites
    fun list(): List<Preset>
    fun save(name: String, from: EditState): Preset
    fun delete(id: String)
    fun apply(preset: Preset, to: EditState): EditState       // keeps crop, selective, localPoints, layers
    fun favourites(): Set<String>                             // look ids
    fun toggleFavourite(lookId: String): Set<String>
}
// Looks
fun registerCustom(id: String, texture: ByteBuffer)           // id starts with "user:"
// LumenApp
val luts: LutStore by lazy { … }; val presets: PresetStore by lazy { … }
```

- [ ] **Step 1: Viết test**

```kotlin
class CubeLutTest {
    private fun identity(n: Int) = buildString {
        append("TITLE \"id\"\n# comment\nLUT_3D_SIZE $n\n")
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n)
            append("${r / (n - 1f)} ${g / (n - 1f)} ${b / (n - 1f)}\n")
    }
    @Test fun parsesIdentityAndSamplesExactly() {
        val lut = CubeLut.parse(identity(17)).getOrThrow()
        assertEquals(17, lut.size)
        assertArrayEquals(floatArrayOf(0.25f, 0.5f, 0.75f), lut.sample(0.25f, 0.5f, 0.75f), 1e-4f)
    }
    @Test fun sampleClampsInputs() {
        val lut = CubeLut.parse(identity(2)).getOrThrow()
        assertArrayEquals(floatArrayOf(1f, 0f, 1f), lut.sample(5f, -1f, 2f), 1e-6f)
    }
    @Test fun rejectsMalformedFiles() {                        // Review Focus 2
        assertTrue(CubeLut.parse("").isFailure)
        assertTrue(CubeLut.parse("LUT_3D_SIZE 2\n0 0 0\n").isFailure)             // too few rows
        assertTrue(CubeLut.parse("LUT_3D_SIZE 2\n" + "0 0 x\n".repeat(8)).isFailure)
        assertTrue(CubeLut.parse("LUT_3D_SIZE 66\n").isFailure)                   // above MAX_SIZE
        assertTrue(CubeLut.parse("LUT_1D_SIZE 4\n0 0 0\n").isFailure)
    }
    @Test fun looksTextureHasExpectedSizeAndCorners() {
        val buf = CubeLut.parse(identity(9)).getOrThrow().toLooksTexture()
        assertEquals(33 * 33 * 33 * 4, buf.remaining())
        assertEquals(0, buf.get(0).toInt() and 0xFF)                              // r at (r=0,g=0,b=0)
        val last = ((32 * 33 + 32) + 32 * 33 * 33) * 4                             // (r=32,b=32) on row g=32
        assertEquals(255, buf.get(last).toInt() and 0xFF)
    }
}
class PresetStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    @Test fun saveListApplyKeepsGeometryAndLayers() {
        val store = PresetStore(tmp.newFolder())
        val src = EditState(adjust = Adjustments(exposure = 0.4f), filter = FilterState("film", 0.5f))
        val p = store.save("Ấm", src)
        assertEquals(listOf("Ấm"), store.list().map { it.name })
        val target = EditState(crop = CropState(quarterTurns = 1), layers = listOf(TextLayer(id = "t", text = "x")))
        val out = store.apply(p, target)
        assertEquals(0.4f, out.adjust.exposure); assertEquals("film", out.filter.id)
        assertEquals(1, out.crop.quarterTurns); assertEquals(1, out.layers.size)
    }
    @Test fun corruptPresetFileIsSkipped() {
        val dir = tmp.newFolder(); File(dir, "bad.json").writeText("{")
        assertTrue(PresetStore(dir).list().isEmpty())
    }
    @Test fun favouritesToggle() {
        val s = PresetStore(tmp.newFolder())
        assertEquals(setOf("film"), s.toggleFavourite("film")); assertTrue(s.toggleFavourite("film").isEmpty())
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail** — `scripts/gradle.sh testDebugUnitTest --tests '*CubeLutTest' --tests '*PresetStoreTest'` → FAIL "Unresolved reference".

- [ ] **Step 3: Cài `CubeLut`.** Bỏ qua dòng trống, dòng `#`, `TITLE`, `DOMAIN_MIN`, `DOMAIN_MAX`. Yêu cầu `LUT_3D_SIZE` trong `2..MAX_SIZE` và đúng `size³` dòng 3 số. Giá trị kẹp 0..1.

- [ ] **Step 4: Cài `LutStore`, `PresetStore`** (mỗi mục một file JSON/`.cube`, ghi tạm rồi đổi tên; tên file từ `name` đã lọc ký tự ngoài `[A-Za-z0-9_-]`, thêm hậu tố ngắn chống trùng).

- [ ] **Step 5: Chạy, xác nhận pass.**

- [ ] **Step 6: Nối `Looks`**: `registerCustom` ghi vào cache hiện có; `texture(id)` với id `user:*` chưa có trong cache trả về LUT của `none`. `LumenApp.onCreate`: nạp mọi LUT của `LutStore` và gọi `Looks.registerCustom`.

- [ ] **Step 7: Cài `FilterPanel`**
  - Hàng chip nhóm: "Tất cả", "Yêu thích", "Của tôi", "Công thức".
  - Giữ lâu một bộ lọc → bật/tắt yêu thích (hiện dấu ★ trước tên).
  - "Của tôi": nút "Nhập .cube" (`ActivityResultContracts.OpenDocument`, mime `*/*`), đọc tối đa 20 MB; lỗi thì `Toast` "File .cube không hợp lệ: <lý do>"; giữ lâu để xoá.
  - "Công thức": nút "Lưu công thức" (hộp thoại nhập tên), chạm để áp (`vm.applyStep { presets.apply(p, it) }`), giữ lâu để xoá.
  - Thanh "Cường độ" giữ như hiện tại.

- [ ] **Step 8: Build** — `scripts/gradle.sh testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`.

- [ ] **Step 9: Commit** — `git commit -m "feat(filter): .cube import, favourites and user presets"`

---

### Task 3: Màu chọn lọc và chỉnh cục bộ theo điểm (nhánh song song C) — spec 01 §1.4, §1.6

**Files:**
- Modify: `SRC/engine/Shaders.kt`, `SRC/engine/EditRenderer.kt`, `SRC/engine/Geometry.kt`
- Modify: `SRC/ui/editor/tools/SelectivePanel.kt`, `SRC/ui/editor/tools/LocalPanel.kt`, `SRC/ui/editor/tools/LocalOverlay.kt`
- Create: `SRC/engine/LocalMath.kt`
- Test: `TEST/engine/GeometryMappingTest.kt`, `TEST/engine/LocalMathTest.kt`

**Interfaces:**
- Consumes: `SelectiveColor`, `LocalPoint`, `EditState.selective`, `EditState.localPoints`, `previewBox(...)`, chữ ký 3 composable (Task 0). Hàm `canvasToSrc` trong shader là chuẩn để đối chiếu.
- Produces:

```kotlin
// Geometry — same mapping as the shader's canvasToSrc, in Kotlin
fun outputToSource(ox: Float, oy: Float, srcW: Int, srcH: Int, crop: CropState): Pair<Float, Float> // 0..1 in, source uv out (may fall outside 0..1)
fun sourceToOutput(sx: Float, sy: Float, srcW: Int, srcH: Int, crop: CropState): Pair<Float, Float>
object LocalMath {
    fun clamp(p: LocalPoint): LocalPoint                         // x,y 0..1; radius 0.05..1; params -1..1; NaN -> defaults
    fun add(points: List<LocalPoint>, x: Float, y: Float): List<LocalPoint>   // no-op when size == LocalPoint.MAX
    fun nearest(points: List<LocalPoint>, x: Float, y: Float, maxDist: Float): Int?
    fun hueOf(argb: Int): Float                                  // 0..1
}
```

- [ ] **Step 1: Viết test**

```kotlin
class GeometryMappingTest {
    private fun eq(a: Pair<Float, Float>, x: Float, y: Float) { assertEquals(x, a.first, 1e-4f); assertEquals(y, a.second, 1e-4f) }
    @Test fun identity() = eq(Geometry.outputToSource(0.25f, 0.75f, 400, 300, CropState()), 0.25f, 0.75f)
    @Test fun cropOffsets() = eq(Geometry.outputToSource(0f, 0f, 400, 300, CropState(left = 0.5f, top = 0.5f)), 0.5f, 0.5f)
    @Test fun flips() {
        eq(Geometry.outputToSource(0.25f, 0.25f, 400, 300, CropState(flipH = true)), 0.75f, 0.25f)
        eq(Geometry.outputToSource(0.25f, 0.25f, 400, 300, CropState(flipV = true)), 0.25f, 0.75f)
    }
    @Test fun quarterTurn() = eq(Geometry.outputToSource(0f, 0f, 400, 300, CropState(quarterTurns = 1)), 0f, 1f)
    @Test fun roundTripWithEverything() {
        val c = CropState(0.1f, 0.2f, 0.9f, 0.8f, quarterTurns = 3, flipH = true, flipV = true, straighten = 12f)
        val s = Geometry.outputToSource(0.3f, 0.6f, 400, 300, c)
        eq(Geometry.sourceToOutput(s.first, s.second, 400, 300, c), 0.3f, 0.6f)
    }
}
class LocalMathTest {
    @Test fun clampRepairsValues() {                              // Review Focus 4
        val p = LocalMath.clamp(LocalPoint(x = -2f, y = Float.NaN, radius = 0f, exposure = 9f))
        assertEquals(0f, p.x); assertEquals(0.5f, p.y); assertEquals(0.05f, p.radius); assertEquals(1f, p.exposure)
    }
    @Test fun addStopsAtMax() {
        var pts = emptyList<LocalPoint>(); repeat(12) { pts = LocalMath.add(pts, 0.5f, 0.5f) }
        assertEquals(LocalPoint.MAX, pts.size)
    }
    @Test fun nearestWithinDistance() {
        val pts = listOf(LocalPoint(0.2f, 0.2f), LocalPoint(0.8f, 0.8f))
        assertEquals(1, LocalMath.nearest(pts, 0.78f, 0.8f, 0.05f)); assertNull(LocalMath.nearest(pts, 0.5f, 0.5f, 0.05f))
    }
    @Test fun hueOfPrimaries() {
        assertEquals(0f, LocalMath.hueOf(0xFFFF0000.toInt()), 1e-3f)
        assertEquals(1f / 3f, LocalMath.hueOf(0xFF00FF00.toInt()), 1e-3f)
        assertEquals(2f / 3f, LocalMath.hueOf(0xFF0000FF.toInt()), 1e-3f)
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail** — `--tests '*GeometryMappingTest' --tests '*LocalMathTest'` → FAIL "Unresolved reference".

- [ ] **Step 3: Cài `Geometry.outputToSource` / `sourceToOutput` và `LocalMath`.** `outputToSource` lặp lại đúng các bước của `canvasToSrc` trong `Shaders.kt` (crop → xoay ngược `straighten` quanh tâm canvas → lật → quay 90°). `hueOf` viết thuần Kotlin (không dùng `android.graphics.Color`, vì unit test không có Android).

- [ ] **Step 4: Chạy, xác nhận pass.**

- [ ] **Step 5: Shader và renderer**
  - Uniform mới: `uSelActive` (bool), `uSelHue`, `uSelRange`, `uSelShift` (vec3: hueShift, saturation, luminance); `uLocalCount` (int), `uLocalPos[8]` (vec2, uv nguồn), `uLocalRadius[8]`, `uLocalA[8]` (vec4: exposure, contrast, saturation, temperature).
  - **Chỉnh cục bộ:** đặt ngay sau bước "vùng tối/sáng". Với mỗi điểm: `d` = khoảng cách trong không gian nguồn tính theo cạnh ngắn (nhân trục dài với tỉ lệ khung); trọng số `w = 1 − smoothstep(0.35·radius, radius, d)`; cộng dồn tham số × `w`, rồi áp phơi sáng (`× 2^(e)`, trong không gian gamma là đủ), tương phản quanh 0,5, bão hoà quanh luma, nhiệt độ (R tăng / B giảm).
  - **Màu chọn lọc:** đặt ngay sau HSL. Trọng số = `(1 − smoothstep(0.5·range, range, khoảng cách hue vòng tròn)) × smoothstep(0.05, 0.25, độ bão hoà)`; áp dịch hue ±60°, bão hoà, độ sáng như `applyHsl`.
  - `EditRenderer.draw`: đẩy các uniform; mảng luôn đủ 8 phần tử (đệm 0).
  - Cập nhật comment thứ tự pipeline ở đầu `DEVELOP`.

- [ ] **Step 6: `LocalOverlay`**
  - Chế độ `picking` (ống hút cho màu chọn lọc): chạm một điểm → đổi toạ độ màn hình → toạ độ ra (qua `previewBox`) → `outputToSource` → đọc điểm ảnh của `preview` (trung bình 5×5, kẹp trong ảnh) → `vm.applyStep { it.copy(selective = it.selective.copy(active = true, hue = LocalMath.hueOf(argb))) }`, rồi gọi `onPicked()`.
  - Chế độ điểm cục bộ: vẽ mỗi điểm là vòng tròn (bán kính đúng tỉ lệ) + chấm tâm; điểm đang chọn màu `0xFFF4B860`. Chạm vùng trống → thêm điểm (`LocalMath.add`, toạ độ nguồn) và chọn nó; chạm gần điểm (≤ 24 dp) → chọn; kéo điểm → dời; chụm 2 ngón → đổi `radius`. Điểm nằm ngoài vùng cắt hiện tại thì không vẽ.

- [ ] **Step 7: `SelectivePanel` và `LocalPanel`**
  - `SelectivePanel`: nút "Chọn màu trên ảnh" (gọi `onPick(true)`), ô màu đang chọn (`Color.hsv(hue·360, 1, 1)`), thanh "Dịch màu", "Bão hoà", "Độ sáng" (−1..1), "Độ rộng" (0.05..0.5), nút "Tắt" (`active = false`). Chưa chọn màu thì hiện dòng "Chạm 'Chọn màu trên ảnh' rồi chạm vào màu cần chỉnh."
  - `LocalPanel`: chưa có điểm → "Chạm vào ảnh để đặt điểm (tối đa 8)". Có điểm đang chọn → thanh "Phơi sáng", "Tương phản", "Bão hoà", "Nhiệt độ", "Bán kính"; nút "Xoá điểm", "Xoá tất cả".

- [ ] **Step 8: Build** — `scripts/gradle.sh testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`. (Lỗi biên dịch shader chỉ lộ ra khi chạy; Task 6 kiểm tra trên emulator. Tự soát kỹ cú pháp GLSL ES 3.00: mảng uniform cỡ cố định, vòng lặp `for` cận hằng 8 có `if (i >= uLocalCount) break;`.)

- [ ] **Step 9: Commit** — `git commit -m "feat(color): selective colour and local adjustment points"`

---

### Task 4: Ghép ảnh nâng cao (nhánh song song D) — spec 08 §8.1, §8.2

**Files:**
- Create: `SRC/collage/StitchLayout.kt`, `SRC/collage/TemplateRanking.kt`
- Modify: `SRC/model/Collage.kt`, `SRC/collage/CollageRenderer.kt`, `SRC/ui/collage/CollageViewModel.kt`, `SRC/ui/collage/CollageScreen.kt`
- Test: `TEST/collage/StitchLayoutTest.kt`, `TEST/collage/TemplateRankingTest.kt`

**Interfaces:**
- Consumes: `CollageState`, `CellImage`, `LayoutNode`, `Axis`, `CollageLayout.compute`, `CollageTemplates.forCount`, `CollageRenderer.draw/cellRects`, `ExportOptions`.
- Produces:

```kotlin
// model/Collage.kt
@Serializable enum class CollageMode { Grid, StitchVertical, StitchHorizontal }
// CollageState gains: val mode: CollageMode = CollageMode.Grid
// CellImage gains:   val flipH: Boolean = false, val quarterTurns: Int = 0
object StitchLayout {
    const val MAX_LONG_SIDE = 30_000
    data class Cell(val left: Int, val top: Int, val right: Int, val bottom: Int)   // plain ints so unit tests need no Android
    data class Result(val width: Int, val height: Int, val cells: List<Cell>)
    /** sizes = each image's (w, h); crossSide = output width (vertical) or height (horizontal); spacing in px. */
    fun compute(sizes: List<Pair<Int, Int>>, vertical: Boolean, crossSide: Int, spacing: Int): Result
}
object TemplateRanking {
    /** Orders templates so cells best match the photos' aspect ratios (w/h), best first. */
    fun rank(templates: List<CollageTemplates.Template>, aspects: List<Float>, canvasAspect: Float): List<CollageTemplates.Template>
}
// CollageViewModel
fun swap(a: Int, b: Int)            // existing; now also reachable from drag-and-drop
fun setMode(mode: CollageMode)
fun rotateSlot(slot: Int); fun flipSlot(slot: Int)
```

- [ ] **Step 1: Viết test**

```kotlin
class StitchLayoutTest {
    @Test fun verticalScalesToCommonWidth() {
        val r = StitchLayout.compute(listOf(1000 to 500, 500 to 500), vertical = true, crossSide = 1000, spacing = 10)
        assertEquals(1000, r.width); assertEquals(500 + 10 + 1000, r.height)
        assertEquals(StitchLayout.Cell(0, 0, 1000, 500), r.cells[0]); assertEquals(StitchLayout.Cell(0, 510, 1000, 1510), r.cells[1])
    }
    @Test fun horizontalScalesToCommonHeight() {
        val r = StitchLayout.compute(listOf(500 to 1000, 500 to 500), vertical = false, crossSide = 1000, spacing = 0)
        assertEquals(1000, r.height); assertEquals(500 + 1000, r.width)
    }
    @Test fun longSideIsCapped() {                               // Review Focus 5
        val r = StitchLayout.compute(List(20) { 3000 to 8000 }, vertical = true, crossSide = 3000, spacing = 0)
        assertTrue(r.height <= StitchLayout.MAX_LONG_SIDE); assertEquals(20, r.cells.size)
        assertEquals(r.height, r.cells.last().bottom)
        assertEquals(3000f / 8000f, r.width.toFloat() / (r.cells[0].bottom - r.cells[0].top), 0.01f) // aspect kept
    }
    @Test fun emptyInput() { val r = StitchLayout.compute(emptyList(), true, 1000, 0); assertEquals(0, r.cells.size) }
}
class TemplateRankingTest {
    @Test fun portraitPhotosPreferColumns() {
        val t = CollageTemplates.forCount(2)                     // contains a side-by-side and a stacked template
        val best = TemplateRanking.rank(t, listOf(0.5f, 0.5f), canvasAspect = 1f).first()
        val cells = CollageLayout.compute(best.root).cells
        assertTrue(cells.all { it.height > it.width })
    }
    @Test fun keepsAllTemplates() {
        val t = CollageTemplates.forCount(4); assertEquals(t.size, TemplateRanking.rank(t, List(4) { 1f }, 1f).size)
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail.**

- [ ] **Step 3: Cài `StitchLayout` và `TemplateRanking`.** Xếp hạng: điểm của template = tổng `|ln(tỉ lệ ô × canvasAspect / tỉ lệ ảnh)|` theo slot; sắp tăng dần, giữ thứ tự gốc khi bằng điểm. Giới hạn cạnh dài: nếu tổng vượt `MAX_LONG_SIDE` thì thu đều mọi kích thước (kể cả `crossSide`) theo cùng một hệ số.

- [ ] **Step 4: Chạy, xác nhận pass.**

- [ ] **Step 5: Model, renderer, ViewModel**
  - `CollageRenderer.draw`: khi `mode != Grid`, vẽ theo `StitchLayout` (mỗi ảnh lấp đúng ô của nó, không cắt), nền và khoảng cách như cũ; `flipH`/`quarterTurns` của `CellImage` áp cho cả hai chế độ.
  - Xuất ghép dài: `crossSide` = `options.maxSide` kẹp ≤ 4000; decode từng ảnh ở đúng kích thước ô.
  - Khi tạo ảnh ghép mới (trong `init` nếu `templateId` còn là mẫu đầu tiên và chưa có bước undo nào) không đổi gì; thêm nút "Gợi ý" ở bước 6 để áp `TemplateRanking`.

- [ ] **Step 6: `CollageScreen`**
  - Tab "Bố cục": thêm chip chế độ "Lưới", "Nối dọc", "Nối ngang"; nút "Gợi ý" sắp lại danh sách layout theo `TemplateRanking.rank`.
  - **Kéo thả đổi chỗ:** giữ lâu một ô (≥ 400 ms) rồi kéo sang ô khác → `vm.swap`; trong lúc kéo vẽ viền `0xFFF4B860` ở ô đích. Bỏ nút "Đổi chỗ với ô kế".
  - Tab "Ảnh": thêm "Xoay 90°", "Lật" cho ô đang chọn.
  - Ở chế độ nối: ẩn tab "Tỉ lệ" và các chấm chia ô; vùng xem trước cuộn được theo chiều nối.

- [ ] **Step 7: Build** — `scripts/gradle.sh testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`.

- [ ] **Step 8: Commit** — `git commit -m "feat(collage): stitch modes, drag-to-swap, layout suggestions"`

---

### Task 5: Quản lý nháp (nhánh song song E) — spec 10 §10.4

**Files:**
- Modify: `SRC/data/DraftStore.kt`, `SRC/ui/home/HomeScreen.kt`
- Test: `TEST/data/DraftStoreTest.kt`

**Interfaces:**
- Consumes: `Draft`, `DraftKind`, `EditState`, API hiện có của `DraftStore` (`list/load/save/saveThumbnail/thumbnailFile/delete/importSource/newId`) — giữ nguyên chữ ký.
- Produces:

```kotlin
class DraftStore internal constructor(private val draftDir: File, private val sourceDir: File,
                                      private val resolver: ContentResolver?) {
    constructor(context: Context) : this(File(context.filesDir, "drafts"), File(context.filesDir, "sources"), context.contentResolver)
    suspend fun duplicate(id: String): Draft?                 // new id, copies every source file and the thumbnail
    suspend fun deleteAll(ids: Collection<String>)
    /** Deletes source files no draft references. Returns bytes freed. Never touches files newer than 10 minutes. */
    suspend fun cleanOrphanSources(): Long
    suspend fun storageBytes(): Long
    /** Ids whose JSON could not be parsed; their files were renamed to <id>.json.bad and kept. */
    suspend fun damaged(): List<String>
}
```

- [ ] **Step 1: Viết test** (dùng `TemporaryFolder`, `runBlocking`, `resolver = null`)

```kotlin
class DraftStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var drafts: File; private lateinit var sources: File; private lateinit var store: DraftStore
    @Before fun setUp() { drafts = tmp.newFolder("drafts"); sources = tmp.newFolder("sources"); store = DraftStore(drafts, sources, null) }
    private fun source(name: String, ageMs: Long = 3_600_000) = File(sources, name).apply { writeText("img"); setLastModified(System.currentTimeMillis() - ageMs) }

    @Test fun corruptDraftIsQuarantinedNotLost() = runBlocking {      // Review Focus 3
        val good = Draft("a", DraftKind.Edit, listOf(source("s1").path), edit = EditState()); store.save(good)
        File(drafts, "b.json").writeText("{ not json")
        assertEquals(listOf("a"), store.list().map { it.id })
        assertEquals(listOf("b"), store.damaged()); assertTrue(File(drafts, "b.json.bad").exists())
    }
    @Test fun duplicateCopiesSources() = runBlocking {
        val s = source("s1"); store.save(Draft("a", DraftKind.Edit, listOf(s.path), edit = EditState()))
        val copy = store.duplicate("a")!!
        assertNotEquals("a", copy.id); assertNotEquals(s.path, copy.sources[0]); assertTrue(File(copy.sources[0]).exists())
        store.delete(store.load("a")!!); assertTrue(File(copy.sources[0]).exists())
    }
    @Test fun orphanCleanupKeepsReferencedAndFreshFiles() = runBlocking {
        val used = source("used"); val orphan = source("orphan"); val fresh = source("fresh", ageMs = 1_000)
        store.save(Draft("a", DraftKind.Edit, listOf(used.path), edit = EditState()))
        assertEquals(3L, store.cleanOrphanSources())
        assertTrue(used.exists()); assertFalse(orphan.exists()); assertTrue(fresh.exists())
    }
    @Test fun layerImagesCountAsReferenced() = runBlocking {
        val main = source("main"); val sticker = source("sticker")
        store.save(Draft("a", DraftKind.Edit, listOf(main.path), edit = EditState(layers = listOf(ImageLayer(id = "i", source = sticker.path)))))
        store.cleanOrphanSources(); assertTrue(sticker.exists())
    }
    @Test fun deleteAllRemovesFiles() = runBlocking {
        store.save(Draft("a", DraftKind.Edit, listOf(source("s1").path), edit = EditState()))
        store.save(Draft("b", DraftKind.Edit, listOf(source("s2").path), edit = EditState()))
        store.deleteAll(listOf("a", "b")); assertTrue(store.list().isEmpty()); assertEquals(0, sources.listFiles()!!.size)
    }
}
```

- [ ] **Step 2: Chạy, xác nhận fail.**

- [ ] **Step 3: Cài các hàm mới trong `DraftStore`.** Nguồn "được tham chiếu" = `Draft.sources` ∪ `CollageState.images[].source` ∪ `ImageLayer.source`. `list()` đổi tên file hỏng thành `.json.bad` (không xoá). `save` kiểm tra kết quả `renameTo`, thất bại thì ném `IOException`.

- [ ] **Step 4: Chạy, xác nhận pass.**

- [ ] **Step 5: `HomeScreen`**
  - Giữ lâu một nháp → vào **chế độ chọn nhiều** (dấu tích ở góc, chạm để chọn thêm); thanh trên hiện "Đã chọn N", nút "Nhân bản" (chỉ khi N = 1), "Xoá", "Huỷ". Xoá có hộp thoại xác nhận như hiện tại, nội dung: "Xoá N bản nháp? Ảnh gốc trong thư viện và ảnh đã lưu không bị ảnh hưởng."
  - Dòng dưới tiêu đề "Bản nháp": "N bản nháp · X MB" (`storageBytes()`), nút chữ "Dọn bộ nhớ" → `cleanOrphanSources()` → Toast "Đã giải phóng X MB".
  - Nếu `damaged()` không rỗng: dòng cảnh báo "N bản nháp bị hỏng và đã được giữ lại dưới dạng tệp .bad."
  - Khi mở app: gọi `cleanOrphanSources()` một lần trong `LaunchedEffect(Unit)`, không hiện Toast.

- [ ] **Step 6: Build** — `scripts/gradle.sh testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`.

- [ ] **Step 7: Commit** — `git commit -m "feat(drafts): duplicate, bulk delete, orphan cleanup, damaged-draft quarantine"`

---

### Task 6: Gộp nhánh và chạy thử (tuần tự, làm sau cùng)

**Files:**
- Modify: `README.md`, `/Users/tonyh/Documents/_project/Tool/pic-edit/spec/STATUS.md`
- Có thể sửa bất kỳ file nào để giải quyết xung đột hoặc lỗi phát hiện khi chạy thử.

**Interfaces:** Consumes toàn bộ Task 0–5.

- [ ] **Step 1: Gộp** — trên `main`, lần lượt `git merge --no-ff -m "merge: <tên nhánh>" <nhánh>` cho 5 nhánh theo thứ tự Task 5, 4, 2, 3, 1. Sau mỗi lần gộp chạy `scripts/gradle.sh testDebugUnitTest assembleDebug`; lỗi thì sửa rồi commit trước khi gộp nhánh tiếp. Xung đột dự kiến: không có (các nhánh sở hữu file rời nhau); nếu có thì báo lại nhánh nào đã sửa file ngoài phạm vi.

- [ ] **Step 2: Chạy toàn bộ test và lint** — `scripts/gradle.sh testDebugUnitTest lintDebug assembleDebug assembleRelease` → `BUILD SUCCESSFUL`, không có cảnh báo Kotlin (`grep '^w:'` trên log rỗng).

- [ ] **Step 3: Chạy thử trên emulator** (AVD `lumen37`; `adb` tại `~/Library/Android/sdk/platform-tools/adb`; cài bằng `adb install -r app/build/outputs/apk/debug/app-debug.apk`). Với mỗi mục: thực hiện, chụp màn hình, kiểm tra `adb logcat` không có `FATAL EXCEPTION` và không có lỗi biên dịch shader.
  1. Mở nháp cũ có sẵn trên máy ảo → vẫn hiện đúng (Review Focus 1).
  2. Chữ: thêm chữ, đổi màu, kéo, phóng/xoay, lưu ảnh → chữ xuất hiện đúng vị trí trong file xuất. Thêm ảnh làm sticker.
  3. Bộ lọc: nhập một file `.cube` hợp lệ tự tạo (identity 17³ đảo kênh R/B) → màu đổi; nhập file hỏng → Toast lỗi; đánh dấu yêu thích; lưu và áp công thức.
  4. Màu chọn: hút màu lục trên ảnh mẫu, kéo "Bão hoà" về −100 → chỉ vùng lục mất màu.
  5. Cục bộ: đặt 2 điểm, tăng phơi sáng một điểm → chỉ quanh điểm sáng lên; xoay ảnh 90° → điểm vẫn bám đúng chỗ trên ảnh.
  6. Ghép: nối dọc 4 ảnh và xuất; kéo thả đổi chỗ hai ô; "Gợi ý".
  7. Nháp: nhân bản, chọn nhiều và xoá, "Dọn bộ nhớ".

- [ ] **Step 4: Sửa lỗi tìm được ở bước 3**, mỗi lỗi một commit `fix(scope): …`, kèm unit test nếu lỗi nằm ở phần thuần logic.

- [ ] **Step 5: Cập nhật tài liệu** — `README.md` (mục Tính năng, Cấu trúc, cách chạy test `scripts/gradle.sh testDebugUnitTest`) và `spec/STATUS.md` (chuyển các mục đã xong sang bảng "Đã xong", ghi rõ mục nào đã thử trên emulator, mục nào chưa). Commit `docs: update README and status for P1 batch 2`.

- [ ] **Step 6: Báo cáo** — liệt kê: số test, kết quả từng mục chạy thử ở bước 3, lỗi đã sửa, và những gì chưa kiểm chứng được.
