package cv.toolkit.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ImageMathTest {
    @Test
    fun `sizes keep their shape`() {
        assertEquals(PixelSize(1440, 1080), PixelSize(4000, 3000).fitLongest(1440))
        assertEquals(PixelSize(1080, 1440), PixelSize(3000, 4000).fitLongest(1440))
        assertEquals(PixelSize(300, 200), PixelSize(300, 200).fitLongest(1440))
        assertEquals(PixelSize(1, 100), PixelSize(1, 5000).fitLongest(100))
        assertEquals(PixelSize(100, 50), PixelSize(400, 200).fitInside(PixelSize(100, 100)))
        assertEquals(PixelSize(50, 100), PixelSize(200, 400).fitInside(PixelSize(100, 100)))
    }

    @Test
    fun `large pictures are decoded at a power of two`() {
        assertEquals(1, sampleSizeFor(PixelSize(1000, 1000), 1_000_000))
        assertEquals(2, sampleSizeFor(PixelSize(1001, 1000), 1_000_000))
        assertEquals(4, sampleSizeFor(PixelSize(12_000, 9_000), 12_000_000))
    }

    @Test
    fun `typed output sizes are checked`() {
        assertEquals(PixelSize(800, 600), parseOutputSize("800", "600"))
        listOf("" to "600", "0" to "600", "16385" to "10", "16384" to "16384").forEach { (width, height) ->
            assertNull(parseOutputSize(width, height))
            assertNotNull(outputSizeProblem(width, height))
        }
    }

    @Test
    fun `file sizes read naturally`() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1 KB", formatBytes(1024))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("1 MB", formatBytes(1_048_575))
        assertEquals("2.4 GB", formatBytes(2_576_980_378))
        assertEquals("62% smaller", describeSizeChange(1000, 380))
        assertEquals("8% larger", describeSizeChange(1000, 1080))
        assertEquals("Same size", describeSizeChange(1000, 1001))
    }

    @Test
    fun `saved files get a safe name and the right ending`() {
        assertEquals("IMG_1_cropped.jpg", outputName("IMG_1.HEIC", "cropped", "jpg"))
        assertEquals("a_b_c.png", outputName("a/b:c", "", "png"))
        assertEquals("image_meme.png", outputName(".png", "meme", "png"))
        assertEquals("my.photo_small.webp", outputName("my.photo.webp", "small", "webp"))
    }

    @Test
    fun `cropping to a shape takes the middle`() {
        assertEquals(PixelRect(100, 0, 300, 200), centerCrop(PixelSize(400, 200), PixelSize(50, 50)))
        assertEquals(PixelRect(0, 75, 200, 325), centerCrop(PixelSize(200, 400), PixelSize(400, 500)))
    }

    @Test
    fun `quarter turns swap the sides exactly`() {
        val size = PixelSize(4032, 3024)
        assertEquals(size, rotatedBounds(size, 0f))
        assertEquals(PixelSize(3024, 4032), rotatedBounds(size, 90f))
        assertEquals(size, rotatedBounds(size, -180f))
        assertEquals(PixelSize(3024, 4032), rotatedBounds(size, -90f))
        assertEquals(PixelSize(142, 142), rotatedBounds(PixelSize(100, 100), 45f))
        assertEquals(PixelSize(3024, 4032), insideRotated(size, 270f))
    }

    @Test
    fun `the cut without empty corners lies inside the turned picture`() {
        listOf(PixelSize(400, 300), PixelSize(300, 400), PixelSize(1000, 100)).forEach { size ->
            (-179..179 step 7).forEach { degrees ->
                val inner = insideRotated(size, degrees.toFloat())
                val back = rotatedCorner(inner, -degrees)
                assertTrue("$size at $degrees: $inner", back.first <= size.width / 2.0 + 0.01)
                assertTrue("$size at $degrees: $inner", back.second <= size.height / 2.0 + 0.01)
            }
        }
    }

    /** Furthest a corner of [size] gets from the middle once it is turned. */
    private fun rotatedCorner(size: PixelSize, degrees: Int): Pair<Double, Double> {
        val sine = abs(Math.sin(Math.toRadians(degrees.toDouble())))
        val cosine = abs(Math.cos(Math.toRadians(degrees.toDouble())))
        return (size.width * cosine + size.height * sine) / 2 to (size.width * sine + size.height * cosine) / 2
    }

    @Test
    fun `angles stay within half a turn`() {
        assertEquals(-90f, normalizeAngle(270f))
        assertEquals(180f, normalizeAngle(-180f))
        assertEquals(10f, normalizeAngle(370f))
        assertEquals(0f, normalizeAngle(-360f))
    }

    private val box = CropBox(0.2f, 0.2f, 0.8f, 0.8f)

    @Test
    fun `touching a corner, an edge or the middle grips the right edges`() {
        assertEquals(CropGrip(left = true, top = true, right = false, bottom = false), box.gripAt(0.21f, 0.18f, 0.05f, 0.05f))
        assertEquals(CropGrip(left = false, top = false, right = true, bottom = false), box.gripAt(0.8f, 0.5f, 0.05f, 0.05f))
        assertEquals(true, box.gripAt(0.5f, 0.5f, 0.05f, 0.05f)?.movesBox)
        assertNull(box.gripAt(0.05f, 0.5f, 0.05f, 0.05f))
    }

    @Test
    fun `the crop box never leaves the picture`() {
        assertBox(0.4f, 0f, 1f, 0.6f, box.movedBy(0.9f, -0.9f))
        val corner = CropGrip(left = false, top = false, right = true, bottom = true)
        assertBox(0.2f, 0.2f, 1f, 1f, box.resizedBy(corner, 5f, 5f, aspect = null))
        assertBox(0.2f, 0.2f, 0.25f, 0.25f, box.resizedBy(corner, -5f, -5f, aspect = null))
    }

    @Test
    fun `a fixed shape is kept while a corner is dragged`() {
        val corner = CropGrip(left = false, top = false, right = true, bottom = true)
        val wide = startingCrop(2f)
        val dragged = wide.resizedBy(corner, -0.2f, 0f, aspect = 2f)
        assertEquals(2f, dragged.width / dragged.height, 0.001f)
        assertEquals(wide.left, dragged.left, 0.0001f)
        assertEquals(wide.width - 0.2f, dragged.width, 0.0001f)
        val stretched = wide.resizedBy(corner, 3f, 3f, aspect = 2f)
        assertTrue(stretched.right <= 1.0001f && stretched.bottom <= 1.0001f)
    }

    @Test
    fun `a crop always has at least one pixel`() {
        val sliver = CropBox(0.9999f, 0.9999f, 1f, 1f).toPixels(PixelSize(10, 10))
        assertEquals(PixelRect(9, 9, 10, 10), sliver)
        assertEquals(PixelRect(0, 0, 640, 480), CropBox(0f, 0f, 1f, 1f).toPixels(PixelSize(640, 480)))
    }

    private fun assertBox(left: Float, top: Float, right: Float, bottom: Float, actual: CropBox) {
        assertEquals(left, actual.left, 0.0001f)
        assertEquals(top, actual.top, 0.0001f)
        assertEquals(right, actual.right, 0.0001f)
        assertEquals(bottom, actual.bottom, 0.0001f)
    }
}
