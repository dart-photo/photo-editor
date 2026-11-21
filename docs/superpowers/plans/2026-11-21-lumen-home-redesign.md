# Lumen Home Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the Home screen with a compact layout: top bar, three hero cards, a scrolling row of round tool icons, and a recent-drafts row with a "See all" drafts screen.

**Architecture:** Non-UI decisions (which tool row entries exist, in which order, and what each one does; which drafts count as "recent") move to `ui/home/HomeEntries.kt` as pure Kotlin, unit-tested. `HomeScreen.kt` renders them and keeps the photo pickers. The full drafts grid (multi-select, duplicate/delete, storage line, clean-up, damaged warning) moves to `ui/home/DraftsScreen.kt`, reached through a new `Screen.Drafts` in `MainActivity`.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, material-icons-extended, JUnit 4.

**Spec:** the coordinator's brief "Target design (decided)" (hero cards, tool row, recent drafts, top bar), quoted in this session.

## Global Constraints

- Offline, free: no new permission or library; icons from material-icons-extended only.
- Strings: Vietnamese `res/values/strings_home.xml`, English `res/values-en/strings_home.xml`; identifiers/comments English; one-line "why" comments.
- minSdk 29; unique Compose keys in lazy lists; no new Kotlin warnings.
- Clean-room: Lumen theme roles only (primary / secondary / tertiary containers), no third-party artwork, colours or wording.
- 16 dp gutters, 16–20 dp corners, ≥ 48 dp touch targets, TalkBack labels on icon-only controls.
- Do not touch `spec/STATUS.md`; update README "Trang chủ" only.

## Review Focus

- Font scale 1.3 on a 360 dp phone: hero titles/subtitles wrap to 2 lines, never clip (cards use `heightIn(min)`, not fixed height).
- A picker cancelled after tapping a tool must not leave `pendingTool` set (keep existing reset).
- Deleting/duplicating on the Drafts screen, then going back: Home's recent row reloads (Home re-enters composition → `LaunchedEffect` reloads).
- Zero drafts but a damaged `.json.bad`: the warning must still be reachable (shown on Home under the recent row too).
- Tool ids must stay the editor's `Tool` enum names; a typo silently opens Adjust. Pinned by `HomeEntriesTest.editorToolIdsAreKnown`.

---

### Task 1: Home entries model (TDD)

**Files:** Create `app/src/main/java/app/lumen/editor/ui/home/HomeEntries.kt`; Test `app/src/test/java/app/lumen/editor/ui/home/HomeEntriesTest.kt`.

**Produces:**
- `sealed interface HomeAction { data class EditorTool(val tool: String?); data object Collage; data object Batch; data object IdPhoto }`
- `data class HomeEntry(val id: String, @StringRes val labelRes: Int, val action: HomeAction)`
- `val HOME_HEROES: List<HomeEntry>` = edit (EditorTool(null)), beauty (EditorTool("Face")), layout (Collage).
- `val HOME_TOOL_ROW: List<HomeEntry>` in order: montage(EditorTool(MONTAGE_TOOL)), idphoto, batch, Makeup, Hair, Body, Crop, Adjust, Filter, Color, Local, Layers, Paint, Curves, Remove, Cutout, meme(Collage).
- `fun recentDrafts(drafts: List<Draft>, limit: Int = RECENT_LIMIT): List<Draft>` — newest `updatedAt` first, ties by id, at most `limit`; `RECENT_LIMIT = 8`.

Tests: order of ids; unique ids; editor tool ids ⊂ known editor tool names; montage → MONTAGE_TOOL; idphoto/batch/meme actions; heroes; recentDrafts sorts, limits, empty list.

- [ ] Write tests, run `testDebugUnitTest --tests '*HomeEntriesTest*'` → FAIL (unresolved).
- [ ] Implement, re-run → PASS. Commit `feat(home): tool row and recent drafts model`.

### Task 2: Drafts screen + navigation

**Files:** Create `ui/home/DraftsScreen.kt` (`fun DraftsScreen(store: DraftStore, onOpenEditor: (String, String?) -> Unit, onOpenCollage: (String) -> Unit, onClose: () -> Unit)`), shared `DraftThumb` composable in `ui/home/DraftThumb.kt`; modify `MainActivity.kt` (`Screen.Drafts`, saver "drafts", BackHandler → Home).
Moves the grid, multi-select, duplicate/delete dialog, storage line, "Dọn bộ nhớ", damaged warning from HomeScreen unchanged.

### Task 3: New Home layout

**Files:** Rewrite `ui/home/HomeScreen.kt`; strings VI/EN; Settings › About gets the tagline line.
Top bar (logo, gradient wordmark, Settings `IconButton` with content description) → hero row (3 × `weight(1f)` cards, vertical gradient container→surface, 20 dp corners, icon + title + subtitle) → "Công cụ" + `LazyRow` of 56 dp circles in `secondaryContainer` with labels (item width 72 dp, key = id) → "Nháp gần đây" + "Xem tất cả" + `LazyRow` of 96 dp rounded thumbnails (key = id) or one empty line → damaged warning. Whole column scrolls vertically.

- [ ] Gate `zsh scripts/gradle.sh testDebugUnitTest lintDebug assembleDebug` green; commit `feat(home): compact home with hero cards, tool row, recent drafts`.

### Task 4: README

- [ ] Rewrite the "Trang chủ" bullets; commit `docs: home redesign in README`.
