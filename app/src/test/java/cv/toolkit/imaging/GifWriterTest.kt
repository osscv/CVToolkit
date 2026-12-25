package cv.toolkit.imaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.random.Random

class GifWriterTest {
    private class Frame(val delay: Int, val pixels: IntArray)

    private fun write(width: Int, height: Int, vararg frames: IntArray): List<Frame> {
        val out = ByteArrayOutputStream()
        GifWriter(out, width, height).apply {
            frames.forEach { addFrame(it, delayMs = 125) }
            finish()
        }
        return readGif(out.toByteArray(), width, height)
    }

    /** Small, strict reader: any code that is out of step fails the test. */
    private fun readGif(file: ByteArray, width: Int, height: Int): List<Frame> {
        fun byte(at: Int) = file[at].toInt() and 0xFF
        fun short(at: Int) = byte(at) or (byte(at + 1) shl 8)
        assertEquals("GIF89a", String(file, 0, 6, Charsets.US_ASCII))
        assertEquals(width, short(6))
        assertEquals(height, short(8))
        var at = 13
        var delay = 0
        val frames = mutableListOf<Frame>()
        while (true) {
            when (byte(at)) {
                0x21 -> {
                    if (byte(at + 1) == 0xF9) delay = short(at + 4)
                    at += 2
                    while (byte(at) != 0) at += byte(at) + 1
                    at++
                }
                0x2C -> {
                    val palette = at + 10
                    at = palette + 256 * 3
                    val codeSize = byte(at++)
                    val data = ByteArrayOutputStream()
                    while (byte(at) != 0) {
                        data.write(file, at + 1, byte(at))
                        at += byte(at) + 1
                    }
                    at++
                    val pixels = unpack(data.toByteArray(), codeSize, width * height).map { index ->
                        val color = palette + index * 3
                        (0xFF shl 24) or (byte(color) shl 16) or (byte(color + 1) shl 8) or byte(color + 2)
                    }
                    frames += Frame(delay, pixels.toIntArray())
                }
                0x3B -> {
                    assertEquals(file.size, at + 1)
                    return frames
                }
                else -> throw AssertionError("Unexpected block at $at")
            }
        }
    }

    private fun unpack(data: ByteArray, codeSize: Int, count: Int): List<Int> {
        val clear = 1 shl codeSize
        val table = ArrayList<IntArray>()
        val result = ArrayList<Int>(count)
        var width = codeSize + 1
        var bit = 0
        var previous: IntArray? = null
        while (true) {
            var code = 0
            for (i in 0 until width) {
                if (data[bit shr 3].toInt() shr (bit and 7) and 1 == 1) code = code or (1 shl i)
                bit++
            }
            if (code == clear) {
                table.clear()
                for (i in 0 until clear + 2) table += intArrayOf(i)
                width = codeSize + 1
                previous = null
                continue
            }
            if (code == clear + 1) break
            val last = previous
            val entry = when {
                code < table.size -> table[code]
                last != null && code == table.size -> last + last[0]
                else -> throw AssertionError("Code $code with only ${table.size} known")
            }
            entry.forEach { result += it }
            if (last != null && table.size < 4096) table += last + entry[0]
            if (table.size == 1 shl width && width < 12) width++
            previous = entry
        }
        assertEquals(count, result.size)
        return result
    }

    private fun color(red: Int, green: Int, blue: Int) = Rgb(red, green, blue).argb

    @Test
    fun `pictures with few colours come back exactly`() {
        val colors = listOf(color(255, 0, 0), color(0, 128, 255), color(255, 255, 255), color(0, 0, 0))
        val stripes = IntArray(40 * 30) { colors[it / 40 / 3 % 4] }
        val plain = IntArray(40 * 30) { colors[1] }
        val frames = write(40, 30, stripes, plain)
        assertEquals(2, frames.size)
        assertArrayEquals(stripes, frames[0].pixels)
        assertArrayEquals(plain, frames[1].pixels)
        assertEquals(13, frames[0].delay)
    }

    @Test
    fun `noise fills the code table more than once and still reads back`() {
        val random = Random(7)
        val levels = listOf(0, 50, 100, 150, 200, 250)
        val noise = IntArray(200 * 150) { color(levels.random(random), levels.random(random), levels.random(random)) }
        assertArrayEquals(noise, write(200, 150, noise).single().pixels)
    }

    @Test
    fun `every picture size up to a few hundred pixels ends cleanly`() {
        val random = Random(11)
        for (width in 1..400) {
            val row = IntArray(width) { color(random.nextInt(4) * 80, 0, 0) }
            assertArrayEquals("width $width", row, write(width, 1, row).single().pixels)
        }
    }

    @Test
    fun `a full range of colours stays close to the original`() {
        val gradient = IntArray(256 * 64) { color(it % 256, it / 256 * 4, 128) }
        val result = write(256, 64, gradient).single().pixels
        val error = gradient.indices.sumOf { i ->
            val wanted = Rgb.fromArgb(gradient[i])
            val got = Rgb.fromArgb(result[i])
            abs(wanted.red - got.red) + abs(wanted.green - got.green) + abs(wanted.blue - got.blue)
        }
        assertTrue("average error ${error.toDouble() / gradient.size}", error < gradient.size * 16)
    }
}
