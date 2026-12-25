package cv.toolkit.imaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32

class MetadataStripperTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun text(value: String) = value.toByteArray(Charsets.ISO_8859_1)
    private fun ByteArray.has(value: String) = value in String(this, Charsets.ISO_8859_1)

    // ─── JPEG ───

    private fun segment(marker: Int, data: ByteArray) =
        bytes(0xFF, marker, (data.size + 2) shr 8, (data.size + 2) and 0xFF) + data

    private val jfif = segment(0xE0, text("JFIF\u0000") + ByteArray(9))
    private val profile = segment(0xE2, text("ICC_PROFILE\u0000") + ByteArray(20))
    private val tables = segment(0xDB, ByteArray(65))
    private val scan = segment(0xDA, ByteArray(10)) + bytes(1, 2, 0xFF, 0x00, 3, 0xFF, 0xD0, 4)
    private val end = bytes(0xFF, 0xD9)

    private fun jpeg(vararg parts: ByteArray) = parts.fold(bytes(0xFF, 0xD8)) { all, part -> all + part }

    @Test
    fun `a jpeg loses its metadata and keeps every picture byte`() {
        val file = jpeg(
            jfif, segment(0xE1, text("Exif\u0000\u0000GPS secret")), segment(0xED, text("IPTC secret")),
            profile, segment(0xFE, text("secret comment")), tables, scan, end,
        ) + text("trailing secret")
        assertArrayEquals(jpeg(jfif, profile, tables, scan, end), stripMetadata(file, 1))
    }

    @Test
    fun `a rotated jpeg keeps its rotation`() {
        val result = stripMetadata(jpeg(jfif, segment(0xE1, text("Exif\u0000\u0000secret")), tables, scan, end), 6)!!
        assertFalse(result.has("secret"))
        val exif = String(result, Charsets.ISO_8859_1).indexOf("Exif")
        val tiff = exif + 6
        assertEquals("II", String(result, tiff, 2, Charsets.ISO_8859_1))
        assertEquals(6, result[tiff + 10 + 8].toInt())
        assertTrue(exif < String(result, Charsets.ISO_8859_1).indexOf("\u00FF\u00DB"))
    }

    @Test
    fun `broken files are not touched`() {
        assertNull(stripMetadata(jpeg(bytes(0xFF, 0xE1, 0x7F, 0xFF, 1)), 1))
        assertNull(stripMetadata(text("GIF89a and more"), 1))
        assertNull(stripMetadata(ByteArray(0), 1))
    }

    // ─── PNG ───

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val body = text(type) + data
        val sum = CRC32().apply { update(body) }.value
        return bigEndian(data.size) + body + bigEndian(sum.toInt())
    }

    private fun bigEndian(value: Int) = bytes(value ushr 24, value ushr 16 and 0xFF, value ushr 8 and 0xFF, value and 0xFF)

    private val pngStart = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val header = chunk("IHDR", ByteArray(13))
    private val pixels = chunk("IDAT", ByteArray(30) { it.toByte() })
    private val pngEnd = chunk("IEND", ByteArray(0))

    @Test
    fun `a png loses text, dates and exif`() {
        val file = pngStart + header + chunk("tEXt", text("Author\u0000secret")) + chunk("eXIf", text("secret")) +
            chunk("tIME", ByteArray(7)) + pixels + pngEnd
        assertArrayEquals(pngStart + header + pixels + pngEnd, stripMetadata(file, 1))
    }

    @Test
    fun `a rotated png gets a valid chunk with the rotation`() {
        val result = stripMetadata(pngStart + header + pixels + pngEnd, 3)!!
        val added = result.copyOfRange(pngStart.size + header.size, result.size - pixels.size - pngEnd.size)
        val data = added.copyOfRange(8, added.size - 4)
        assertArrayEquals(chunk("eXIf", data), added)
        assertEquals(3, data[18].toInt())
    }

    // ─── WebP ───

    private fun littleEndian(value: Int) = bigEndian(value).reversedArray()

    private fun riff(type: String, data: ByteArray) =
        text(type) + littleEndian(data.size) + data + ByteArray(data.size and 1)

    private fun webp(vararg chunks: ByteArray): ByteArray {
        val body = chunks.fold(text("WEBP")) { all, chunk -> all + chunk }
        return text("RIFF") + littleEndian(body.size) + body
    }

    private fun extended(flags: Int) = riff("VP8X", bytes(flags) + ByteArray(9))

    @Test
    fun `a webp loses exif and xmp`() {
        val picture = riff("VP8 ", ByteArray(21) { it.toByte() })
        val file = webp(extended(0x2C), picture, riff("EXIF", text("secret")), riff("XMP ", text("secret")))
        assertArrayEquals(webp(extended(0x20), picture), stripMetadata(file, 1))
        val turned = stripMetadata(file, 8)!!
        assertFalse(turned.has("secret"))
        assertTrue(turned.has("EXIF"))
        assertEquals(0x28, turned[20].toInt())
        assertEquals(turned.size - 8, littleEndianAt(turned, 4))
    }

    private fun littleEndianAt(file: ByteArray, at: Int) =
        (0..3).sumOf { (file[at + it].toInt() and 0xFF) shl (8 * it) }
}
