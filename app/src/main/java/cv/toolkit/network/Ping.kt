package cv.toolkit.network

import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Looks up [host] with the system resolver; null when it has no address. IPv4 wins when there is a
 * choice, because routers drop ICMPv6 more often. A typed IPv6 address is used as it is.
 */
suspend fun resolveHost(host: String): InetAddress? = withContext(Dispatchers.IO) {
    if (host.isBlank()) return@withContext null
    val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull().orEmpty()
    addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull()
}

/** Sends one echo request and waits for the answer. Cancelling kills the `ping` process. */
suspend fun ping(address: InetAddress, timeoutSeconds: Int = 3, packetSize: Int? = null, ttl: Int? = null): PingResult {
    val arguments = buildList {
        addAll(listOf("-n", "-c", "1", "-W", "$timeoutSeconds"))
        if (packetSize != null) addAll(listOf("-s", "$packetSize"))
        if (ttl != null) addAll(listOf("-t", "$ttl"))
        add(address.hostAddress.orEmpty())
    }
    // Android ships a separate ping6; newer builds of ping handle both.
    val commands = if (address is Inet6Address) listOf("ping6", "ping") else listOf("ping")
    for (command in commands) {
        val run = runPing(listOf(command) + arguments) ?: continue
        return parsePing(run.output, run.elapsedMs)
    }
    return if (ttl == null) probe(address) else PingResult.Timeout
}

private class PingRun(val output: String, val elapsedMs: Double)

/** Null when the command is missing or not allowed to open its socket. */
private suspend fun runPing(command: List<String>): PingRun? {
    val run = try {
        closeOnCancel(
            open = { ProcessBuilder(command).redirectErrorStream(true).start() },
            close = { it.destroy() },
        ) { process ->
            val start = System.nanoTime()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            PingRun(output, millisSince(start))
        }
    } catch (_: IOException) {
        return null
    }
    return run.takeUnless { blockedSocket.containsMatchIn(it.output) }
}

private val blockedSocket = Regex("socket: .*(permi|denied)", RegexOption.IGNORE_CASE)

/** Stands in for a missing `ping`: an echo from Java, then a TCP handshake on the web ports. */
private suspend fun probe(address: InetAddress): PingResult = withContext(Dispatchers.IO) {
    val latency = timed { address.isReachable(1_500) }
        ?: timed { connects(address, 443, 1_000) }
        ?: timed { connects(address, 80, 1_000) }
    if (latency == null) PingResult.Timeout else PingResult.Reply(latency, address.hostAddress)
}

/** Milliseconds [attempt] took, or null when it failed. */
internal inline fun timed(attempt: () -> Boolean): Double? {
    val start = System.nanoTime()
    return if (runCatching(attempt).getOrDefault(false)) millisSince(start) else null
}

internal fun millisSince(startNanos: Long): Double = (System.nanoTime() - startNanos) / 1e6

/** True when a TCP handshake with [port] succeeds in time. Blocks. */
internal fun connects(address: InetAddress, port: Int, timeoutMs: Int): Boolean =
    try {
        Socket().use { it.connect(InetSocketAddress(address, port), timeoutMs) }
        true
    } catch (_: IOException) {
        false
    }

/**
 * Time the `ping` command itself needs, measured against this phone, where the network adds
 * nothing. Routers that answer a traceroute can only be timed from outside, so it takes this off.
 */
suspend fun pingOverheadMs(): Double {
    val command = listOf("ping", "-n", "-c", "1", "-W", "1", "127.0.0.1")
    return (1..3).mapNotNull { runPing(command)?.elapsedMs }.minOrNull() ?: 0.0
}
