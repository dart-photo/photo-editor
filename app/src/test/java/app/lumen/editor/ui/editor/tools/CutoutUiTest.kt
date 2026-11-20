package app.lumen.editor.ui.editor.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CutoutUiTest {
    @Test fun overlayBrushKeepsKnownIdsAndFallsBackToSolid() {
        assertEquals("eraser", cutoutStrokeBrush("eraser"))
        assertEquals("quick", cutoutStrokeBrush("quick"))
        assertEquals("solid", cutoutStrokeBrush("solid"))
        assertEquals("solid", cutoutStrokeBrush("whatever"))
    }

    @Test fun everyOutlineStyleHasALabelAndIdsAreUnique() {
        assertEquals(listOf("solid", "dashed", "glow", "double", "pencil", "dots"), OUTLINE_STYLES)
        assertEquals(OUTLINE_STYLES.size, OUTLINE_STYLES.map { outlineStyleLabel(it) }.toSet().size)
        assertEquals("Liền", outlineStyleLabel("solid"))
        assertEquals("Liền", outlineStyleLabel("unknown"))
    }

    @Test fun pickedPictureIsCappedToLongSide() {
        assertEquals(1000 to 500, pickedTargetSize(1000, 500, 2048))
        assertEquals(2048 to 1024, pickedTargetSize(4096, 2048, 2048))
        assertEquals(1024 to 2048, pickedTargetSize(2000, 4000, 2048))
        assertEquals(2048 to 1, pickedTargetSize(100000, 1, 2048))
    }

    @Test fun shadowSwatchesAreOpaqueAndDistinct() {
        assertEquals(5, SHADOW_SWATCHES.size)
        assertEquals(5, SHADOW_SWATCHES.toSet().size)
        assertTrue(SHADOW_SWATCHES.all { (it ushr 24) == 0xFFL })
    }

    @Test fun groupsAreInDisplayOrder() {
        assertEquals(listOf("Tách", "Biên", "Nền", "Viền", "Bóng"), CutoutGroup.entries.map { it.label })
    }
}
