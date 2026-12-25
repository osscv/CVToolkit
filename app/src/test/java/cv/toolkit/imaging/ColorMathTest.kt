package cv.toolkit.imaging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {
    /** Every seventh level of each channel, plus 255: about 50,000 colours. */
    private val manyColors: Sequence<Rgb> = sequence {
        val levels = (0..255 step 7) + 255
        for (red in levels) for (green in levels) for (blue in levels) yield(Rgb(red, green, blue))
    }

    @Test
    fun `every colour survives a trip through hsl, hsv and cmyk`() {
        manyColors.forEach { color ->
            assertEquals(color, color.toHsl().toRgb())
            assertEquals(color, color.toHsv().toRgb())
            assertEquals(color, color.toCmyk().toRgb())
        }
    }

    @Test
    fun `known colours convert to the published values`() {
        val orange = Rgb(255, 87, 34)
        assertEquals("#FF5722", orange.hex)
        assertEquals("rgb(255, 87, 34)", orange.css)
        assertEquals("hsl(14, 100%, 57%)", orange.toHsl().css)
        assertEquals("hsv(14, 87%, 100%)", orange.toHsv().css)
        assertEquals("cmyk(0%, 66%, 87%, 0%)", orange.toCmyk().css)
        assertEquals("hsl(120, 100%, 50%)", Rgb(0, 255, 0).toHsl().css)
        assertEquals("hsl(300, 100%, 50%)", Rgb(255, 0, 255).toHsl().css)
    }

    @Test
    fun `black, white and gray have no hue or saturation`() {
        assertEquals(Hsl(0.0, 0.0, 0.0), Rgb(0, 0, 0).toHsl())
        assertEquals(Hsl(0.0, 0.0, 1.0), Rgb(255, 255, 255).toHsl())
        assertEquals(0.0, Rgb(128, 128, 128).toHsv().saturation, 0.0)
        assertEquals(Cmyk(0.0, 0.0, 0.0, 1.0), Rgb(0, 0, 0).toCmyk())
    }

    @Test
    fun `a hue just under a full turn is written as zero`() {
        assertEquals("hsl(0, 100%, 50%)", Hsl(359.8, 1.0, 0.5).css)
    }

    @Test
    fun `colours are read in every notation the app shows`() {
        val orange = Rgb(255, 87, 34)
        listOf("#FF5722", "ff5722", " #ff5722 ", "rgb(255, 87, 34)", "255 87 34", "255,87,34", "rgba(255, 87, 34, 0.5)")
            .forEach { assertEquals(it, orange, parseColor(it)) }
        assertEquals(Rgb(255, 85, 34), parseColor("#F52"))
        manyColors.filter { it.red % 3 == 0 && it.blue % 5 == 0 }.forEach { color ->
            assertEquals(color, parseColor(color.hex))
            assertEquals(color, parseColor(color.css))
        }
        assertEquals(Rgb(0, 255, 0), parseColor("hsl(120, 100%, 50%)"))
        assertEquals(Rgb(0, 0, 255), parseColor("hsv(240, 100%, 100%)"))
        assertEquals(Rgb(255, 0, 0), parseColor("cmyk(0%, 100%, 100%, 0%)"))
    }

    @Test
    fun `anything else is not a colour`() {
        listOf("", "#GG5722", "#12345", "#1234567", "rgb(256, 0, 0)", "1 2", "1 2 3 4", "red", "hsl(10, 120%, 50%)")
            .forEach { assertNull(it, parseColor(it)) }
    }

    @Test
    fun `palettes keep the base colour and turn the hue`() {
        val red = Rgb(255, 0, 0)
        PaletteType.entries.forEach { type -> assertTrue(type.label, paletteOf(red, type).any { it.color == red }) }
        assertEquals(listOf(red, Rgb(0, 255, 255)), paletteOf(red, PaletteType.COMPLEMENTARY).map { it.color })
        assertEquals(listOf(red, Rgb(0, 255, 0), Rgb(0, 0, 255)), paletteOf(red, PaletteType.TRIADIC).map { it.color })
    }

    @Test
    fun `shades of gray stay gray and run from dark to light`() {
        val shades = paletteOf(Rgb(120, 120, 120), PaletteType.MONOCHROMATIC).map { it.color }
        assertTrue(shades.all { it.red == it.green && it.green == it.blue })
        assertEquals(shades.sortedBy { it.red }, shades)
    }
}
