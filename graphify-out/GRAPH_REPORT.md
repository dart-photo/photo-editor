# Graph Report - lumen  (2026-11-19)

## Corpus Check
- 147 files · ~98,756 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 10 file(s) not represented in the graph (top: .xml 3, .properties 2, (none) 1)

## Summary
- 1535 nodes · 5130 edges · 56 communities (43 shown, 13 thin omitted)
- Extraction: 97% EXTRACTED · 3% INFERRED · 0% AMBIGUOUS · INFERRED: 179 edges (avg confidence: 0.85)
- Token cost: 189,092 input · 0 output

## Community Hubs (Navigation)
- Editor Compose UI
- Math Helpers Across Tools
- Layer Masks And Frames
- Brush And Region Masks
- Unit Tests And Analysis
- Geometry And Crop
- Filters LUTs And Stitch
- GL Renderer Core
- Draft Storage
- Settings Hints And Export IO
- Histogram And Preview
- Liquify Warp Field
- Frame Layout Math
- Collage Renderer
- App Navigation
- Batch Edit And Clone Patch
- Presets And Recipes
- Light Effects
- Polygon Collage Cells
- Adjustment Keys
- Shared Sliders And Panels
- Edit State Model
- Clone And Heal Math
- User Collage Templates
- Plan Constraints
- Plan Shader Features
- Collage Split Tree
- Collage Template Catalogue
- Editor Tool Enum
- Collage Backgrounds
- Colour Wheels
- Free Collage Layout
- Plan Collage And Frames
- Export Dialog And Hints
- Colour Panel Controls
- Collage Modes
- Plan Settings And Presets
- Edit Clipboard
- Editor ViewModel
- Plan Shapes And Text
- Local Point Math
- Plan Tools Overview
- Plan Strokes And Masks
- Collage Tool Tabs
- Filter Groups
- Frame Panel UI
- Settings Screen
- Shader Design Notes
- Build Script
- Shader Source

## God Nodes (most connected - your core abstractions)
1. `EditState` - 130 edges
2. `EditorViewModel` - 88 edges
3. `Stroke` - 70 edges
4. `CropState` - 56 edges
5. `EditorScreen()` - 52 edges
6. `LabeledSlider()` - 49 edges
7. `Geometry` - 44 edges
8. `CollageState` - 41 edges
9. `AdjustKey` - 35 edges
10. `Row` - 34 edges

## Surprising Connections (you probably didn't know these)
- `Lumen offline photo editor (MVP)` --references--> `Lumen P1 batch 5 implementation plan`  [INFERRED]
  README.md → docs/superpowers/plans/2026-11-19-lumen-p1-batch5.md
- `Lumen offline photo editor (MVP)` --references--> `Lumen P1 batch 6 implementation plan`  [INFERRED]
  README.md → docs/superpowers/plans/2026-11-19-lumen-p1-batch6.md
- `Lumen offline photo editor (MVP)` --references--> `Lumen P1 batch 3 implementation plan`  [INFERRED]
  README.md → docs/superpowers/plans/2026-11-19-lumen-p1-batch3.md
- `Lumen offline photo editor (MVP)` --references--> `Lumen P1 batch 4 implementation plan`  [INFERRED]
  README.md → docs/superpowers/plans/2026-11-19-lumen-p1-batch4.md
- `Lumen offline photo editor (MVP)` --references--> `Lumen P1 batch 7 implementation plan`  [INFERRED]
  README.md → docs/superpowers/plans/2026-11-19-lumen-p1-batch7.md

## Import Cycles
- None detected.

