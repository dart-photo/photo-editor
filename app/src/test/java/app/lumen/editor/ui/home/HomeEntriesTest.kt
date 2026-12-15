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

    @Test fun groupsInOrder() = assertEquals(listOf("edit", "portrait", "create", "utility"), HOME_GROUPS.map { it.id })

    @Test fun groupContents() = assertEquals(
        mapOf(
            "edit" to listOf("Crop", "Adjust", "Filter", "Color", "Curves", "Local", "Sky"),
            "portrait" to listOf("beauty", "Makeup", "Hair", "Body"),
            "create" to listOf("layout", "montage", "Cutout", "Remove", "Layers", "Paint", "meme", "screenshots", "slideshow"),
            "utility" to listOf("camera", "idphoto", "batch"),
        ),
        HOME_GROUPS.associate { g -> g.id to g.entries.map { it.id } },
    )

    @Test fun idsAreUnique() {
        val ids = HOME_ENTRIES.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun editorToolIdsAreKnown() {
        val tools = HOME_ENTRIES.mapNotNull { (it.action as? HomeAction.EditorTool)?.tool }.filter { it != MONTAGE_TOOL }
        assertTrue(tools.isNotEmpty())
        tools.forEach { assertTrue("unknown editor tool $it", it in editorTools) }
    }

    @Test fun plainToolsOpenThemselves() {
        HOME_ENTRIES.filter { it.id in editorTools }.forEach { assertEquals(HomeAction.EditorTool(it.id), it.action) }
    }

    @Test fun screenEntries() {
        val byId = HOME_ENTRIES.associateBy { it.id }
        assertEquals(HomeAction.EditorTool("Face"), byId.getValue("beauty").action)
        assertEquals(HomeAction.Collage, byId.getValue("layout").action)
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

    @Test fun openPhotoStartsTheEditorWithNoTool() = assertEquals(HomeAction.EditorTool(null), HOME_OPEN_PHOTO)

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
