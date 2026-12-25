package cv.toolkit.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.PortUnreachableException
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/** The local network this phone is on. */
data class LanInfo(val ip: String, val prefix: Int, val router: String?, val dns: List<String>) {
    val subnet: Subnet get() = Subnet(ipv4ToLong(ip) ?: 0L, prefix)
}

/** The Wi-Fi or Ethernet network, or the one this phone shares as a hotspot. Null without either. */
fun readLan(context: Context): LanInfo? = connectedLan(context) ?: sharedLan()

@Suppress("DEPRECATION") // Its replacement only reports changes, and this needs the current state.
private fun connectedLan(context: Context): LanInfo? {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
    for (network in manager.allNetworks) {
        val capabilities = manager.getNetworkCapabilities(network) ?: continue
        val local = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        if (!local || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
        val link = manager.getLinkProperties(network) ?: continue
        val own = link.linkAddresses.firstOrNull { it.address is Inet4Address } ?: continue
        return LanInfo(
            ip = own.address.hostAddress ?: continue,
            prefix = own.prefixLength,
            router = link.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress,
            dns = link.dnsServers.mapNotNull { it.hostAddress },
        )
    }
    return null
}

private val sharingInterface = Regex("^(ap|swlan|wlan|softap|rndis|usb|eth)")

private fun sharedLan(): LanInfo? = runCatching {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && sharingInterface.containsMatchIn(it.name) }
        .flatMap { it.interfaceAddresses.asSequence() }
        .firstOrNull { it.address is Inet4Address }
        ?.let { LanInfo(it.address.hostAddress.orEmpty(), it.networkPrefixLength.toInt(), null, emptyList()) }
}.getOrNull()

/**
 * Prefix that also covers the neighbouring subnets, when there may be any: large 10.x and 172.16.x
 * networks are often cut into /24 pieces that can still reach each other. Null when it adds nothing.
 */
fun widerPrefix(ip: Long, prefix: Int): Int? {
    val large = ip in Subnet(ipv4ToLong("10.0.0.0")!!, 8) || ip in Subnet(ipv4ToLong("172.16.0.0")!!, 12)
    return if (large && prefix > 16) 16 else null
}

/** Host addresses to try, at most a /16, with the phone's own /24 first because most devices are there. */
fun scanAddresses(ip: Long, prefix: Int): List<Long> {
    val subnet = Subnet(ip, prefix.coerceIn(16, 32))
    val (near, far) = (subnet.firstHost..subnet.lastHost).partition { it shr 8 == ip shr 8 }
    return near + far
}

enum class ScanMethod(val label: String) {
    ALL("All"),
    ICMP("ICMP"),
    TCP("TCP"),
    UDP("UDP"),
    ARP("ARP"),
}

/** Android 10 and newer hide the ARP table, which leaves the ARP method with nothing to read. */
val scanMethods: List<ScanMethod> =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) ScanMethod.entries else ScanMethod.entries - ScanMethod.ARP

private const val PARALLEL = 96

/** Finds devices on [lan] and works out what each one is. */
class LanScanner(private val lan: LanInfo, private val method: ScanMethod) {
    private val threads = Dispatchers.IO.limitedParallelism(PARALLEL)

    // Separate from the sweep, whose blocking probes would hold every thread until the end.
    private val detailThreads = Dispatchers.IO.limitedParallelism(48)

    private val devices = ConcurrentHashMap<String, LanDevice>()
    private val checked = AtomicInteger(0)
    private val ownPart = (ipv4ToLong(lan.ip) ?: 0L) shr 8

    /**
     * Tries every one of [addresses]. [onUpdate] gets the number tried and the devices so far,
     * sorted by address, a few times a second on the caller's own thread.
     */
    suspend fun scan(addresses: List<Long>, onUpdate: (checked: Int, devices: List<LanDevice>) -> Unit) = coroutineScope {
        val work = launch { sweep(addresses) }
        while (work.isActive) {
            delay(200)
            onUpdate(checked.get(), sortedDevices())
        }
        onUpdate(checked.get(), sortedDevices())
    }

