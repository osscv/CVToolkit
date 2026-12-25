package cv.toolkit.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PingTest {
    private fun reply(output: String, elapsedMs: Double = 0.0) = parsePing(output, elapsedMs) as PingResult.Reply

    @Test
    fun readsLatencyAndSender() {
        val output = """
            PING 1.1.1.1 (1.1.1.1) 56(84) bytes of data.
            64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=12.3 ms

            --- 1.1.1.1 ping statistics ---
            1 packets transmitted, 1 received, 0% packet loss, time 0ms
            rtt min/avg/max/mdev = 12.300/12.300/12.300/0.000 ms
        """.trimIndent()
        assertEquals(PingResult.Reply(12.3, "1.1.1.1"), parsePing(output))
    }

    @Test
    fun fasterThanOneMillisecondIsAReply() {
        assertEquals(1.0, reply("64 bytes from 192.168.1.1: icmp_seq=1 ttl=64 time<1 ms").latencyMs, 0.0)
        assertEquals(1.0, reply("Reply from 192.168.1.1: bytes=32 time<1ms TTL=64").latencyMs, 0.0)
    }

    @Test
    fun acceptsDecimalCommas() {
        assertEquals(12.3, reply("64 bytes from 1.1.1.1: icmp_seq=1 ttl=57 time=12,3 ms").latencyMs, 0.0)
    }

    @Test
    fun readsIpv6() {
        assertEquals(
            PingResult.Reply(8.41, "2606:4700:4700::1111"),
            parsePing("64 bytes from 2606:4700:4700::1111: icmp_seq=1 ttl=57 time=8.41 ms"),
        )
        assertEquals("fe80::1%wlan0", reply("64 bytes from fe80::1%wlan0: icmp_seq=1 ttl=64 time=2.1 ms").from)
    }

    @Test
    fun takesTheAddressAndNotTheName() {
        assertEquals("142.250.1.100", reply("64 bytes from lhr25.net (142.250.1.100): icmp_seq=1 ttl=57 time=9 ms").from)
    }

    @Test
    fun countsOneReplyWhenPacketsAreDuplicatedOrLate() {
        val duplicated = """
            64 bytes from 10.0.0.1: icmp_seq=1 ttl=64 time=3.0 ms
            64 bytes from 10.0.0.1: icmp_seq=1 ttl=64 time=9.0 ms (DUP!)
        """.trimIndent()
        assertEquals(3.0, reply(duplicated).latencyMs, 0.0)
        val outOfOrder = """
            64 bytes from 10.0.0.1: icmp_seq=2 ttl=64 time=4.0 ms
            64 bytes from 10.0.0.1: icmp_seq=1 ttl=64 time=1200 ms
        """.trimIndent()
        assertEquals(1200.0, reply(outOfOrder).latencyMs, 0.0)
    }

    @Test
    fun usesElapsedTimeWhenThePacketIsTooSmallToCarryATime() {
        assertEquals(17.0, reply("16 bytes from 1.1.1.1: icmp_seq=1 ttl=57", elapsedMs = 17.0).latencyMs, 0.0)
    }

    @Test
    fun recognisesFailures() {
        val timeout = """
            PING 10.0.0.9 (10.0.0.9) 56(84) bytes of data.

            --- 10.0.0.9 ping statistics ---
            1 packets transmitted, 0 received, 100% packet loss, time 0ms
        """.trimIndent()
        assertEquals(PingResult.Timeout, parsePing(timeout))
        assertEquals(PingResult.Timeout, parsePing(""))
        assertEquals(PingResult.UnknownHost, parsePing("ping: unknown host nowhere.example"))
        assertEquals(PingResult.UnknownHost, parsePing("ping: nowhere.example: Name or service not known"))
        assertEquals(
            PingResult.Unreachable("192.168.1.5"),
            parsePing("From 192.168.1.5 icmp_seq=1 Destination Host Unreachable"),
        )
        assertEquals(PingResult.Unreachable(null), parsePing("connect: Network is unreachable"))
    }

    @Test
    fun recognisesRoutersOnTheWay() {
        assertEquals(
            PingResult.TtlExceeded("10.1.2.3", 21.0),
            parsePing("From 10.1.2.3 icmp_seq=1 Time to live exceeded", 21.0),
        )
        assertEquals(
            PingResult.TtlExceeded("2001:db8::1", 21.0),
            parsePing("From 2001:db8::1 icmp_seq=1 Time exceeded: Hop limit", 21.0),
        )
    }

    @Test
    fun statisticsCoverTheWholeRun() {
        val stats = listOf(10.0, null, 20.0, 40.0).fold(PingStats()) { stats, ms -> stats.record(ms) }
        assertEquals(4, stats.sent)
        assertEquals(3, stats.received)
        assertEquals(1, stats.lost)
        assertEquals(25.0, stats.lossPercent, 0.0)
        assertEquals(70.0 / 3, stats.averageMs!!, 1e-9)
        assertEquals(10.0, stats.minMs!!, 0.0)
        assertEquals(40.0, stats.maxMs!!, 0.0)
        assertEquals(15.0, stats.jitterMs!!, 1e-9)
        assertEquals(40.0, stats.lastMs!!, 0.0)
        assertNull(stats.record(null).lastMs)
        // Far more packets than any screen keeps in its list.
        val long = (1..10_000).fold(PingStats()) { all, i -> all.record(if (i % 10 == 0) null else 5.0) }
        assertEquals(1_000, long.lost)
        assertEquals(5.0, long.averageMs!!, 1e-9)
    }

    @Test
    fun emptyAndLostRunsHaveNoLatency() {
        assertNull(PingStats().averageMs)
        assertEquals(0.0, PingStats().lossPercent, 0.0)
        val lost = PingStats().record(null)
        assertNull(lost.averageMs)
        assertNull(lost.minMs)
        assertEquals("100%", formatLoss(lost))
        assertEquals("No reply", pingVerdict(lost)?.text)
        assertNull(pingVerdict(PingStats()))
    }

    @Test
    fun formatsFigures() {
        assertEquals("–", formatLatency(null))
        assertEquals("<0.1\u00A0ms", formatLatency(0.01))
        assertEquals("12.3\u00A0ms", formatLatency(12.34))
        assertEquals("100\u00A0ms", formatLatency(99.96))
        assertEquals("1,234\u00A0ms", formatLatency(1234.4))
    }

    @Test
    fun lossIsNeverRoundedToNothingOrEverything() {
        fun loss(lost: Int, sent: Int) = formatLoss(PingStats(sent = sent, received = sent - lost))
        assertEquals("0%", loss(0, 50))
        assertEquals("0.1%", loss(1, 5_000))
        assertEquals("2%", loss(2, 100))
        assertEquals("33.3%", loss(1, 3))
        assertEquals("99.9%", loss(4_999, 5_000))
    }

    @Test
    fun verdictNamesTheWorstProblem() {
        fun verdict(vararg replies: Double?) = pingVerdict(replies.fold(PingStats()) { stats, ms -> stats.record(ms) })
        assertEquals(PingVerdict("Stable · 20.0\u00A0ms", Quality.GOOD), verdict(20.0, 20.0))
        assertEquals(PingVerdict("Slow · 150\u00A0ms", Quality.FAIR), verdict(150.0, 150.0))
        assertEquals(PingVerdict("1 of 4 lost", Quality.POOR), verdict(20.0, null, 20.0, 20.0))
        assertEquals(Quality.FAIR, verdict(10.0, 90.0, 10.0, 90.0)?.quality)
    }

    @Test
    fun hopsLeaveOutTheTimePingNeedsToStart() {
        val hop = hopOf(3, listOf(PingResult.TtlExceeded("10.0.0.1", 30.0), PingResult.Timeout, PingResult.TtlExceeded("10.0.0.1", 34.0)), 20.0)
        assertEquals("10.0.0.1", hop.address)
        assertEquals(12.0, hop.stats.averageMs!!, 1e-9)
        assertEquals(1, hop.stats.lost)
        assertNull(hopOf(4, List(3) { PingResult.Timeout }, 20.0).address)
    }

    @Test
    fun findsTheSlowestStep() {
        fun hop(number: Int, ms: Double?) = Hop(number, ms?.let { "10.0.0.$number" }, PingStats().record(ms))
        assertEquals(4 to 80.0, largestJump(listOf(hop(1, 2.0), hop(2, 10.0), hop(3, null), hop(4, 90.0), hop(5, 95.0))))
        assertNull(largestJump(listOf(hop(1, 2.0), hop(2, 5.0))))
        assertNull(largestJump(emptyList()))
    }
}
