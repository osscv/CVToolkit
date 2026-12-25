package cv.toolkit.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TextCodecsTest {
    private val samples = listOf("Hello, world", "é", "中文", "😀👨‍👩‍👧", "a\nb\tc", "100% + 1", "")

    @Test
    fun base64RoundTripsEveryVariant() {
        for (text in samples - "") for (urlSafe in listOf(true, false)) for (padding in listOf(true, false)) {
            assertEquals(text, decodeUtf8(base64Decode(base64Encode(text.toByteArray(), urlSafe, padding))))
        }
    }

    @Test
    fun base64MatchesKnownValues() {
        assertEquals("8J+YgA==", base64Encode("😀".toByteArray()))
        assertEquals("8J-YgA", base64Encode("😀".toByteArray(), urlSafe = true, padding = false))
        assertArrayEquals(byteArrayOf(-1, -17, -66), base64Decode("/+-+"))
    }

    @Test
    fun base64IgnoresLineBreaksAndDataPrefix() {
        assertEquals("Hello", decodeUtf8(base64Decode("data:text/plain;base64,SGVs\r\nbG8=")))
    }

    @Test
    fun base64ReportsBadInput() {
        assertTrue(assertThrows(CodecException::class.java) { base64Decode("SGV*") }.message.contains("“*” at position 4"))
        assertThrows(CodecException::class.java) { base64Decode("SGVsb") }
        assertThrows(CodecException::class.java) { base64Decode("SGU=SGU=") }
        assertThrows(CodecException::class.java) { base64Decode("  ") }
    }

    @Test
    fun binaryDataIsNotShownAsText() {
        val message = assertThrows(CodecException::class.java) { decodeUtf8(byteArrayOf(-119, 80, 78, 71)) }.message
        assertTrue(message.contains("89 50 4E 47"))
    }

    @Test
    fun hexRoundTripsEveryStyle() {
        for (text in samples - "") for (style in HexStyle.entries) for (uppercase in listOf(true, false)) {
            assertEquals(text, decodeUtf8(hexDecode(hexEncode(text.toByteArray(), style, uppercase))))
        }
        assertEquals("0x48 0x69", hexEncode("Hi".toByteArray(), HexStyle.PREFIXED))
        assertEquals("\\x48\\x69", hexEncode("Hi".toByteArray(), HexStyle.ESCAPED))
    }

    @Test
    fun hexAcceptsMixedSeparatorsAndSingleDigits() {
        assertArrayEquals(byteArrayOf(1, 0x2A, -1), hexDecode("0x1, 2a-FF"))
    }

    @Test
    fun hexReportsBadInput() {
        assertThrows(CodecException::class.java) { hexDecode("4G") }
        assertThrows(CodecException::class.java) { hexDecode("+1") }
        assertThrows(CodecException::class.java) { hexDecode("486") }
        assertThrows(CodecException::class.java) { hexDecode(" ") }
    }

    @Test
    fun urlEncodesByPart() {
        assertEquals("a%20b%2Fc%3Fd%3D%E4%B8%AD%2A", urlEncode("a b/c?d=中*"))
        assertEquals("a%20b/c%3Fd", urlEncode("a b/c?d", keep = "/:@"))
        assertEquals("https://x.my/a%20b?q=1&r=%20%25", urlEncode("https://x.my/a b?q=1&r=%20%", wholeUrl = true))
        assertEquals("a+b", urlEncode("a b", spaceAsPlus = true))
    }

    @Test
    fun urlRoundTrips() {
        for (text in samples) {
            assertEquals(text, urlDecode(urlEncode(text)))
            assertEquals(text, urlDecode(urlEncode(text, spaceAsPlus = true), plusAsSpace = true))
        }
        assertEquals("1+1", urlDecode("1+1"))
    }

    @Test
    fun urlReportsBrokenEscapes() {
        assertTrue(assertThrows(CodecException::class.java) { urlDecode("50% off") }.message.contains("position 3"))
        assertThrows(CodecException::class.java) { urlDecode("%E4%B8") }
    }

    @Test
    fun basesRoundTripWithAndWithoutSpaces() {
        for (text in samples - "") for (radix in 2..36) for (spaced in listOf(true, false)) {
            assertEquals("$text in base $radix, spaced $spaced", text, baseToText(textToBase(text, radix, spaced), radix))
        }
        assertEquals("01001000 01101001", textToBase("Hi", 2))
        assertEquals("072 105", textToBase("Hi", 10))
    }

    @Test
    fun basesReadCharacterNumbersFromOtherTools() {
        assertEquals("中", baseToText("100111000101101", 2))
        assertEquals("😀", baseToText("128512", 10))
        assertEquals("é", baseToText("233", 10))
    }

    @Test
    fun basesReportBadInput() {
        assertThrows(CodecException::class.java) { baseToText("102", 2) }
        assertThrows(CodecException::class.java) { baseToText("99999999999999999999", 10) }
        assertThrows(CodecException::class.java) { baseToText("-5", 10) }
    }

    @Test
    fun codesUseWholeCharacters() {
        assertEquals("65 128512", textToCodes("A😀", 10))
        assertEquals("41 1F600", textToCodes("A😀", 16))
        for (text in samples - "") for (radix in listOf(2, 8, 10, 16)) assertEquals(text, codesToText(textToCodes(text, radix), radix))
        assertThrows(CodecException::class.java) { codesToText("55296", 10) }
        assertThrows(CodecException::class.java) { codesToText("1114112", 10) }
    }
}
