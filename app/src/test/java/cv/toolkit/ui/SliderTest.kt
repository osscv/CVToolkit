package cv.toolkit.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import cv.toolkit.ui.components.AppSlider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SliderTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `dragging, setting and resetting move the value`() {
        var value by mutableFloatStateOf(0f)
        var finished = 0
        rule.setContent {
            AppSlider("Brightness", value, { value = it }, "$value", valueRange = -1f..1f, onValueChangeFinished = { finished++ })
        }
        val slider = rule.onNodeWithContentDescription("Brightness")
        slider.performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertTrue("dragged to $value", value > 0.5f)
        assertEquals(1, finished)

        rule.runOnIdle { value = 0f }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(-0.25f) }
        rule.runOnIdle { assertEquals(-0.25f, value, 0.001f) }
    }
}