## Hyperedges (group relationships)
- **Lumen P1 parallel batch plans (Task 0 seams, worktree tasks, merge)** — docs_superpowers_plans_2026_11_19_lumen_p1_parallel_parallel_worktree_strategy, docs_superpowers_plans_2026_11_19_lumen_p1_parallel_plan, docs_superpowers_plans_2026_11_19_lumen_p1_batch3_plan, docs_superpowers_plans_2026_11_19_lumen_p1_batch4_plan, docs_superpowers_plans_2026_11_19_lumen_p1_batch5_plan, docs_superpowers_plans_2026_11_19_lumen_p1_batch6_plan, docs_superpowers_plans_2026_11_19_lumen_p1_batch7_plan, docs_superpowers_plans_2026_11_19_lumen_p1_batch8_plan [EXTRACTED 1.00]
- **Source-uv anchored brush/position tools via Geometry mapping** — docs_superpowers_plans_2026_11_19_lumen_p1_parallel_geometry_mapping, docs_superpowers_plans_2026_11_19_lumen_p1_parallel_localpoint, docs_superpowers_plans_2026_11_19_lumen_p1_batch4_mosaicmask, docs_superpowers_plans_2026_11_19_lumen_p1_batch6_warpfield, docs_superpowers_plans_2026_11_19_lumen_p1_batch6_clonemath, docs_superpowers_plans_2026_11_19_lumen_p1_batch7_lightstate, docs_superpowers_plans_2026_11_19_lumen_p1_batch8_regionmask [INFERRED 0.85]
- **Shader hook blocks bound by per-feature uniform binders from EditRenderer** — docs_superpowers_plans_2026_11_19_lumen_p1_parallel_editrenderer, docs_superpowers_plans_2026_11_19_lumen_p1_parallel_shader_canvastosrc, docs_superpowers_plans_2026_11_19_lumen_p1_batch7_lightuniforms, docs_superpowers_plans_2026_11_19_lumen_p1_batch7_lensuniforms, docs_superpowers_plans_2026_11_19_lumen_p1_batch8_regionuniforms, docs_superpowers_plans_2026_11_19_lumen_p1_batch8_wheeluniforms [EXTRACTED 1.00]

## Communities (56 total, 13 thin omitted)

### Community 0 - "Editor Compose UI"
Cohesion: 0.07
Nodes (24): Looks, LumenApp, AdjustGroup, Color, Detail, Effect, Light, CurveChannel (+16 more)

### Community 1 - "Math Helpers Across Tools"
Cohesion: 0.05
Nodes (12): Curves, MosaicMask, CurveEditor(), CloneOverlay(), LightOverlay(), lightSection(), spotIndexOf(), LiquifyOverlay() (+4 more)

### Community 2 - "Layer Masks And Frames"
Cohesion: 0.07
Nodes (14): LayerMask, LayerMath, Extent, LayerRenderer, TextBlock, ImageLayer, Layer, PaintLayer (+6 more)

### Community 3 - "Brush And Region Masks"
Cohesion: 0.07
Nodes (9): RegionMask, RegionUniforms, StrokeMath, MaskedRegion, Stroke, RegionOverlay(), MosaicMaskTest, RegionMaskTest (+1 more)

### Community 4 - "Unit Tests And Analysis"
Cohesion: 0.05
Nodes (13): AutoEnhance, ShapeMath, StickerPack, Sticker, TextStyles, Style, A11yLabels, AutoEnhanceTest (+5 more)

### Community 5 - "Geometry And Crop"
Cohesion: 0.07
Nodes (21): Geometry, Size, CropState, canvasBox(), CropOverlay(), Handle, BottomLeft, BottomRight (+13 more)

### Community 6 - "Filters LUTs And Stitch"
Cohesion: 0.06
Nodes (16): StitchLayout, Cell, Result, CubeLut, LutStore, Entry, Look, displayName() (+8 more)

### Community 7 - "GL Renderer Core"
Cohesion: 0.06
Nodes (8): EditRenderer, Effects, Effect, GlUtil, LensUniforms, LightUniforms, WheelUniforms, EffectsTest

### Community 8 - "Draft Storage"
Cohesion: 0.10
Nodes (6): Draft, DraftKind, Collage, Edit, DraftStore, DraftStoreTest

### Community 9 - "Settings Hints And Export IO"
Cohesion: 0.08
Nodes (10): HintStore, ExportFormat, Jpeg, Png, WebP, ImageIO, AppSettings, SettingsStore (+2 more)

### Community 10 - "Histogram And Preview"
Cohesion: 0.08
Nodes (6): Histogram, PreviewView, channelLine(), corner(), HistogramStrip(), HistogramTest

### Community 11 - "Liquify Warp Field"
Cohesion: 0.21
Nodes (5): WarpField, Reshape, WarpState, WarpStroke, WarpFieldTest

### Community 12 - "Frame Layout Math"
Cohesion: 0.17
Nodes (6): FrameMath, Layout, SizePreset, FrameRenderer, FrameState, FrameMathTest

### Community 13 - "Collage Renderer"
Cohesion: 0.25
Nodes (3): CollageRenderer, CollageState, CollageCanvas()

### Community 14 - "App Navigation"
Cohesion: 0.11
Nodes (13): AppRoot(), MainActivity, Screen, Batch, Collage, Editor, Home, Settings (+5 more)

