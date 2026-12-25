package cv.toolkit.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfToolsTest {
    @Test
    fun readsPageRanges() {
        assertEquals(listOf(0..2, 6..6, 9..11), parsePageRanges("1-3, 7, 10-", 12))
        assertEquals(listOf(0..2), parsePageRanges("-3", 12))
        assertEquals(listOf(4..4, 0..0), parsePageRanges("5;1", 12))
        for (text in listOf("", "0", "13", "3-1", "1-2-3", "two")) assertNull(text, parsePageRanges(text, 12))
    }

    @Test
    fun namesPagesAndFiles() {
        assertEquals("1-3, 5", describePages(listOf(4, 0, 1, 2)))
        assertEquals("", describePages(emptyList()))
        assertEquals("Report_p03.pdf", pageFileName("Report", 2, 12))
        assertEquals("Report_p3.pdf", pageFileName("Report", 2, 9))
        val used = mutableSetOf<String>()
        assertEquals(listOf("a.pdf", "a (2).pdf", "a (3).pdf"), List(3) { uniqueName("a.pdf", used) })
    }

    @Test
    fun placesPicturesOnThePage() {
        val page = PageLayout(width = 100, height = 100, margin = 0, fit = ImageFit.FIT)
        assertEquals(Placement(0f, 25f, 100f, 50f), placeImage(200, 100, page))
        assertEquals(Placement(-50f, 0f, 200f, 100f), placeImage(200, 100, page.copy(fit = ImageFit.FILL)))
        assertEquals(Placement(25f, 25f, 50f, 50f), placeImage(50, 50, page.copy(fit = ImageFit.ORIGINAL)))
        assertEquals(Placement(10f, 30f, 80f, 40f), placeImage(200, 100, page.copy(margin = 10)))
    }

    @Test
    fun decodesPicturesNoLargerThanNeeded() {
        assertEquals(4, sampleSizeFor(4000, 3000, 1000))
        assertEquals(1, sampleSizeFor(800, 600, 1000))
        val sample = sampleSizeFor(12_000, 9000, 12_000)
        assertTrue(12_000L * 9000 / (sample * sample) <= 16_000_000)
    }

    @Test
    fun cropTurnsWithThePicture() {
        val crop = CropBox(0.25f, 0f, 1f, 0.5f)
        assertEquals(CropBox(0.5f, 0.25f, 1f, 1f), crop.turned())
        assertEquals(crop, crop.turned().turned().turned().turned())
    }

    @Test
    fun cropStaysOnThePicture() {
        val crop = CropBox(0.25f, 0.25f, 0.75f, 0.75f)
        assertEquals(CropBox(0.5f, 0.25f, 1f, 0.75f), crop.dragged(CropHandle.WHOLE, 3f, 0f))
        assertEquals(0f, crop.dragged(CropHandle.TOP_LEFT, -1f, 0f).left, 0f)
        val small = crop.dragged(CropHandle.BOTTOM_RIGHT, -1f, -1f)
        assertTrue(small.right > small.left && small.bottom > small.top)
    }

    @Test
    fun movesListEntries() {
        assertEquals(listOf(2, 3, 1), listOf(1, 2, 3).moved(0, 2))
        assertEquals(listOf(3, 1, 2), listOf(1, 2, 3).moved(2, 0))
        assertEquals(listOf(1, 2, 3), listOf(1, 2, 3).moved(0, 5))
    }

    @Test
    fun describesTheNewSize() {
        assertEquals("42% smaller", sizeChange(1000, 580))
        assertEquals("5% larger", sizeChange(1000, 1050))
        assertEquals("same size", sizeChange(1000, 1001))
    }
}
