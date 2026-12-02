package app.lumen.editor.ui.home

import app.lumen.editor.R
import app.lumen.editor.data.Draft
import app.lumen.editor.data.DraftKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeEntriesTest {
    // Names of the editor's private Tool enum that Home may open (EditorScreen.kt).
    private val editorTools = setOf(
        "Face", "Makeup", "Hair", "Body", "Crop", "Adjust", "Filter", "Color", "Local",
        "Layers", "Paint", "Curves", "Remove", "Cutout", "Sky",
    )

    @Test fun toolRowOrder() = assertEquals(
        listOf(
            "camera", "montage", "Sky", "idphoto", "batch", "Makeup", "Hair", "Body", "Crop", "Adjust", "Filter",
            "Color", "Local", "Layers", "Paint", "Curves", "Remove", "Cutout", "meme", "screenshots", "slideshow",
        ),
        HOME_TOOL_ROW.map { it.id },
    )

    @Test fun idsAreUnique() {
        val ids = (HOME_TOOL_ROW + HOME_HEROES).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun editorToolIdsAreKnown() {
        val tools = HOME_TOOL_ROW.mapNotNull { (it.action as? HomeAction.EditorTool)?.tool }.filter { it != MONTAGE_TOOL }
        assertTrue(tools.isNotEmpty())
        tools.forEach { assertTrue("unknown editor tool $it", it in editorTools) }
    }

    @Test fun plainToolsOpenThemselves() {
        HOME_TOOL_ROW.filter { it.id in editorTools }.forEach { assertEquals(HomeAction.EditorTool(it.id), it.action) }
    }

    @Test fun screenEntries() {
        val byId = HOME_TOOL_ROW.associateBy { it.id }
        assertEquals(HomeAction.EditorTool(MONTAGE_TOOL), byId.getValue("montage").action)
        assertEquals(HomeAction.IdPhoto, byId.getValue("idphoto").action)
        assertEquals(HomeAction.Batch, byId.getValue("batch").action)
        assertEquals(HomeAction.Meme, byId.getValue("meme").action)
        assertEquals(HomeAction.Screenshots, byId.getValue("screenshots").action)
        assertEquals(HomeAction.Slideshow, byId.getValue("slideshow").action)
        assertEquals(HomeAction.Camera, byId.getValue("camera").action)
        assertEquals(R.string.cam_home, byId.getValue("camera").labelRes)
        assertEquals(R.string.id_home, byId.getValue("idphoto").labelRes)
        assertEquals(R.string.mont_home, byId.getValue("montage").labelRes)
    }

    @Test fun heroes() {
        assertEquals(listOf("edit", "beauty", "layout"), HOME_HEROES.map { it.id })
        assertEquals(
            listOf(HomeAction.EditorTool(null), HomeAction.EditorTool("Face"), HomeAction.Collage),
            HOME_HEROES.map { it.action },
        )
    }

    private fun draft(id: String, at: Long) = Draft(id = id, kind = DraftKind.Edit, sources = emptyList(), updatedAt = at)

    @Test fun recentDraftsNewestFirstAndLimited() {
        val drafts = (1..12).map { draft("d$it", it.toLong()) }.shuffled()
        val recent = recentDrafts(drafts)
        assertEquals(RECENT_LIMIT, recent.size)
        assertEquals((12 downTo 5).map { "d$it" }, recent.map { it.id })
    }

    @Test fun recentDraftsTiesAreStable() =
        assertEquals(listOf("a", "b"), recentDrafts(listOf(draft("b", 5), draft("a", 5))).map { it.id })

    @Test fun recentDraftsEmpty() = assertEquals(emptyList<Draft>(), recentDrafts(emptyList()))

    @Test fun recentDraftsCustomLimit() = assertEquals(listOf("y"), recentDrafts(listOf(draft("x", 1), draft("y", 2)), limit = 1).map { it.id })

    @Test fun memeWithOnePhotoFillsBothGridCells() = assertEquals(listOf("a", "a"), memeSources(listOf("a")))

    @Test fun memeKeepsSeveralPhotos() = assertEquals(listOf("a", "b", "c"), memeSources(listOf("a", "b", "c")))

    @Test fun memeTakesAtMostNine() = assertEquals(9, memeSources((1..12).map { "p$it" }).size)
}