### Community 15 - "Batch Edit And Clone Patch"
Cohesion: 0.10
Nodes (4): BatchItem, BatchPlan, ClonePatch, History

### Community 16 - "Presets And Recipes"
Cohesion: 0.15
Nodes (5): Preset, PresetStore, Adjustments, AdjustPanel(), PresetStoreTest

### Community 17 - "Light Effects"
Cohesion: 0.26
Nodes (9): LightFx, Ambient, Leak, AmbientLight, LeakLight, LightState, RayLight, SpotLight (+1 more)

### Community 18 - "Polygon Collage Cells"
Cohesion: 0.18
Nodes (5): PolyLayouts, PolyHandle, PolyLayout, polyHandleDistance(), PolyLayoutTest

### Community 19 - "Adjustment Keys"
Cohesion: 0.08
Nodes (23): AdjustKey, Blacks, Brightness, Clarity, Contrast, Dehaze, Exposure, Fade (+15 more)

### Community 20 - "Shared Sliders And Panels"
Cohesion: 0.14
Nodes (14): Row, LabeledSlider(), ClonePanel(), LayersPanel(), ShapeControls(), TextControls(), LensPanel(), LiquifyPanel() (+6 more)

### Community 21 - "Edit State Model"
Cohesion: 0.29
Nodes (12): CloneState, CurvePoint, CurvesState, EditState, EffectState, FilterState, HslState, LocalPoint (+4 more)

### Community 22 - "Clone And Heal Math"
Cohesion: 0.23
Nodes (3): CloneMath, CloneStroke, CloneMathTest

### Community 23 - "User Collage Templates"
Cohesion: 0.21
Nodes (3): CollageTemplate, CollageTemplateStore, CollageTemplateStoreTest

### Community 24 - "Plan Constraints"
Cohesion: 0.14
Nodes (13): Lumen P1 batch 3 implementation plan, Lumen P1 batch 4 implementation plan, Lumen P1 batch 5 implementation plan, Lumen P1 batch 6 implementation plan, Lumen P1 batch 7 implementation plan, Lumen P1 batch 8 implementation plan, Lumen P1 batch 2 parallel implementation plan, spec/11-ai-models.md (P2/P3 on-device AI) (+5 more)

### Community 25 - "Plan Shader Features"
Cohesion: 0.12
Nodes (19): Geometry.perspective / perspectiveInverse, Shaped vignette (roundness, feather), Effects (7 art effects), EffectState, Geometry.lensMap / stretchY (lens correction and band stretch), LensUniforms, LightFx, LightUniforms (+11 more)

### Community 26 - "Collage Split Tree"
Cohesion: 0.22
Nodes (9): CellRect, CollageLayout, ComputedLayout, Divider, Axis, LayoutNode, Leaf, Split (+1 more)

### Community 27 - "Collage Template Catalogue"
Cohesion: 0.18
Nodes (7): CollageTemplates, L, S, Spec, Template, TemplateRanking, TemplateRankingTest

### Community 28 - "Editor Tool Enum"
Cohesion: 0.11
Nodes (19): Tool, Adjust, Clone, Color, Crop, Curves, Effect, Filter (+11 more)

### Community 31 - "Free Collage Layout"
Cohesion: 0.27
Nodes (3): FreeLayout, CellImage, FreeLayoutTest

### Community 32 - "Plan Collage And Frames"
Cohesion: 0.17
Nodes (16): FreeLayout (free-form scrapbook collage), CollageBackground (gradient and blurred backgrounds), Subtitle-style stitch band, CollageTemplateStore (user collage templates), FrameMath (frame layout, 8192 px cap), FrameRenderer, FrameState, Mirror/edge frame fills and SIZE_PRESETS (+8 more)

### Community 33 - "Export Dialog And Hints"
Cohesion: 0.15
Nodes (9): ExportOptions, CollageScreen(), ExportDialog(), HintBanner(), EditorScreen(), AspectOption, CropPanel(), CurvesPanel() (+1 more)

### Community 34 - "Colour Panel Controls"
Cohesion: 0.22
Nodes (11): Box, Column, ColorPanel(), ColorWheelControl(), HslBandsPanel(), HueSlider(), replace(), SplitTonePanel() (+3 more)

### Community 35 - "Collage Modes"
Cohesion: 0.13
Nodes (8): CollageMode, Free, Grid, StitchHorizontal, StitchVertical, LayoutPicker(), MyTemplates(), CollageViewModel

