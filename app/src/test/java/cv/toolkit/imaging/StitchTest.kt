package cv.toolkit.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StitchTest {
    @Test
    fun `parts follow each other without gaps`() {
        val plan = planStitch(
            listOf(StitchPart(PixelSize(1080, 2400)), StitchPart(PixelSize(1080, 2400), cutTop = 500, cutBottom = 100)),
            maxPixels = 100_000_000,
            maxHeight = 60_000,
        )
        assertEquals(PixelSize(1080, 4200), plan.size)
        assertEquals(listOf(StitchSlot(0, 2400), StitchSlot(2400, 1800)), plan.slots)
        assertFalse(plan.reduced)
    }

    @Test
    fun `narrow parts are widened to match`() {
        val plan = planStitch(listOf(StitchPart(PixelSize(1000, 1000)), StitchPart(PixelSize(500, 1000))), 100_000_000, 60_000)
        assertEquals(PixelSize(1000, 3000), plan.size)
    }

    @Test
    fun `a stitch that is too large shrinks as a whole`() {
        val parts = List(30) { StitchPart(PixelSize(1440, 3200)) }
        val byMemory = planStitch(parts, maxPixels = 20_000_000, maxHeight = 60_000)
        assertTrue(byMemory.reduced)
        assertTrue(byMemory.size.pixels <= 20_100_000)
        val byHeight = planStitch(parts, maxPixels = Long.MAX_VALUE / 4, maxHeight = 60_000)
        assertTrue(byHeight.size.height <= 60_000)
        byHeight.slots.zipWithNext().forEach { (upper, lower) -> assertEquals(upper.top + upper.height, lower.top) }
        assertEquals(byHeight.size.height, byHeight.slots.last().let { it.top + it.height })
    }

    @Test
    fun `a part that is cut away completely takes no room`() {
        val plan = planStitch(
            listOf(StitchPart(PixelSize(100, 100)), StitchPart(PixelSize(100, 100), cutTop = 80, cutBottom = 80)),
            1_000_000,
            10_000,
        )
        assertEquals(PixelSize(100, 100), plan.size)
    }

    // A long page seen through a window of 1,000 rows with a title bar above and buttons below.
    private val columns = 24
    private val rows = 1000
    private val titleBar = 80
    private val buttons = 60
    private val page = noise(5000, seed = 1)
    private val bars = noise(titleBar + buttons, seed = 2)

    private fun noise(rows: Int, seed: Int) = Random(seed).nextBytes(rows * columns)

    private fun screenAt(scroll: Int): RowProfile {
        val shown = rows - titleBar - buttons
        return RowProfile(
            rows,
            columns,
            bars.copyOfRange(0, titleBar * columns) +
                page.copyOfRange(scroll * columns, (scroll + shown) * columns) +
                bars.copyOfRange(titleBar * columns, bars.size),
        )
    }

    @Test
    fun `repeated rows and fixed bars are kept once`() {
        val overlap = findOverlap(screenAt(0), screenAt(600))
        // 860 rows of page are visible, so 260 of them show in both.
        assertEquals(StitchOverlap(cutUpperBottom = buttons, cutLowerTop = titleBar + 260), overlap)
    }

    @Test
    fun `screens without anything in common are left whole`() {
        assertNull(findOverlap(RowProfile(rows, columns, noise(rows, 3)), RowProfile(rows, columns, noise(rows, 4))))
    }

    @Test
    fun `blank space is not taken for a repeat`() {
        val blank = RowProfile(rows, columns, ByteArray(rows * columns) { -1 })
        assertNull(findOverlap(blank, blank))
    }

    @Test
    fun `screenshots of different sizes are not compared`() {
        assertNull(findOverlap(screenAt(0), RowProfile(900, columns, noise(900, 5))))
    }
}
