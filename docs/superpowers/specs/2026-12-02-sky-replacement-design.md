# Sky replacement (Bầu trời) — design

Status: approved and implemented (2026-12-02). Built at 513 px input (the frozen graph is fixed at 513), sky = class 3.

## Intent and why
People bring back **travel landscapes with a blown-out white sky** and **outdoor yearbook (kỉ yếu) group photos** where the
sky is white or dull. They want to swap in a good sky and have the photo still look real. A white sky has no detail left,
so colour-editing it (the five existing sky looks) cannot fix it: **replacement is the main need**, colour editing of a sky
that still has detail is secondary.

The user's priorities, in their words: first a **model** that selects the sky; then replace it with a **built-in sky or one
the user picks**; most important, **the colour processing that makes the photo match, automatically**.

## Goals
- One tap: the sky is found by an on-device model and refined to the photo's edges (hair, leaves, roofs).
- Replace it with one of ~8 bundled skies or a sky photo from the user's gallery.
- Automatic colour match of the rest of the photo to the new sky (white balance, brightness, horizon haze, edge light),
  with one "Khớp màu" (match) strength slider; default looks right without touching it.
- Fix-ups: move / zoom the sky, soften the skyline, brush to add / remove sky.
- Works offline; the sky model is bundled (no download).
- Preview, thumbnail and export agree.

## Non-goals
- Animated skies, video, generated skies, relighting faces in 3D, reflections of the new sky in water (maybe later).
- Replacing the existing five sky looks (Trời xanh, Mây kịch tính, Hoàng hôn, Giờ xanh, Đêm sao): they stay for skies that
  still have detail.

## Anti-goals (failure even if it "works")
- Visible halos or a cut-out line around hair, trees or rooftops.
- The "pasted" look: a sunset sky over a foreground still lit like noon.
- APK grows by more than ~4 MB in total (int8 model ≤ ~3 MB + skies ≤ ~1 MB). If only fp16 gives an acceptable mask, the model becomes a download pack instead of growing the APK further.
- A model or sky image with a non-commercial / research-only licence (Lumen is distributed to users). The DeepLab checkpoint (released in Google's Apache-2.0 tensorflow/models zoo, no separate licence line) was accepted by the user knowing this.
- Needing the network.

## Constraints (from the code today)
- All 16 texture units of the develop shader are taken; a new full-res sky texture cannot be added to the shader.
- Region masks (`RegionMask`, `MaskedRegion.kind == "sky"`) are rasterised to a 256 × 256 grid (`RegionMask.TEX`): fine
  for colour regions, too coarse for a replacement edge.
- Existing building blocks: `SkyMask` (sky from depth, top-connected), `SkyPresets` + `applySky` (the five looks, sky +
  inverted "ground" regions), `BackgroundPlate` + the editor's `underlayBackground` (render with a transparent
  background, then draw a photo under it on the CPU — used by cutout "Nền: Ảnh"), `HairMath.guidedFilter` /
  `MaskRefine` (edge refinement on the photo's luma), Depth Anything V2 Small (optional download pack), `ModelRunner`
  (ONNX Runtime), `MaskStore` (saved masks per draft), `DemoThumbs` (engine-rendered thumbnails).
- The machine has no TensorFlow / tf2onnx / onnx Python packages yet; converting the model needs a throwaway venv
  (TensorFlow ~0.5 GB download) — a one-time developer step, not shipped.

## Approaches considered
**Sky model**
1. **DeepLab v3 MobileNetV2 ADE20K (Google, chosen by the user).** tensorflow/models research code is Apache-2.0; the
   checkpoint (`deeplabv3_mnv2_ade20k_train_2018_12_03.tar.gz`, 24.8 MB, input 257, 151 classes) has no separate licence
   statement. Overall mIoU is low (32 %) but sky is ADE20K's easiest large class. Convert frozen graph → ONNX (tf2onnx),
   int8 dynamic quantisation → expected 2–3 MB → **bundled in assets**.
2. SegFormer-B0 ADE20K (NVIDIA): better edges (512 input), ONNX ready (4.4 MB int8), but the NVIDIA Source Code License
   allows "research or evaluation purposes only" — rejected for a distributed app.
3. Depth only (today's `SkyMask`): no new model, but depth is not a sky detector and the user asked for a sky model;
   kept as an optional helper (below).

**Compositing**
1. **Three passes, composited on the CPU (chosen):** (a) the normal develop render of the photo; (b) the **sky plate**
   rendered through the same develop shader with only the photo's *global* edits (adjustments, curves, HSL, split tone,
   filters, effect, grain/vignette) plus the chosen sky colour look as global adjustments — no regions, local points,
   face, makeup, hair, cutout, layers or warps; (c) the **sky mask** rendered as a grey image through the photo's
   geometry only (crop, perspective, liquify, body / hair / face warps, no colour) so the alpha lines up with reshaped
   hair and bodies. Then CPU: sky plate under, photo on top through the alpha, colour match, haze and light wrap. Uses
   `renderToBitmap` with a different source and state (as `renderDemos` does); no texture unit needed, coexists with
   cutout "Nền: Ảnh".
2. Draw the raw sky photo under the render: the sky would miss the photo's look (colour sky over a B&W photo) — rejected.
3. New shader texture for the sky: no free unit; rejected.

**Colour match**
1. **Classical, automatic (chosen):** statistics of the new sky drive adjustments of the foreground (detailed below).
   Small, fast, predictable, tunable.
2. A learned harmonisation network (DoveNet / Harmonizer class): heavy, licences unclear; rejected for now.

## Design

### Sky mask
- Run DeepLab on the preview (long side resized to 257, as trained; normalisation per the model). Sky class index must
  be read from the model's label map after conversion (ADE20K 0-based "sky" = 2; DeepLab's 151-class output may shift it
  by one for "other" — the builder verifies by running on a test photo).
