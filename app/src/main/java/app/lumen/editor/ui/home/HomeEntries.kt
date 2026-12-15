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

/** One Home tool chip; [id] is the stable key. */
data class HomeEntry(val id: String, @param:StringRes val labelRes: Int, val action: HomeAction)

/** A titled group of tool chips on Home, by what the person wants to do. */
data class HomeGroup(val id: String, @param:StringRes val titleRes: Int, val entries: List<HomeEntry>)

/** The docked "Open photo" button: one photo, straight into the editor with no tool chosen. */
val HOME_OPEN_PHOTO: HomeAction = HomeAction.EditorTool(null)

private fun editorTools(vararg tools: Pair<String, Int>): List<HomeEntry> =
    tools.map { (tool, label) -> HomeEntry(tool, label, HomeAction.EditorTool(tool)) }

/** Home's tool groups, top to bottom; editor ids match the editor's Tool enum names. */
val HOME_GROUPS: List<HomeGroup> = listOf(
    HomeGroup(
        "edit", R.string.home_group_edit,
        editorTools(
            "Crop" to R.string.home_tool_crop, "Adjust" to R.string.home_tool_adjust, "Filter" to R.string.home_tool_filter,
            "Color" to R.string.home_tool_color, "Curves" to R.string.home_tool_curves, "Local" to R.string.home_tool_local,
            "Sky" to R.string.skyr_tool,
        ),
    ),
    HomeGroup(
        "portrait", R.string.home_group_portrait,
        // Beauty opens the face retouch tool: the app's main portrait feature.
        listOf(HomeEntry("beauty", R.string.home_beauty, HomeAction.EditorTool("Face"))) +
            editorTools("Makeup" to R.string.home_tool_makeup, "Hair" to R.string.home_tool_hair, "Body" to R.string.home_tool_body),
    ),
    HomeGroup(
        "create", R.string.home_group_create,
        listOf(
            HomeEntry("layout", R.string.home_collage, HomeAction.Collage),
            HomeEntry("montage", R.string.mont_home, HomeAction.EditorTool(MONTAGE_TOOL)),
        ) + editorTools(
            "Cutout" to R.string.home_tool_cutout, "Remove" to R.string.home_tool_remove,
            "Layers" to R.string.home_tool_layers, "Paint" to R.string.home_tool_paint,
        ) + listOf(
            HomeEntry("meme", R.string.home_tool_meme, HomeAction.Meme),
            HomeEntry("screenshots", R.string.shot_home, HomeAction.Screenshots),
            HomeEntry("slideshow", R.string.slide_home, HomeAction.Slideshow),
        ),
    ),
    HomeGroup(
        "utility", R.string.home_group_utility,
        listOf(
            HomeEntry("camera", R.string.cam_home, HomeAction.Camera),
            HomeEntry("idphoto", R.string.id_home, HomeAction.IdPhoto),
            HomeEntry("batch", R.string.home_batch, HomeAction.Batch),
        ),
    ),
)

/** Every Home tool chip, in group order. */
val HOME_ENTRIES: List<HomeEntry> get() = HOME_GROUPS.flatMap { it.entries }

/** How many drafts the Home "recent" row shows; the rest are on the Drafts screen. */
const val RECENT_LIMIT = 8

/** Newest drafts first (ties by id so the row does not reshuffle), at most [limit]. */
fun recentDrafts(drafts: List<Draft>, limit: Int = RECENT_LIMIT): List<Draft> =
    drafts.sortedWith(compareByDescending<Draft> { it.updatedAt }.thenBy { it.id }).take(limit)

/** Photos for a Home meme: at most 9; a single photo fills both cells so Grid mode never has an empty slot. */
fun memeSources(paths: List<String>): List<String> = if (paths.size == 1) paths + paths else paths.take(9)
