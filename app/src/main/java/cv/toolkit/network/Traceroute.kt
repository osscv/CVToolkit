package cv.toolkit.network

import com.google.gson.JsonParseException
import cv.toolkit.data.LocalNetworkAccess
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

const val MAX_HOPS = 30
private const val PROBES = 3

/** One router on the way. [address] is null when nothing answered. */
data class Hop(val number: Int, val address: String?, val stats: PingStats)

enum class TraceEnd { REACHED, UNREACHABLE, TOO_FAR }

/**
 * Finds the routers on the way to [target] by sending packets that may take one hop, then two and
 * so on: the router where a packet runs out says so. [onHop] gets every hop as soon as it is known.
 */
suspend fun traceRoute(target: InetAddress, onHop: (Hop) -> Unit): TraceEnd {
    val overhead = pingOverheadMs()
    for (number in 1..MAX_HOPS) {
        val results = coroutineScope {
            List(PROBES) { async { ping(target, timeoutSeconds = 2, ttl = number) } }.awaitAll()
        }
        onHop(hopOf(number, results, overhead))
        if (results.any { it is PingResult.Reply }) return TraceEnd.REACHED
        if (results.all { it is PingResult.Unreachable }) return TraceEnd.UNREACHABLE
    }
    return TraceEnd.TOO_FAR
}

/** [overheadMs] is what starting `ping` costs; only routers are timed with it included. */
internal fun hopOf(number: Int, results: List<PingResult>, overheadMs: Double): Hop {
    val address = results.firstNotNullOfOrNull {
        when (it) {
            is PingResult.Reply -> it.from
            is PingResult.TtlExceeded -> it.from
            is PingResult.Unreachable -> it.from
            else -> null
        }
    }
    val stats = results.fold(PingStats()) { stats, result ->
        stats.record(
            when (result) {
                is PingResult.Reply -> result.latencyMs
                is PingResult.TtlExceeded -> (result.elapsedMs - overheadMs).coerceAtLeast(0.1)
                else -> null
            },
        )
    }
    return Hop(number, address, stats)
}

/** The step that adds the most time: hop number and milliseconds. Null when no step stands out. */
fun largestJump(hops: List<Hop>): Pair<Int, Double>? {
    val answered = hops.mapNotNull { hop -> hop.stats.averageMs?.let { hop.number to it } }
    return answered.zipWithNext { (_, before), (number, after) -> number to after - before }
        .maxByOrNull { it.second }
        ?.takeIf { it.second >= 20 }
}

/** Every address of [host], IPv4 first. Public DNS often knows more of them than the phone's own resolver. */
suspend fun allAddresses(host: String): List<InetAddress> {
    val literal = parseIpAddress(host) != null
    val listed = if (literal || LocalNetworkAccess.isLocalTarget(host)) {
        emptyList()
    } else {
        coroutineScope {
            listOf("A", "AAAA").map { type -> async { recordsOf(host, type) } }.awaitAll().flatten()
        }
    }
    return withContext(Dispatchers.IO) {
        listed.map { InetAddress.getByName(it) }.ifEmpty {
            runCatching { InetAddress.getAllByName(host).toList() }.getOrDefault(emptyList())
        }
    }.distinctBy { it.hostAddress }.sortedBy { it is Inet6Address }
}

private suspend fun recordsOf(host: String, type: String): List<String> = try {
    withTimeoutOrNull(5_000) { queryDns(host, type).records.filter { it.type == type }.map { it.value } }.orEmpty()
} catch (_: IOException) {
    emptyList()
} catch (_: JsonParseException) {
    emptyList()
}

/** The name behind an address, or null. Names on the local network are only known to its own DNS server. */
suspend fun reverseName(ip: String): String? {
    if (LocalNetworkAccess.isLocalTarget(ip)) {
        return withContext(Dispatchers.IO) {
            runCatching { InetAddress.getByName(ip).canonicalHostName }.getOrNull()?.takeIf { it != ip }
        }
    }
    val question = reverseDnsName(ip) ?: return null
    return recordsOf(question, "PTR").firstOrNull()?.trimEnd('.')
}