### Community 36 - "Plan Settings And Presets"
Cohesion: 0.16
Nodes (15): AutoEnhance, SettingsScreen, SettingsStore / AppSettings, EditClipboard (copy/paste edits), Preset JSON export/import (lumenPreset v1), BatchPlan, BatchViewModel / BatchScreen, Histogram (+7 more)

### Community 40 - "Plan Shapes And Text"
Cohesion: 0.22
Nodes (12): Layer blend modes, ShapeLayer, ShapeMath (outlines, blends, tile centres), Tiled text watermark, StickerPack (12 vector stickers), TextStyles (6 text presets), LayerMask (shape masks for layers), Layer sealed class (+4 more)

### Community 42 - "Plan Tools Overview"
Cohesion: 0.22
Nodes (11): Home tool grid (open editor at a tool), CloneMath (clone stamp and heal), ClonePatch, A11yLabels and 48 dp touch targets, DraftStore (duplicate, orphan cleanup, quarantine), Editor tool panels (ui/editor/tools, LabeledSlider, ToolTab), EditorScreen, EditorViewModel (+3 more)

### Community 43 - "Plan Strokes And Masks"
Cohesion: 0.31
Nodes (8): PaintLayer, Stroke, StrokeMath, MosaicMask (source-space coverage mask), MosaicState, CloneState / CloneStroke, WarpField (displacement field), WarpState / WarpStroke / Reshape

### Community 44 - "Collage Tool Tabs"
Cohesion: 0.40
Nodes (5): CollageTool, Border, Layout, Photo, Ratio

### Community 45 - "Filter Groups"
Cohesion: 0.40
Nodes (5): FilterGroup, All, Favourite, Mine, Recipe

### Community 46 - "Frame Panel UI"
Cohesion: 0.70
Nodes (4): CustomSize(), FramePanel(), Swatches(), ToggleRow()

### Community 47 - "Settings Screen"
Cohesion: 0.60
Nodes (4): formatMb(), Label(), Section(), SettingsScreen()

### Community 50 - "Build Script"
Cohesion: 0.50
Nodes (3): ANDROID_HOME, JAVA_HOME, gradle.sh script

## Knowledge Gaps
- **96 isolated node(s):** `Home`, `Settings`, `Edit`, `Collage`, `Jpeg` (+91 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 214 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **13 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `EditState` connect `Edit State Model` to `Editor Compose UI`, `Math Helpers Across Tools`, `Layer Masks And Frames`, `Brush And Region Masks`, `Unit Tests And Analysis`, `Geometry And Crop`, `Filters LUTs And Stitch`, `GL Renderer Core`, `Draft Storage`, `Histogram And Preview`, `Liquify Warp Field`, `Frame Layout Math`, `App Navigation`, `Batch Edit And Clone Patch`, `Presets And Recipes`, `Light Effects`, `Shared Sliders And Panels`, `Export Dialog And Hints`, `Colour Panel Controls`, `Edit Clipboard`, `Editor ViewModel`, `App Stores Wiring`, `Frame Panel UI`?**
  _High betweenness centrality (0.207) - this node is a cross-community bridge._
- **Are the 8 inferred relationships involving `Stroke` (e.g. with `CollageCanvas()` and `CropOverlay()`) actually correct?**
  _`Stroke` has 8 INFERRED edges - model-reasoned connections that need verification._
- **What connects `Home`, `Settings`, `Edit` to the rest of the system?**
  _96 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Editor Compose UI` be split into smaller, more focused modules?**
  _Cohesion score 0.0661970764220253 - nodes in this community are weakly interconnected._
- **Why does `Stroke` connect `Brush And Region Masks` to `Editor Compose UI`, `Math Helpers Across Tools`, `Layer Masks And Frames`, `Export Dialog And Hints`, `Colour Panel Controls`, `Geometry And Crop`, `Unit Tests And Analysis`, `Histogram And Preview`, `Collage Renderer`, `Shared Sliders And Panels`, `Edit State Model`?**
  _High betweenness centrality (0.056) - this node is a cross-community bridge._
- **Are the 6 inferred relationships involving `EditorScreen()` (e.g. with `Box` and `Column`) actually correct?**
  _`EditorScreen()` has 6 INFERRED edges - model-reasoned connections that need verification._
- **Should `Math Helpers Across Tools` be split into smaller, more focused modules?**
  _Cohesion score 0.05194805194805195 - nodes in this community are weakly interconnected._