package cv.toolkit.network

import cv.toolkit.screens.recordNote
import cv.toolkit.screens.recordValue
import cv.toolkit.screens.zoneRows
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsTest {
    private fun bytes(hex: String) = hex.filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun recordsKeepTheirOwnType() {
        val answer = parseDnsAnswer(
            """{"Status":0,"Answer":[
                {"name":"www.github.com.","type":5,"TTL":3600,"data":"github.com."},
                {"name":"github.com.","type":1,"TTL":60,"data":"140.82.121.4"},
                {"name":"github.com.","type":46,"TTL":60,"data":"signature"}]}""",
        )
        assertEquals(
            listOf(DnsRecord("CNAME", "github.com.", 3600), DnsRecord("A", "140.82.121.4", 60)),
            answer.records,
        )
        assertTrue(answer.nameExists)
    }

    @Test
    fun missingNamesAndEmptyAnswersDiffer() {
        assertFalse(parseDnsAnswer("""{"Status":3}""").nameExists)
        val empty = parseDnsAnswer("""{"Status":0}""")
        assertTrue(empty.nameExists)
        assertTrue(empty.records.isEmpty())
    }

    @Test
    fun showsRecordsInPlainWords() {
        val mail = DnsRecord("MX", "10 smtp.google.com.", 300)
        assertEquals("smtp.google.com", recordValue(mail))
        assertEquals("Priority 10 · kept for 5 min", recordNote(mail))
        assertEquals("v=spf1 -all", recordValue(DnsRecord("TXT", "v=spf1 -all")))
        assertNull(recordNote(DnsRecord("A", "1.1.1.1")))
        val zone = zoneRows("ns1.example.com. admin.example.com. 2024 7200 900 1209600 300").toMap()
        assertEquals("admin@example.com", zone["Contact"])
        assertEquals("2 h", zone["Refresh"])
        assertEquals("14 days", zone["Expires"])
    }

    @Test
    fun writesQuestions() {
        assertArrayEquals(
            bytes("1234 0100 0001 0000 0000 0000 06 676f6f676c65 03 636f6d 00 0001 0001"),
            dnsQuery(0x1234, "google.com", DnsType.A),
        )
    }

    @Test
    fun readsReplies() {
        val name = "02 7476 05 6c6f63616c 00"
        val reply = bytes(
            "0001 8400 0000 0001 0000 0000" +
                "01 31 07 696e2d61646472 04 61727061 00 000c 0001 00000078 000a" + name,
        )
        assertEquals(DnsReply(1, 0, 1, listOf("tv.local")), parseDnsReply(reply))
    }

    @Test
    fun followsPointersButNotForever() {
        val pointing = bytes("0001 8180 0001 0001 0000 0000 03 666f6f 00 000c 0001 c00c 000c 0001 00000078 0002 c00c")
        assertEquals(listOf("foo"), parseDnsReply(pointing)?.names)
        val looping = bytes("0001 8180 0001 0000 0000 0000 c00c 000c 0001")
        assertNull(parseDnsReply(looping))
    }

    @Test
    fun rejectsQuestionsAndBrokenReplies() {
        assertNull(parseDnsReply(dnsQuery(1, "google.com", DnsType.A)))
        assertNull(parseDnsReply(byteArrayOf(1, 2, 3)))
        assertNull(parseDnsReply(ByteArray(0)))
    }
}