- Probability (softmax of the sky logit, not argmax) → keep only sky connected to the top edge (as `SkyMask` does), drop
  areas under 2 % of the photo; "no sky found" message otherwise.
- If the Depth pack is installed, use depth to remove far-but-not-sky false positives (e.g. a white wall low in the
  frame) — optional, the feature must work without it.
- **Refine to full preview resolution** with the guided filter on the photo's luma in the skyline band
  (`MaskRefine`-style), so hair and leaves get a soft, detailed edge. Store the refined mask in `MaskStore`
  (one id per draft, like the cutout mask).
- **Brush to add / remove sky** (strokes in source uv, applied after refinement), "Đảo" not needed.

### Sky sources
- **Built-in: ~8 skies**, CC0 / public domain, licence verified per file via the Wikimedia Commons API (as done for the
  demo macaw), ~1280 px wide, JPEG q≈75, ≤ ~130 KB each (≤ ~1 MB total). Suggested set: clear blue, blue with white
  clouds, soft cumulus, dramatic clouds, golden sunset, pink dusk, blue hour, starry night. Credits listed in README and
  a small asset notice.
- **User sky:** "Ảnh của bạn" picks from the gallery (Photo Picker), imported into the draft as a source (kept with the
  draft like `bgImage`).
- Each sky gets a precomputed "light" profile when loaded: mean colour and luminance of its lower third (the horizon
  band), overall brightness, saturation.

### Placement
- Cover-fit to the output frame like `BackgroundPlate`, aligned so the sky's lower edge sits at the photo's skyline (the
  lowest row of the sky mask, per column average), zoom 1–4×, move horizontally / vertically, flip horizontally.

### Automatic colour match (the important part)
Computed from the stored sky state every time (authoritative: changing sky, slider or placement recomputes it; nothing is
written into the user's regions, so no region slot is used and existing regions are untouched). Applied on the CPU in
the composite to the foreground (inverse sky alpha, soft) with one strength `match` 0..1 (default ~0.6–0.7, builder
tunes on test photos). Hand fine-tuning of the foreground stays possible with the normal tools (Chỉnh, Vùng):
1. **White balance / tint** shift of the foreground toward the sky's horizon colour (warm sunset → warmer ground,
   blue hour → cooler, dimmer).
