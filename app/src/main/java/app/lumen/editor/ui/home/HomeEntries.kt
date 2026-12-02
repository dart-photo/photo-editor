package app.lumen.editor.ui.home

import androidx.annotation.StringRes
import app.lumen.editor.R
import app.lumen.editor.data.Draft

/** What tapping a Home entry does; HomeScreen maps each to a photo picker and a screen. */
sealed interface HomeAction {
    /** Pick one photo, then open the editor on [tool] (an editor Tool enum name, MONTAGE_TOOL, or null for the default). */
    data class EditorTool(val tool: String?) : HomeAction

    /** Pick 2–9 photos, then open the collage screen. */
    data object Collage : HomeAction

    /** Pick up to BatchPlan.MAX_PHOTOS photos, then open batch edit. */
    data object Batch : HomeAction

    /** Pick one portrait, then open the ID photo screen. */
    data object IdPhoto : HomeAction

    /** Pick 1–9 photos, then open the collage screen already in Meme mode. */
    data object Meme : HomeAction

    /** Pick 2–9 screenshots, then open the collage in vertical stitch with trimming on (13 E2). */
    data object Screenshots : HomeAction

    /** Pick 2–20 photos, then open the slideshow screen (MP4 / GIF, 13 E4). */
    data object Slideshow : HomeAction

    /** Open the camera (live filter and beauty, 10 §10.3); a capture opens in the editor. No picker. */
    data object Camera : HomeAction
}

/** One Home hero card or tool-row icon; [id] is the stable lazy-list key. */
data class HomeEntry(val id: String, @param:StringRes val labelRes: Int, val action: HomeAction)

/** The three large cards at the top of Home. */
val HOME_HEROES: List<HomeEntry> = listOf(
    HomeEntry("edit", R.string.home_edit_photo, HomeAction.EditorTool(null)),
    // Beauty opens the face retouch tool: the app's main portrait feature.
    HomeEntry("beauty", R.string.home_beauty, HomeAction.EditorTool("Face")),
    HomeEntry("layout", R.string.home_collage, HomeAction.Collage),
)

/** The scrolling row of round tool icons; editor ids match the editor's Tool enum names. */
val HOME_TOOL_ROW: List<HomeEntry> = listOf(
    HomeEntry("camera", R.string.cam_home, HomeAction.Camera),
    HomeEntry("montage", R.string.mont_home, HomeAction.EditorTool(MONTAGE_TOOL)),
    HomeEntry("Sky", R.string.skyr_tool, HomeAction.EditorTool("Sky")),
    HomeEntry("idphoto", R.string.id_home, HomeAction.IdPhoto),
    HomeEntry("batch", R.string.home_batch, HomeAction.Batch),
) + listOf(
    "Makeup" to R.string.home_tool_makeup, "Hair" to R.string.home_tool_hair, "Body" to R.string.home_tool_body,
    "Crop" to R.string.home_tool_crop, "Adjust" to R.string.home_tool_adjust, "Filter" to R.string.home_tool_filter,
    "Color" to R.string.home_tool_color, "Local" to R.string.home_tool_local, "Layers" to R.string.home_tool_layers,
    "Paint" to R.string.home_tool_paint, "Curves" to R.string.home_tool_curves, "Remove" to R.string.home_tool_remove,
    "Cutout" to R.string.home_tool_cutout,
).map { (tool, label) -> HomeEntry(tool, label, HomeAction.EditorTool(tool)) } + listOf(
    HomeEntry("meme", R.string.home_tool_meme, HomeAction.Meme),
    HomeEntry("screenshots", R.string.shot_home, HomeAction.Screenshots),
    HomeEntry("slideshow", R.string.slide_home, HomeAction.Slideshow),
)

/** How many drafts the Home "recent" row shows; the rest are on the Drafts screen. */
const val RECENT_LIMIT = 8

/** Newest drafts first (ties by id so the row does not reshuffle), at most [limit]. */
fun recentDrafts(drafts: List<Draft>, limit: Int = RECENT_LIMIT): List<Draft> =
    drafts.sortedWith(compareByDescending<Draft> { it.updatedAt }.thenBy { it.id }).take(limit)

/** Photos for a Home meme: at most 9; a single photo fills both cells so Grid mode never has an empty slot. */
fun memeSources(paths: List<String>): List<String> = if (paths.size == 1) paths + paths else paths.take(9)