    private fun sortedDevices(): List<LanDevice> = devices.values.sortedBy { ipv4ToLong(it.ip) }

    private suspend fun sweep(addresses: List<Long>) = coroutineScope {
        val next = AtomicInteger(0)
        report(lan.ip, null)
        List(minOf(PARALLEL, addresses.size)) {
            launch(threads) {
                while (isActive) {
                    val address = addresses.getOrNull(next.getAndIncrement()) ?: break
                    val ip = longToIpv4(address)
                    val latency = if (ip == lan.ip) null else probe(InetAddress.getByName(ip), near = address shr 8 == ownPart)
                    if (latency != null) report(ip, latency)
                    checked.incrementAndGet()
                }
            }
        }.joinAll()
        if (method == ScanMethod.ARP) delay(500)
        val range = addresses.toHashSet()
        readArpTable().keys.filter { ipv4ToLong(it) in range }.forEach { report(it, null) }
    }

    /** Lists a device as soon as it answers and fills in the details when they are known. */
    private fun CoroutineScope.report(ip: String, latencyMs: Double?) {
        val first = if (ip == lan.ip) {
            val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar(Char::uppercase)
            LanDevice(ip, name = Build.MODEL, vendor = maker, type = DeviceType.PHONE)
        } else {
            LanDevice(ip, latencyMs = latencyMs, type = if (ip == lan.router) DeviceType.ROUTER else DeviceType.DEVICE)
        }
        if (devices.putIfAbsent(ip, first) != null || ip == lan.ip) return
        launch(detailThreads) { devices[ip] = identify(ip, latencyMs) }
    }

    /** Milliseconds until the address answered, or null. Far subnets get one quick try, or it would take hours. */
    private fun probe(address: InetAddress, near: Boolean): Double? = when (method) {
        ScanMethod.ICMP -> timed { address.isReachable(if (near) 700 else 300) }
        ScanMethod.TCP -> tcpAnswer(address)
        ScanMethod.UDP -> udpAnswer(address)
        ScanMethod.ARP -> {
            udpAnswer(address, waitMs = 1)
            null
        }
        ScanMethod.ALL ->
            if (near) timed { address.isReachable(700) } ?: tcpAnswer(address) ?: udpAnswer(address)
            else timed { address.isReachable(300) }
    }

    /** A refused connection proves a device is there just as well as an accepted one. */
    private fun tcpAnswer(address: InetAddress): Double? {
        for (port in intArrayOf(80, 443, 445, 22, 62078)) {
            val start = System.nanoTime()
            try {
                Socket().use { it.connect(InetSocketAddress(address, port), 200) }
                return millisSince(start)
            } catch (e: ConnectException) {
                val reason = e.message.orEmpty()
                if ("refused" in reason.lowercase()) return millisSince(start)
                if ("EHOSTUNREACH" in reason) return null
            } catch (_: IOException) {
                continue
            }
        }
        return null
    }

    /** A packet to a port nobody listens on: a live device answers "port unreachable". */
    private fun udpAnswer(address: InetAddress, waitMs: Int = 300): Double? {
        val start = System.nanoTime()
        return try {
            DatagramSocket().use { socket ->
                socket.soTimeout = waitMs
                socket.connect(InetSocketAddress(address, 33434))
                socket.send(DatagramPacket(ByteArray(1), 1))
                socket.receive(DatagramPacket(ByteArray(64), 64))
            }
            millisSince(start)
        } catch (_: PortUnreachableException) {
            millisSince(start)
        } catch (_: IOException) {
            null
        }
    }

    // ── What is it? ─────────────────────────────────────────────────────────

