# Lumen meme layouts Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** the collage screen ("Bố cục") gets a fourth mode, **Meme**, with 7 generic meme templates that mix photo cells and editable caption boxes. Captions auto-fit, can be resized, recoloured and outlined, are saved in the collage draft and exported at the collage export size.

**Architecture:**
- `CollageMode.Meme` + two new `CollageState` fields with defaults (`memeTemplate`, `memeCaptions`), so old drafts load unchanged.
- Pure geometry in `SRC/collage/MemeLayout.kt`: `MemeLayouts.compute(id, aspect)` returns photo cells, caption boxes (with default style) and decoration shapes, all in canvas fractions. Pure text fitting in `SRC/collage/MemeText.kt` with the text measure injected.
- `CollageRenderer` draws Meme mode from that geometry with `Paint` (system bold typeface, stroke-then-fill outline). Preview and export call the same `draw`, so they match; every size is a fraction of the canvas.
- Photo cell `i` shows image slot `i % photoCount`, so any number of picked photos works with any template.

**Tech Stack:** Kotlin, Jetpack Compose, kotlinx.serialization, JUnit 4.

**Repo:** `/Users/tonyh/Documents/_project/Tool/pic-edit/lumen` (worktree branch `feat/meme-layouts`).
- `SRC/` = `app/src/main/java/app/lumen/editor/`
- `TEST/` = `app/src/test/java/app/lumen/editor/`

## Global Constraints
- **Clean-room / originality:** generic layouts only; no meme images, character or celebrity names; system bold typeface, no external font.
- **Offline, free:** no new permission, library or model.
- **Draft compatibility:** new `@Serializable` fields have defaults; a legacy collage JSON must decode.
- **UI strings:** Vietnamese `res/values/strings_meme.xml`, English `res/values-en/strings_meme.xml`.
- **Code style:** identifiers and comments in English; one-line "why" comments. minSdk 29, unique Compose keys, no new warnings.
- **Build and test:** sandbox off, `zsh scripts/gradle.sh testDebugUnitTest lintDebug assembleDebug`.
- **Commits:** `git -c user.name=lumen -c user.email=lumen@localhost commit`, Conventional Commits, trailer `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`. Never push or merge.

## Review Focus
1. **Old drafts still open.** Test: Task 1 `legacyCollageWithoutMemeFieldsDecodes`.
2. **Long Vietnamese captions never overflow their box.** Test: Task 2 `fitShrinksUntilTextFitsBox`, `longWordIsBrokenToFitWidth`.
3. **Preview == export.** All geometry is in canvas fractions and font sizes are fitted per canvas size. Test: Task 2 `fitScalesWithBox`; Task 3 `posterBorderIsEvenInPixels`.
4. **Fewer photos than cells.** Test: Task 3 `cellsWrapOverPhotos`.
5. **Compare layout turns with the canvas.** Test: Task 3 `compareIsSideBySideWhenLandscapeAndStackedWhenPortrait`.

---

### Task 1: Model fields
**Files:** Modify `SRC/model/Collage.kt`; Test `TEST/model/CollageCompatTest.kt`.
- `enum CollageMode { …, Meme }`.
- `@Serializable data class MemeCaption(text: String = "", scale: Float = 1f, color: Long? = null, outline: Boolean? = null)` (null = the template's default).
- `CollageState.memeTemplate: String = "meme_classic"`, `memeCaptions: List<MemeCaption> = emptyList()`.
- [ ] Write `legacyCollageWithoutMemeFieldsDecodes`, `memeFieldsRoundTrip`; run, watch fail (compile error), implement, pass, commit `feat(collage): meme fields in collage state`.

### Task 2: Caption fitting (pure)
**Files:** Create `SRC/collage/MemeText.kt`; Test `TEST/collage/MemeTextTest.kt`.
- `MemeText.wrap(text, maxWidth, measure: (String) -> Float): List<String>` — greedy words, honours `\n`, breaks a word wider than the box by characters.
- `MemeText.fit(text, boxW, boxH, maxSize, minSize, lineHeight, measure: (String, Float) -> Float): Fit(size, lines)` — largest size ≤ `maxSize` whose wrapped lines fit both sides (binary search).
- Tests use a fake measure (`width = chars × size × 0.6`).
- [ ] Tests: `wrapBreaksAtSpaces`, `wrapKeepsNewlines`, `longWordIsBrokenToFitWidth`, `fitUsesMaxSizeWhenTextIsShort`, `fitShrinksUntilTextFitsBox`, `fitScalesWithBox`, `emptyTextHasNoLines`. Fail, implement, pass, commit `feat(collage): meme caption fitting`.

### Task 3: Template geometry (pure)
**Files:** Create `SRC/collage/MemeLayout.kt`; Test `TEST/collage/MemeLayoutTest.kt`.
- `MemeLayouts.IDS` (7 ids), `compute(id, aspect): MemeLayout(background, photos: List<Rect>, boxes: List<MemeBox>, shapes: List<MemeShape>)`; unknown id → classic.
- `MemeBox(rect, style: MemeStyle(color, outline, uppercase, bold, align, maxSize, fill))`; `MemeShape(rect, fill, stroke, strokeWidth, corner)`.
- `slotFor(cell, photoCount)`, `captionsFor(id, existing, defaults)`, `resolve(caption, style)`.
- [ ] Tests: `sevenTemplates`, `allRectsInsideCanvas`, `cellAndCaptionCounts`, `classicCaptionsSitOnThePhoto`, `bandCaptionSitsAbovePhoto`, `posterBorderIsEvenInPixels`, `choiceRowsPairPhotoWithCaption`, `compareIsSideBySideWhenLandscapeAndStackedWhenPortrait`, `fourCellsDoNotOverlapAndEachHasItsCaption`, `buttonsSitInBandAbovePhoto`, `cellsWrapOverPhotos`, `captionsArePaddedWithDefaults`, `overridesWinOverStyle`, `displayTextFollowsUppercaseStyle`, `hitTestPrefersCaptionsOverPhotos`, `unknownIdFallsBackToClassic`. Fail, implement, pass, commit `feat(collage): meme template geometry`.

### Task 4: Renderer, view model, UI, strings
**Files:** Modify `SRC/collage/CollageRenderer.kt`, `SRC/ui/collage/CollageViewModel.kt`, `SRC/ui/collage/CollageScreen.kt`; Create `res/values/strings_meme.xml`, `res/values-en/strings_meme.xml`.
- Renderer: `drawMeme` (background, shapes, photos cover-fit with pan, captions stroked then filled), `memeCells`, `memeBoxes`; `slotRects` handles Meme for export decode sizes.
- VM: `setMemeTemplate(id)` fills captions with localised defaults; `updateCaption(i, transform)`; `setMode(Meme)` fills captions on first visit; export branch for Meme; `transformSlot` allows Meme pan.
- UI: "Meme" chip; template thumbnails; canvas taps a caption → edit dialog (text, size slider, colours, outline switch), taps/drags a photo → select/pan, long-press → swap; Border tab hidden in Meme mode.
- [ ] Build `assembleDebug`, commit `feat(collage): meme mode with 7 templates`.

### Task 5: README + full gate
- [ ] One line under "Bố cục" in `README.md`; run the full gate; commit `docs: meme layouts in README`.
