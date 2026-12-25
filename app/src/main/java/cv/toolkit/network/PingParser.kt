package cv.toolkit.network

/** What came back for one echo request. */
sealed interface PingResult {
    data class Reply(val latencyMs: Double, val from: String?) : PingResult

    /** A router on the way dropped the packet because its hop limit was used up. */
    data class TtlExceeded(val from: String, val elapsedMs: Double) : PingResult

    /** A router, or this phone when [from] is null, said there is no way to the target. */
    data class Unreachable(val from: String?) : PingResult

    data object Timeout : PingResult

    data object UnknownHost : PingResult
}

/** Latency when the target answered, null for everything that counts as a lost packet. */
val PingResult.replyMs: Double? get() = (this as? PingResult.Reply)?.latencyMs

private val replyLine = Regex("""\d+ bytes from |reply from .*bytes=""", RegexOption.IGNORE_CASE)
private val timeField = Regex("""\btime\s*[=<]\s*(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
private val sequenceField = Regex("""icmp_(?:seq|req)[= ](\d+)""", RegexOption.IGNORE_CASE)
private val ttlExceeded = Regex("time to live exceeded|ttl expired|hop limit", RegexOption.IGNORE_CASE)
private val unreachable = Regex("unreachable|packet filtered", RegexOption.IGNORE_CASE)
private val unknownHost = Regex(
    "unknown host|name or service not known|name resolution|no address associated|could not find host",
    RegexOption.IGNORE_CASE,
)

// "from 1.1.1.1:", "from fe80::1%wlan0:", "From router.lan (10.0.0.1) "
private val sender = Regex("""\bfrom (\S+?)(?: \(([^)]+)\))?:? """, RegexOption.IGNORE_CASE)

/**
 * Reads the output of `ping -c 1`. Several devices can answer one request (a broadcast address, a
 * duplicate marked DUP!), and answers can come late and out of order, so the first answer to the
 * lowest sequence number is the one that counts.
 *
 * `time<1 ms` is read as 1 ms, its upper bound. With fewer than 16 bytes of payload `ping` cannot
 * measure at all, and [elapsedMs], the time the command took, stands in.
 */
fun parsePing(output: String, elapsedMs: Double = 0.0): PingResult {
    val lines = output.lines().map(String::trim)
    lines.filter { replyLine.containsMatchIn(it) && "DUP!" !in it }
        .minByOrNull { sequenceField.find(it)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE }
        ?.let { line ->
            val time = timeField.find(line)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
            return PingResult.Reply(time ?: elapsedMs, senderOf(line))
        }
    for (line in lines) {
        if (ttlExceeded.containsMatchIn(line)) senderOf(line)?.let { return PingResult.TtlExceeded(it, elapsedMs) }
        if (unreachable.containsMatchIn(line)) return PingResult.Unreachable(senderOf(line))
        if (unknownHost.containsMatchIn(line)) return PingResult.UnknownHost
    }
    return PingResult.Timeout
}

/** The answering address; the name in front of it is dropped. */
private fun senderOf(line: String): String? {
    val match = sender.find("$line ") ?: return null
    return match.groupValues[2].ifEmpty { match.groupValues[1] }
}
