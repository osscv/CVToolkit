package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NdefRecordsTest {
    private fun bytes(first: Int, rest: String) = byteArrayOf(first.toByte()) + rest.toByteArray()

    private fun wellKnown(type: String, payload: ByteArray) = readTagRecord(1, type.toByteArray(), payload)

    /** A short record as it lies on the tag. */
    private fun raw(type: String, payload: ByteArray) = byteArrayOf(0x11, type.length.toByte(), payload.size.toByte()) + type.toByteArray() + payload

    @Test
    fun linksGetTheirBeginningBack() {
        val record = wellKnown("U", bytes(4, "example.com/ü"))
        assertEquals("Link", record.title)
        assertEquals("https://example.com/ü", record.link)
        assertEquals("Phone number", wellKnown("U", bytes(5, "+60123")).title)
        assertEquals("abc", wellKnown("U", bytes(200, "abc")).content)
        assertNull(wellKnown("U", ByteArray(0)).link)
    }

    @Test
    fun textInBothEncodings() {
        assertEquals("你好 👋", wellKnown("T", bytes(2, "zh你好 👋")).content)
        val utf16 = byteArrayOf(0x82.toByte()) + "en".toByteArray() + "Hallo".toByteArray(Charsets.UTF_16BE)
        assertEquals("Hallo", wellKnown("T", utf16).content)
        val marked = byteArrayOf(0x82.toByte()) + "en".toByteArray() + "Hallo".toByteArray(Charsets.UTF_16)
        assertEquals("Hallo", wellKnown("T", marked).content)
    }

    @Test
    fun textWithAWrongLengthIsShownAsBytes() {
        val record = wellKnown("T", byteArrayOf(0x3F, 0x65))
        assertEquals("Damaged text", record.title)
        assertEquals("3F 65", record.content)
        assertEquals("Damaged text", wellKnown("T", ByteArray(0)).title)
    }

    @Test
    fun smartPosterShowsTitleAndLink() {
        val record = wellKnown("Sp", raw("U", bytes(4, "example.com")) + raw("T", bytes(2, "enHello")))
        assertEquals("Hello\nhttps://example.com", record.content)
        assertEquals("https://example.com", record.link)
        assertEquals("Smart poster", wellKnown("Sp", byteArrayOf(0x11, 0x7F)).title)
        assertEquals("01 01 FF FF FF FF", wellKnown("Sp", byteArrayOf(1, 1, -1, -1, -1, -1)).content)
    }

    @Test
    fun wifiRecordNamesTheNetwork() {
        val name = byteArrayOf(0x10, 0x45, 0, 4) + "Home".toByteArray()
        val credential = byteArrayOf(0x10, 0x0E, 0, (name.size + 5).toByte(), 0x10, 0x26, 0, 1, 1) + name
        assertEquals("Home", readTagRecord(2, "application/vnd.wfa.wsc".toByteArray(), credential).content)
    }

    @Test
    fun binaryDataIsShownAsBytes() {
        assertEquals("00 FF", readTagRecord(2, "image/png".toByteArray(), byteArrayOf(0, -1)).content)
        assertEquals("""{"a":1}""", readTagRecord(2, "application/json".toByteArray(), """{"a":1}""".toByteArray()).content)
        assertEquals("Empty", readTagRecord(0, ByteArray(0), ByteArray(0)).content)
    }
}
