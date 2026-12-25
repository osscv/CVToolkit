package cv.toolkit.imaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** EXIF wording, filters and the BMP header. */
class PictureTextTest {
    @Test
    fun `camera settings read like they do on a camera`() {
        assertEquals("1/60 s", exposureText("0.0166"))
        assertEquals("1/4000 s", exposureText("1/4000"))
        assertEquals("2.5 s", exposureText("2.5"))
        assertEquals("f/1.8", apertureText("18/10"))
        assertEquals("f/8", apertureText("8.0"))
        assertEquals("4.3 mm", focalLengthText("4300/1000"))
        assertEquals("72 dpi", resolutionText("72/1", 2))
        assertEquals("28 dots per cm", resolutionText("28", 3))
        assertEquals("12.5 m below sea level", altitudeText("125/10", 1))
        assertEquals("Fired, auto, red-eye reduction", flashText("89"))
        assertEquals("Did not fire", flashText("16"))
        assertEquals("No flash on this camera", flashText("32"))
    }

    @Test
    fun `missing or damaged values are left out`() {
        listOf(null, "", "0", "1/0", "abc").forEach { assertNull(it, exposureText(it)) }
        listOf(null, "", "0000:00:00 00:00:00", "    :  :     :  :  ", "2026:13:01 10:00:00").forEach { assertNull(it, exifDateText(it)) }
    }

    @Test
    fun `dates are written out`() {
        assertEquals("12 Mar 2026, 10:11", exifDateText("2026:03:12 10:11:12"))
        assertEquals("5 Dec 2026", exifDateText("2026:12:05"))
    }

    @Test
    fun `coordinates name their side of the globe`() {
        assertEquals("3.139000° N", coordinateText(3.139, "N", "S"))
        assertEquals("33.868800° S", coordinateText(-33.8688, "N", "S"))
    }

    private fun FloatArray.applyTo(red: Int, green: Int, blue: Int): List<Int> = (0..2).map { row ->
        val at = row * 5
        (this[at] * red + this[at + 1] * green + this[at + 2] * blue + this[at + 4]).toInt().coerceIn(0, 255)
    }

    @Test
    fun `untouched sliders change nothing and filters do what they say`() {
        assertEquals(listOf(10, 120, 250), FilterSettings().colorMatrix().map { it + 0.0001f }.toFloatArray().applyTo(10, 120, 250))
        assertEquals(listOf(245, 135, 5), FilterSettings(PhotoFilter.INVERT).colorMatrix().applyTo(10, 120, 250))
        val gray = FilterSettings(PhotoFilter.GRAYSCALE).colorMatrix().applyTo(200, 40, 90)
        assertTrue(gray.max() - gray.min() <= 1)
        assertEquals(gray, FilterSettings(saturation = -1f).colorMatrix().applyTo(200, 40, 90))
        assertTrue(FilterSettings(brightness = 0.5f).colorMatrix().applyTo(100, 100, 100).all { it > 140 })
        assertTrue(FilterSettings(brightness = -0.5f).colorMatrix().applyTo(100, 100, 100).all { it < 60 })
    }

    @Test
    fun `every filter keeps transparency`() {
        PhotoFilter.entries.forEach { filter ->
            val matrix = FilterSettings(filter, 0.3f, -0.2f, 0.4f).colorMatrix()
            assertArrayEquals(filter.label, floatArrayOf(0f, 0f, 0f, 1f, 0f), matrix.copyOfRange(15, 20), 0f)
        }
    }

    @Test
    fun `blurring spreads a dot and leaves plain areas alone`() {
        val gray = Rgb(90, 90, 90).argb
        val plain = IntArray(20 * 20) { gray }
        blurPixels(plain, 20, 20, 4)
        assertTrue(plain.all { it == gray })

        val dot = IntArray(21 * 21) { Rgb(0, 0, 0).argb }
        dot[10 * 21 + 10] = Rgb(255, 255, 255).argb
        blurPixels(dot, 21, 21, 1)
        assertTrue(Rgb.fromArgb(dot[10 * 21 + 10]).red in 1..100)
        assertTrue(Rgb.fromArgb(dot[10 * 21 + 11]).red > 0)
        assertEquals(dot[10 * 21 + 9], dot[10 * 21 + 11])
        assertEquals(0, Rgb.fromArgb(dot[0]).red)
    }

    @Test
    fun `clearing a colour keeps the rest and softens the edge`() {
        val pixels = intArrayOf(Rgb(0, 255, 0).argb, Rgb(255, 0, 0).argb, Rgb(0, 240, 0).argb, 0x80FF0000.toInt())
        clearColor(pixels, Rgb(0, 255, 0), tolerance = 0f, feather = 30f)
        assertEquals(0, pixels[0])
        assertEquals(Rgb(255, 0, 0).argb, pixels[1])
        assertEquals(128, pixels[2] ushr 24)
        assertEquals(0x80FF0000.toInt(), pixels[3])
    }

    @Test
    fun `slider values show their sign`() {
        assertEquals("+20%", signedPercentText(0.2f))
        assertEquals("−5%", signedPercentText(-0.05f))
        assertEquals("0%", signedPercentText(0.001f))
    }

    @Test
    fun `bmp rows are padded to four bytes`() {
        assertEquals(listOf(4, 8, 12, 12, 16), (1..5).map(::bmpRowSize))
        val header = bmpHeader(5, 2)
        assertEquals(54, header.size)
        assertEquals(54 + 32, header[2].toInt())
        assertEquals(5, header[18].toInt())
        assertEquals(24, header[28].toInt())
    }
}
