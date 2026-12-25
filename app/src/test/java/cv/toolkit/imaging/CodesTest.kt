package cv.toolkit.imaging

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CodesTest {
    // ─── Check digits ───

    @Test
    fun `check digits match real products`() {
        assertEquals(7, gtinCheckDigit("590123412345"))
        assertEquals(1, gtinCheckDigit("400638133393"))
        assertEquals(2, gtinCheckDigit("03600029145"))
        assertEquals(0, gtinCheckDigit("1234567"))
        assertEquals(4, gtinCheckDigit("9638507"))
    }

    @Test
    fun `short product numbers expand to the full one`() {
        assertEquals("04210000526", expandUpcE("0425261"))
        assertEquals("01200000345", expandUpcE("0123450"))
        assertEquals("01230000045", expandUpcE("0123453"))
        assertEquals("01234000005", expandUpcE("0123454"))
        assertEquals("01234500006", expandUpcE("0123456"))
    }

    @Test
    fun `a missing check digit is added and a wrong one is pointed out`() {
        val added = checkBarcode(BarcodeType.EAN_13, " 590123412345 ")
        assertEquals("5901234123457", added.content)
        assertEquals("Check digit 7 added", added.note)

        val wrong = checkBarcode(BarcodeType.EAN_13, "5901234123450")
        assertNull(wrong.content)
        assertEquals("The last digit should be 7", wrong.problem)

        assertEquals("01234565", checkBarcode(BarcodeType.UPC_E, "0123456").content)
    }

    @Test
    fun `an unfinished number is not an error yet`() {
        val input = checkBarcode(BarcodeType.EAN_8, "1234")
        assertNull(input.content)
        assertNull(input.problem)
        assertNotNull(input.note)
        assertEquals(BarcodeInput(), checkBarcode(BarcodeType.EAN_8, " "))
    }

    @Test
    fun `characters a barcode can't hold are refused`() {
        listOf(
            BarcodeType.EAN_13 to "59012341234A",
            BarcodeType.UPC_E to "2123456",
            BarcodeType.CODE_128 to "café",
            BarcodeType.CODE_39 to "lower",
            BarcodeType.CODABAR to "123456",
            BarcodeType.ITF to "12a4",
            BarcodeType.CODE_93 to "A".repeat(81),
        ).forEach { (type, text) -> assertNotNull("$type $text", checkBarcode(type, text).problem) }
    }

    // ─── QR content ───

    @Test
    fun `links get a scheme only when they have none`() {
        assertEquals("https://example.com", linkContent(" example.com "))
        assertEquals("http://example.com/a?b=c", linkContent("http://example.com/a?b=c"))
        assertEquals("https://localhost:8080/x", linkContent("localhost:8080/x"))
        assertEquals("mailto:me@example.com", linkContent("mailto:me@example.com"))
        assertEquals("", linkContent("  "))
    }

    @Test
    fun `special characters in network names are escaped`() {
        assertEquals("WIFI:T:WPA;S:Caf\\;e\\:1;P:a\\\\b\\,c;;", wifiContent("Caf;e:1", "a\\b,c", "WPA", hidden = false))
        assertEquals("WIFI:T:nopass;S:Guest;H:true;;", wifiContent("Guest", "ignored", "nopass", hidden = true))
        assertEquals("", wifiContent("", "secret", "WPA", hidden = false))
    }

    @Test
    fun `contacts are valid vcards`() {
        val lines = contactContent("Tan, Alex", "+60 12-345 6789", "alex@example.com", "A;B").split("\r\n")
        assertEquals("BEGIN:VCARD", lines.first())
        assertEquals("END:VCARD", lines.last())
        assertTrue("FN:Tan\\, Alex" in lines)
        assertTrue("ORG:A\\;B" in lines)
        assertTrue("TEL:+60123456789" in lines)
    }

    @Test
    fun `spaces in messages are not turned into plus signs`() {
        assertEquals(
            "mailto:a@example.com?subject=Hello%20there&body=1%20%2B%201",
            emailContent("a@example.com", "Hello there", "1 + 1"),
        )
        assertEquals("sms:+6012345?body=On%20my%20way", smsContent("+60 12-345", "On my way"))
        assertEquals("tel:*123%23", phoneContent("*123#"))
        assertEquals("", phoneContent("abc"))
    }

    @Test
    fun `only places on earth make a location`() {
        assertEquals("geo:3.139,101.6869", locationContent("3.1390", " 101.6869"))
        assertEquals("", locationContent("91", "0"))
        assertEquals("", locationContent("0", "181"))
        assertEquals("", locationContent("", "10"))
    }

    // ─── Drawing ───

    private fun read(picture: CodePicture, format: BarcodeFormat): String {
        val source = RGBLuminanceSource(picture.size.width, picture.size.height, picture.pixels)
        val hints = mapOf(
            DecodeHintType.POSSIBLE_FORMATS to listOf(format),
            DecodeHintType.TRY_HARDER to true,
            DecodeHintType.RETURN_CODABAR_START_END to true,
        )
        return MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source)), hints).text
    }

    @Test
    fun `every kind of barcode can be read back`() {
        BarcodeType.entries.forEach { type ->
            val picture = codePicture(type.example, type.format, 800, if (type.isSquare) 800 else 300)
            assertEquals(type.label, type.example, read(picture, type.format))
            assertEquals(type.label, type.example, checkBarcode(type, type.example).content)
        }
    }

    @Test
    fun `square codes hold any language`() {
        val text = "你好 café ☕"
        listOf(BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX, BarcodeFormat.AZTEC, BarcodeFormat.PDF_417).forEach { format ->
            assertEquals(format.name, text, read(codePicture(text, format, 600, 600), format))
        }
    }

    @Test
    fun `a long barcode grows instead of losing bars`() {
        val text = "A".repeat(80)
        val picture = codePicture(text, BarcodeFormat.CODE_128, 400, 300)
        assertTrue(picture.size.width > 400)
        assertEquals(text, read(picture, BarcodeFormat.CODE_128))
    }

    @Test
    fun `a long text gives up error correction before it fails`() {
        val text = "x".repeat(2500)
        assertEquals(text, read(codePicture(text, BarcodeFormat.QR_CODE, 512, 512), BarcodeFormat.QR_CODE))
        assertThrows(ImageProblem::class.java) { codePicture("x".repeat(3000), BarcodeFormat.QR_CODE, 512, 512) }
    }

    @Test
    fun `codes have an empty border`() {
        val picture = codePicture("hello", BarcodeFormat.QR_CODE, 256, 256)
        val module = 256 / 29
        for (y in 0 until 4 * module) for (x in 0 until 256) assertEquals(-1, picture.pixels[y * 256 + x])
    }
}