2. **Exposure / brightness** so the foreground's mid-tones sit plausibly against the sky's brightness (a night sky
   darkens the ground; a bright day sky leaves it).
3. **Contrast / saturation** nudge for dusk/night skies (lower saturation in low light).
4. **Horizon haze:** blend a little of the sky's horizon colour into distant parts of the foreground — by depth when the
   Depth pack is present, otherwise by closeness to the skyline (a band just below it).
5. **Light wrap:** a thin, blurred spill of the sky colour onto foreground edges next to the sky (≈1 % of the short side),
   which hides residual edge errors around hair and leaves.
- Faces get a weaker shift (cap) so people in yearbook photos do not turn orange or grey: limit the WB/exposure change
  where the face pipeline finds faces, if faces are already detected; otherwise a global cap.

### Data model
- New `EditState.sky: SkyReplace` (serialisable, defaults = off): `source` (built-in id or a draft source path),
  `maskId` (refined mask in `MaskStore`), `strokes` (add / remove brush), `match`, `scale`, `x`, `y`, `flipH`, `feather`,
  `look` (one of the five colour looks applied to the new sky, or none). Old drafts load unchanged.
- When a replacement is active the five looks colour the **new** sky (in pass b); when none is active they keep today's
  behaviour (sky region on the photo's own sky). `applySky` stays for that case.
- Undo / redo, draft reopen and copy / paste of edits follow `EditState` as usual; the sky photo is a draft source.

### UI
- New tool **"Bầu trời"** in the Bộ lọc group (next to Vùng), plus a Home shortcut; opening it runs sky detection on
  first use (spinner, "Đang tìm bầu trời…").
- Panel: row of sky tiles (built-ins with their own thumbnail, "Ảnh của bạn", "Không thay"), then the five existing
  colour looks under "Chỉnh màu trời"; sliders: Khớp màu, Phóng to, Ngang, Dọc, Mềm viền; brush chips Thêm trời / Bớt
  trời with size; hold to compare.
- The existing "Bầu trời" row in Vùng moves here (single place for sky).

### Model packaging
- Bundled `assets/models/sky_deeplab_mnv2_ade20k_int8.onnx` (expected 2–3 MB) with a MODELS.md row (source URL,
  SHA-256, licence note: tensorflow/models Apache-2.0, checkpoint released in that repo's model zoo, ADE20K data).
- Conversion script kept in `scripts/` (venv, tf2onnx, onnxruntime quantize_dynamic), not part of the build.

## Testing
- Unit tests (JVM): mask post-process (top-connected, min share, brush add/remove), skyline row, placement maths, colour
  profile of a sky, match maths (WB/exposure deltas, face cap), haze and light-wrap weights.
- Emulator: a travel landscape with a white sky (trees and buildings at the skyline), an outdoor group photo with hair
  against white sky, a photo without sky ("no sky" message), a user sky from the gallery; preview vs export match;
  draft reopen keeps the result.

## Left to the builder
- Exact thresholds, default `match`, light-wrap width, haze band, the face cap value, sky tile thumbnail size.
- Which 8 skies, within the licence and size rules above.
- Whether DeepLab runs at 257 or at a larger size if the converted graph accepts it and quality improves.

## Decisions made in review (builder questions)
- Size: ≤ ~4 MB total; int8 model bundled; fp16-only → download pack.
- Licence: DeepLab checkpoint accepted by the user.
- New sky gets the photo's global look and the chosen colour look (pass b), so it never looks pasted.
- Sky alpha follows all geometry and warps (pass c).
- `SkyReplace` is the single source of truth; colour match is recomputed, never stored in regions.

## Risks
- The checkpoint has no explicit licence line of its own; if that is not acceptable, the fallback is depth + colour
  heuristics (today's `SkyMask`) with the same refinement and colour match.
- tf2onnx conversion of the 2018 frozen graph may need opset tweaks; if int8 hurts the mask, ship fp16 (~4–5 MB).
- 257-px masks are coarse; quality at the skyline depends on the guided-filter refinement.
