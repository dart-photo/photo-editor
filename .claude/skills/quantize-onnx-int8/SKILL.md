---
name: quantize-onnx-int8
description: Shrink a Lumen AI model (ONNX) with int8 weights, prove it still gives the same results on desktop and on Android, publish it on the image-generator-model release and point ModelPacks.kt at it. Use whenever someone wants a smaller model, a smaller download, "lượng tử hoá", "int8", "quantize", "giảm dung lượng model", adds a new downloadable model pack, sees a model behave differently on Android than on desktop (fp16 colours, saturation, NaN), or asks whether a model in assets/models or ModelPacks.kt can be made lighter, even if they do not say "int8".
---

# Int8 weights for Lumen's ONNX models

Lumen downloads its big models as packs (`app/src/main/java/app/lumen/editor/data/ModelPacks.kt`). Storing the weights as int8 makes the download about 4× smaller without changing the network's inputs, outputs or arithmetic. This skill is the method that worked for MobileSAM, GFPGAN and DDColor (release `models-2026.11.21`), and the traps found on the way, so the next model goes faster.

## What this does and does not buy

- **Download / storage: ~4× smaller.** Weights are stored as int8 plus one fp32 scale per output channel (or per block of 32), and turned back into fp32 by a `Cast → Mul` in the graph. ONNX Runtime constant-folds that at load.
- **RAM: not smaller.** After loading, the weights are fp32 again. Do not promise lower memory or out-of-memory fixes.
- **Speed: about the same** as fp32 on CPU. Do not promise faster inference.
- **Accuracy:** per-channel int8 weights are usually indistinguishable. Prove it with the gate below every time anyway: MI-GAN looked fine and failed.

To make a model faster or lighter in RAM, you need real int8 compute (QDQ / QOperator) or a smaller architecture. Both broke the networks tried so far (see "What failed"). Treat that as a separate research task, not part of this recipe.

## Decide first: is it worth it?

| Model kind | Expectation |
|---|---|
| Large conv / transformer weights (GFPGAN 340 MB, DDColor, SAM) | Good candidate, about 4× smaller |
| Model already fp16 | Only about 2× more. Up-cast to fp32 first, then quantize (as was done for DDColor) |
| Small model, or mostly activations / ops (MODNet) | Gain too small (MODNet: 9 %). Skip |
| Inpainting / generative with fine texture (MI-GAN) | Risky: failed at 29.4 dB. Measure the hole region specifically |
| Depth (Depth Anything v2) | Rejected earlier (about 20 % deviation). Do not retry without a new method |

## Workflow

The scripts in `scripts/` are the ones used for the published release (Apache-2.0, copied from the image-generator-model repo). They read paths from environment variables:

- `MODEL_PACKS`: folder with the original models
- `TEST_IMAGES`: folder with test photos (`emu/` sub-folder)
- `SAMPLE_IMAGES`: more photos
- `INT8_ROOT`: output, gets `models/` and `report/`

Never hard-code personal paths in them: the scripts are public.

```bash
# Python on this Mac: uv, no project, sandbox off (uv needs its cache and the network)
PY="uv run --native-tls --no-project --python 3.12 --with onnx --with onnxruntime==1.32.0 --with numpy --with pillow python"
export MODEL_PACKS=... TEST_IMAGES=... SAMPLE_IMAGES=... INT8_ROOT=...
$PY scripts/inspect_models.py                # IO names, shapes, opsets, initializer sizes
$PY scripts/quantize.py gfpgan wo            # per-channel weight-only  -> $INT8_ROOT/models/gfpgan.wo.onnx
$PY scripts/quantize.py sam_enc wob          # block-32 weight-only (finer, ~+12 % size)
$PY scripts/evaluate.py gfpgan wo wob        # metrics, timing, side-by-side PNGs in report/gfpgan/
$PY scripts/make_report.py                   # REPORT.md across models
```

### Steps

1. **Add the model to the scripts.** This means three places:
   - `ORIG` in `common.py`: the path to the original.
   - `feeds.py`: an input builder that mirrors the app's pre-processing exactly. Read the engine class in `app/src/main/java/app/lumen/editor/engine/ai/` for resize, normalisation, padding and channel order. A wrong pre-processing makes every metric meaningless.
   - `evaluate.py`: an `eval_<model>` function and its metric.
2. **Fix the pass threshold before measuring.** Writing it down first stops you from moving the goalposts after seeing the numbers.
   - Images: PSNR ≥ 35 dB or mean abs diff ≤ 2/255. Compute it on the region the feature uses: the face crop for GFPGAN, the hole for inpainting.
   - Masks: IoU ≥ 0.98, on the app's real threshold and resolution.
   - Colour (DDColor): mean |Δab| ≤ 2 in Lab.
   - Judge on the **worst** of 5–7 varied photos, not the average.
3. **Quantize with `wo`** (per output channel). If it fails, or it is a transformer with large MatMuls (SAM), try `wob` (block 32). Keep the file name ending `_int8w.onnx`.
4. **Evaluate.** Check `same_io` is true, the worst-case metric passes, and timing is not worse. Look at the diff PNGs as well: a metric can pass while one image shows a visible artefact.
5. **Validate on Android.** The desktop CPU is not the phone. See the next section.
6. **Publish and wire it into the app** (see "Publish").

