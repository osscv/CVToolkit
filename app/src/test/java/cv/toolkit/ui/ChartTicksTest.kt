package cv.toolkit.ui

import cv.toolkit.ui.components.formatTicks
import cv.toolkit.ui.components.niceTicks
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartTicksTest {
    private fun labels(min: Float, max: Float) = formatTicks(niceTicks(min, max))

    @Test
    fun labelsAreNeverRepeated() {
        listOf(3.18f to 3.2f, 0f to 5f, 10_200f to 10_260f, 0f to 34_000_000f, -2.5f to 4f, 0.0002f to 0.0004f, 99.5f to 101f, 0f to 0f).forEach { (min, max) ->
            val labels = labels(min, max)
            assertEquals("$min..$max gives $labels", labels.size, labels.distinct().size)
        }
    }

    @Test
    fun useOneUnitAndOnlyTheDecimalsNeeded() {
        assertEquals(listOf("0", "10M", "20M", "30M", "40M"), labels(0f, 34_000_000f))
        assertEquals(listOf("3.180", "3.185", "3.190", "3.195", "3.200"), labels(3.18f, 3.2f))
        assertEquals(listOf("0", "2", "4", "6"), labels(0f, 5f))
    }
}