    private suspend fun identify(ip: String, latencyMs: Double?): LanDevice = coroutineScope {
        val address = InetAddress.getByName(ip)
        val ubiquiti = async(detailThreads) { ubiquitiDetails(address) }
        val dnsName = async(detailThreads) { runCatching { address.canonicalHostName }.getOrNull()?.takeIf { it != ip } }
        val mdnsName = async(detailThreads) { mdnsName(address, ip) }
        val netBiosName = async(detailThreads) { netBiosName(address) }
        val web = async(detailThreads) { httpBanner(address)?.let(::parseHttpBanner) }
        val ports = async(detailThreads) { identifyingPorts.filterTo(mutableSetOf()) { connects(address, it, 150) } }

        val mac = readArpTable()[ip]
        val details = ubiquiti.await() ?: web.await()
        val name = details?.name ?: mdnsName.await() ?: netBiosName.await() ?: dnsName.await()
        val vendor = details?.vendor ?: mac?.let(::macVendor)
        val type = if (ip == lan.router) DeviceType.ROUTER else details?.type ?: guessDeviceType(name, vendor, ports.await())
        LanDevice(ip, name, vendor, details?.model, details?.version, mac, latencyMs, type)
    }

    /** Sends one packet and returns the answer, or null. */
    private fun ask(address: InetAddress, port: Int, request: ByteArray, waitMs: Int): ByteArray? = try {
        DatagramSocket().use { socket ->
            socket.soTimeout = waitMs
            socket.send(DatagramPacket(request, request.size, address, port))
            val reply = DatagramPacket(ByteArray(2048), 2048)
            socket.receive(reply)
            reply.data.copyOf(reply.length)
        }
    } catch (_: IOException) {
        null
    }

    private fun ubiquitiDetails(address: InetAddress): DeviceDetails? =
        ask(address, 10001, byteArrayOf(1, 0, 0, 0), 800)?.let(::parseUbiquitiReply)

    /** Phones, Macs and TVs answer to their own name over multicast DNS even when asked directly. */
    private fun mdnsName(address: InetAddress, ip: String): String? {
        val question = dnsQuery(1, reverseDnsName(ip) ?: return null, DnsType.PTR)
        val reply = ask(address, 5353, question, 800) ?: return null
        return parseDnsReply(reply)?.names?.firstOrNull()?.removeSuffix(".local")?.takeIf { it.isNotBlank() }
    }

    private fun netBiosName(address: InetAddress): String? {
        val reply = ask(address, 137, netBiosQuestion, 600) ?: return null
        return parseNetBiosName(reply)
    }

    private fun httpBanner(address: InetAddress): String? {
        for (port in intArrayOf(80, 8080)) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(address, port), 500)
                    socket.soTimeout = 1_000
                    val request = "GET / HTTP/1.1\r\nHost: ${address.hostAddress}\r\nUser-Agent: CVToolkit/1.0\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().write(request.toByteArray())
                    val lines = socket.getInputStream().bufferedReader().lineSequence()
                    return lines.take(30).takeWhile { it.isNotEmpty() }.joinToString("\n").ifEmpty { null }
                }
            } catch (_: IOException) {
                continue
            }
        }
        return null
    }
}

/** Asks a Windows or Samba machine for its names (NBSTAT for "*"). */
private val netBiosQuestion: ByteArray =
    byteArrayOf(0x4E, 0x42, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0x20) +
        ("CK" + "A".repeat(30)).toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 0, 0x21, 0, 1)

/** First name in an NBSTAT answer: 15 characters, padded with spaces, after 57 bytes of header. */
internal fun parseNetBiosName(reply: ByteArray): String? {
    if (reply.size < 72) return null
    return String(reply, 57, 15, Charsets.US_ASCII).replace("\u0000", "").trim().ifEmpty { null }
}

/** Address → MAC of devices the phone has talked to. Empty from Android 10 on, where apps may not read it. */
private fun readArpTable(): Map<String, String> = try {
    File("/proc/net/arp").readLines().drop(1).mapNotNull { line ->
        val columns = line.split(Regex("\\s+"))
        val mac = columns.getOrNull(3)?.uppercase()
        if (mac == null || columns[2] == "0x0" || mac == "00:00:00:00:00:00") null else columns[0] to mac
    }.toMap()
} catch (_: IOException) {
    emptyMap()
}
