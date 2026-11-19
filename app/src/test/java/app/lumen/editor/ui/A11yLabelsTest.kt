package app.lumen.editor.ui

import app.lumen.editor.ui.editor.A11yLabels
import org.junit.Assert.assertEquals
import org.junit.Test

class A11yLabelsTest {
    @Test fun plainValue() = assertEquals("Phơi sáng, 25", A11yLabels.slider("Phơi sáng", 25, ""))

    @Test fun degreeUnitIsSpokenAsDo() = assertEquals("Hướng, 45 độ", A11yLabels.slider("Hướng", 45, "°"))

    @Test fun negativeValueIsSpokenAsAm() = assertEquals("Tương phản, âm 30", A11yLabels.slider("Tương phản", -30, ""))

    @Test fun negativeDegrees() = assertEquals("Xoay, âm 5 độ", A11yLabels.slider("Xoay", -5, "°"))

    @Test fun otherUnitIsKept() = assertEquals("Cỡ, 12 px", A11yLabels.slider("Cỡ", 12, "px"))
}