## Device validation (emulator `lumen37` or a phone)

ONNX Runtime Android can differ from desktop: the fp16 DDColor over-saturated on Android only, because of fp16 arithmetic. An int8-weight file computes in fp32, which fixed it. Always run the new file inside the app:

```bash
adb push ddcolor_tiny_int8w.onnx /data/local/tmp/
adb shell run-as app.lumen.editor.debug cp /data/local/tmp/ddcolor_tiny_int8w.onnx files/models/ddcolor_tiny_int8w.onnx
```

- Use the app's file name: the `ModelFile.name` in ModelPacks.kt, or the engine's `MODEL` constant.
- Then use the feature in the app.
- Compare the result with the desktop fp32 output on the same photo: pull the exported image, compute the same metric. The release's DDColor scored Δab 1.1 between Android and desktop fp32.
- Test the multi-file case too (SAM's encoder + decoder together): the pair must pass, not each file alone. The release's SAM pair reached IoU ≥ 0.990.

## Publish

Model files live in `github.com/thanhngochoang/image-generator-model`, which is public:

- Sources: Git LFS, `*.onnx` and `*.zip`.
- Downloads: **GitHub Release assets**, which have no LFS bandwidth quota.
- Git there uses the `thanhngochoang` SSH key via `core.sshCommand`.
- `gh` must be on account `thanhngochoang` (`gh auth switch`). Switch back to the work account afterwards.

Publishing is outward-facing, so ask the user before every push or release.

1. In the model repo, update these, then commit and push:
   - The file, under `<model>/`.
   - `README.md`: the table row, source URL pinned to a commit, quality numbers, SHA-256 and licence.
   - Any licence file the original requires (GFPGAN carries non-commercial parts).
2. Upload the release assets:
   - Create a new tag `models-YYYY.MM.DD`, or upload to the current one if it is unreleased.
   - Never replace an asset in a published tag: installed apps pin its SHA.
   - A multi-file pack ships as one **stored** (not compressed) zip whose entries carry the app's file names.
   - Afterwards, download each asset anonymously and check its SHA-256.
3. In Lumen, edit `ModelPacks.kt`:
   - Point `MODEL_REPO` at the release tag. A new tag gets a new constant; leave the packs on older tags alone.
   - Set the `ModelFile(name, sha256, bytes)` values and, for a zip pack, `zipSha256`.
   - If the old file could already be installed and behaves differently (as fp16 DDColor did), give the new file **a new name**, so the old copy no longer counts as installed.
4. Update `ModelPacksTest.kt` (`int8PacksComeFromTheModelRelease`: exact URL, SHA and size) and the engine `MODEL` constant if the name changed.
5. Update the docs:
   - `app/src/main/assets/models/MODELS.md`: source, size, licence, and that the file is derived.
   - The README sizes.
   - The `spec/STATUS.md` section.
6. Run `python3 scripts/check-model-packs.py`. It resolves `CONST + "path"` URLs and downloads GitHub release assets to verify the SHA. Then run `zsh scripts/gradle.sh testDebugUnitTest lintDebug assembleDebug` (sandbox off).
7. On the emulator, delete the installed pack in Settings → AI models, download it from inside the app, then use the feature.

## What failed (do not retry blindly)

- **`quantize_dynamic` with Conv (ConvInteger).** It broke GFPGAN and others: dynamic activation quantization on conv outputs destroys detail, and ConvInteger is slow on ORT mobile.
- **Static QDQ (`quantize_static`, MinMax and Percentile 99.999).** Large errors on every model tried, even with calibration images built from the app's own pre-processing.
- **fp16 weights / fp16 models on Android.** fp16 arithmetic in ORT Android changes the results (DDColor saturation). Keep fp32 compute unless you have measured fp16 on the device.
- **Weight-only on MI-GAN.** Hole PSNR 29.4 dB: fails. Keep the original.
- **MODNet.** IoU 0.9988 but only 9 % smaller: not worth a new file.
- **Depth Anything v2 int8.** About 20 % deviation earlier: rejected.

## Ideas for next time

- If RAM matters, try int8 compute only on MatMul in transformer blocks (`dyn` on SAM's MatMuls), and gate it with the same thresholds.
- Try `wob` with block 64 or 128 to trade a little accuracy for size on large-K layers.
- Lower `min_elems` (default 1024) to also quantize medium tensors; check the gain is real.
- Add each new model's eval case to `evaluate.py` and keep its `results_<model>.json`, so a re-run after an ONNX Runtime upgrade shows any drift.

## Environment notes (this Mac)

- Corporate TLS proxy:
  - `uv` needs `--native-tls`.
  - `curl` to Hugging Face needs `--cacert <repo>/../.certs/cloudflare-gateway.pem`.
  - GitHub works with system certs outside the sandbox.
- Hugging Face URLs in ModelPacks.kt must be pinned to a 40-hex commit (`/resolve/<sha>/`). GitHub release URLs go by tag, and the SHA-256 guards them.
- Do not commit `__pycache__/` (it is gitignored). Do not commit the original models to Lumen: they are over GitHub's 100 MB limit.
