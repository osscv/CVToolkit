package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HashesTest {
    private val hashes = hashStream("abc".toByteArray().inputStream(), HashAlgorithm.entries)

    @Test
    fun matchesPublishedValues() {
        assertEquals("900150983cd24fb0d6963f7d28e17f72", hashes[HashAlgorithm.MD5])
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", hashes[HashAlgorithm.SHA_1])
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hashes[HashAlgorithm.SHA_256])
        assertEquals("352441c2", hashes[HashAlgorithm.CRC_32])
    }

    @Test
    fun comparisonIgnoresCaseAndSeparators() {
        assertEquals(HashAlgorithm.MD5, matchingHash(" 90:01:50:98:3C:D2:4F:B0:D6:96:3F:7D:28:E1:7F:72\n", hashes))
        assertNull(matchingHash("900150983cd24fb0", hashes))
        assertNull(matchingHash("", hashes))
    }
}
