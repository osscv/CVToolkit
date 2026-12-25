package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Test

class NfcTagsTest {
    @Test
    fun `the most telling technology names the tag`() {
        assertEquals("MIFARE Classic", tagKind(listOf("NfcA", "MifareClassic", "NdefFormatable")))
        assertEquals("MIFARE Ultralight", tagKind(listOf("NfcA", "MifareUltralight", "Ndef")))
        assertEquals("Smart card (ISO 14443-4 A)", tagKind(listOf("IsoDep", "NfcA")))
        assertEquals("Smart card (ISO 14443-4 B)", tagKind(listOf("NfcB", "IsoDep")))
        assertEquals("NFC-V (ISO 15693)", tagKind(listOf("NfcV", "Ndef")))
        assertEquals("FeliCa (NFC-F)", tagKind(listOf("NfcF")))
    }

    @Test
    fun `tags without a known technology are unknown`() {
        assertEquals("NDEF tag", tagKind(listOf("Ndef")))
        assertEquals("Unknown tag", tagKind(emptyList()))
    }
}
