# Lumen: Google Photos as a photo source Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.
> Executed natively in one session (coordinator brief: plan, TDD, build, commit; no emulator).

**Goal:** every photo pick in Lumen first asks "Chọn ảnh từ": **Thư viện ảnh** (system Photo Picker, as today) or **Google Photos** (`ACTION_GET_CONTENT` sent to `com.google.android.apps.photos`; "Ứng dụng khác…" = system chooser when Google Photos is missing).

**Architecture:** one composable helper `ui/common/PhotoSource.kt` (`rememberPhotoPicker(max, onPicked)` → `PhotoPickerHandle.launch()`) owns the source sheet, both launchers and result parsing; the pure `ui/common/PhotoResultParser.kt` turns an intent result into the accepted list. Call sites keep their own import code, which copies the picked image into app storage at once (`DraftStore.importSource`, logo/sticker files, or an immediate decode).

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 (`ModalBottomSheet`), Activity Result API. No new library, no new permission.

**Spec:** coordinator brief "Google Photos as a photo source" (2026-11-21), user request "Cho phép app lấy ảnh từ google photos đi".

## Global Constraints
- No new library, no new permission (`READ_MEDIA_IMAGES` must NOT be added); `<queries>` for the Google Photos package is allowed (not a permission).
- minSdk 29; unique Compose keys; no new Kotlin warnings; existing 1139 tests stay green.
- Lumen makes no network call; Google Photos downloads cloud items itself.
- Never store a picked `content://` URI: copy / decode right away.
- `.cube`, `.lumenpreset` and model-pack file pickers stay as they are.
- Strings: `values/strings_common.xml` (vi) + `values-en/strings_common.xml` (en).
- Do not touch `spec/STATUS.md`; one README line in "Trang chủ".

## Review Focus
1. Google Photos returns more than `max` items (it ignores any limit) → first `max` kept, toast "too many".
2. A video or other non-image in the result → dropped (toast), images still imported.
3. Grant revoked / cloud item unreadable (`SecurityException`, `FileNotFoundException`) → clear toast, no crash (Home, Layers, Collage replace previously crashed or showed raw messages).
4. User dismisses the source sheet or backs out of either picker → `onPicked(emptyList())`, so Home clears its pending tool.
5. Result with both `data` and `clipData` (some apps set both) → no duplicate import.

---

### Task 1: PhotoResultParser (pure, TDD)

**Files:**
- Create: `app/src/main/java/app/lumen/editor/ui/common/PhotoResultParser.kt`
- Test: `app/src/test/java/app/lumen/editor/ui/common/PhotoResultParserTest.kt`

**Interfaces:**
- Produces: `object PhotoResultParser { fun <T> parse(single: T?, clip: List<T>, max: Int, mimeOf: (T) -> String?): PickResult<T> }`, `data class PickResult<T>(val accepted: List<T>, val tooMany: Boolean, val skipped: Int)`.
- Rules: candidates = clip items, plus `single` when not already in clip, de-duplicated in order; drop items whose MIME is known and not `image/*` (`skipped`); unknown (null) MIME is kept (decode errors are reported by the call site); `accepted` = first `max`; `tooMany` = images > max.

- [ ] Tests: `singleImageAccepted`, `cancelGivesEmpty`, `clipCappedAtMaxAndFlagsTooMany` (5 of max 3 → 3, true), `exactlyMaxIsNotTooMany`, `nonImagesSkippedAndCounted` (video/mp4 + application/pdf → skipped 2), `unknownMimeKept`, `singleAlsoInClipNotDuplicated`, `singleNotInClipAdded`, `mimeIsCaseInsensitive` (`IMAGE/JPEG`).
- [ ] Run `zsh scripts/gradle.sh testDebugUnitTest --tests '*PhotoResultParserTest'` → FAIL (unresolved reference).
- [ ] Implement; rerun → PASS.
- [ ] Commit `feat(picker): parse photo results from other apps`.

### Task 2: PhotoSource helper + strings + manifest

**Files:**
- Create: `ui/common/PhotoSource.kt`, `res/values/strings_common.xml`, `res/values-en/strings_common.xml`
- Modify: `AndroidManifest.xml` (`<queries>`: `<package android:name="com.google.android.apps.photos"/>` and `<intent>` GET_CONTENT `image/*`; header comment)

**Interfaces:**
- Produces: `@Composable fun rememberPhotoPicker(max: Int = 1, onPicked: (List<Uri>) -> Unit): PhotoPickerHandle`; `class PhotoPickerHandle { fun launch() }`; `fun photoImportError(e: Throwable): String` (unreadable text for `SecurityException` / `FileNotFoundException`, else `home_import_failed`).
- Gallery: `PickVisualMedia` when `max == 1`, else `PickMultipleVisualMedia(max)`, `ImageOnly`.
- Other app: `ACTION_GET_CONTENT`, `image/*`, `CATEGORY_OPENABLE`, `EXTRA_ALLOW_MULTIPLE = max > 1`, `setPackage(GOOGLE_PHOTOS)` if `queryIntentActivities` resolves it, else `Intent.createChooser`. Result → `PhotoResultParser.parse(data.data, clipData items, max, contentResolver::getType)`; toasts for `tooMany` / `skipped`; `ActivityNotFoundException` → toast.
- Sheet: `ModalBottomSheet` titled "Chọn ảnh từ", two `ListItem` rows; dismiss without a choice → `onPicked(emptyList())`.
- Strings: `photo_source_title`, `photo_source_gallery`, `photo_source_google`, `photo_source_other`, `photo_source_too_many` (%1$d), `photo_source_skipped`, `photo_source_unreadable`, `photo_source_no_app`.
- [ ] Build `assembleDebug` → OK. Commit `feat(picker): add Gallery / Google Photos source sheet`.

### Task 3: Use the helper at every call site

**Files (modify):** `ui/home/HomeScreen.kt` (edit/beauty/tool → 1; collage 2–9; batch ≤ `BatchPlan.MAX_PHOTOS`; ID photo 1; meme 1–9; screenshots 2–9; slideshow `MIN..MAX_PHOTOS`), `ui/editor/tools/CutoutPanel.kt` (add picture, background photo), `MakeupPanel.kt` (copy makeup ref), `WatermarkDialog.kt` (logo), `LayersPanel.kt` (add image), `FilterPanel.kt` (colour-match ref), `ui/collage/CollageScreen.kt` + `CollageViewModel.replace` (replace photo).
- Keep limits, toasts and `pendingTool` reset (empty list = cancel). Home catches use `photoImportError(e)`. Layers add-image and collage replace catch failures and toast `photo_source_unreadable` instead of crashing. Watermark logo toast when `importLogo` returns null.
- [ ] `zsh scripts/gradle.sh testDebugUnitTest lintDebug assembleDebug` → BUILD SUCCESSFUL, no new warnings.
- [ ] README line in "Trang chủ". Commit `feat(picker): pick photos from Google Photos everywhere`.
