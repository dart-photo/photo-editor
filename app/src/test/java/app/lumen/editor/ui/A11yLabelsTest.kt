package app.lumen.editor.ui

import app.lumen.editor.R
import app.lumen.editor.ui.editor.A11yLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A11yLabelsTest {
    @Test fun plainValue() = assertEquals(R.string.core_a11y_slider, A11yLabels.sliderRes(25, ""))

    @Test fun degreeUnitIsSpokenAsDegrees() = assertEquals(R.string.core_a11y_slider_deg, A11yLabels.sliderRes(45, "°"))

    @Test fun negativeValueIsSpelledOut() = assertEquals(R.string.core_a11y_slider_neg, A11yLabels.sliderRes(-30, ""))

    @Test fun negativeDegrees() = assertEquals(R.string.core_a11y_slider_neg_deg, A11yLabels.sliderRes(-5, "°"))

    @Test fun otherUnitIsKept() {
        assertEquals(R.string.core_a11y_slider_unit, A11yLabels.sliderRes(12, "px"))
        assertEquals(R.string.core_a11y_slider_neg_unit, A11yLabels.sliderRes(-12, "px"))
    }

    @Test fun onlyOtherUnitsTakeTheUnitArgument() {
        assertTrue(A11yLabels.takesUnit("px"))
        assertFalse(A11yLabels.takesUnit(""))
        assertFalse(A11yLabels.takesUnit("°"))
    }
}
