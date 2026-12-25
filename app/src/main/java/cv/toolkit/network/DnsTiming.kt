package cv.toolkit.network

import android.content.Context
import android.net.ConnectivityManager
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.random.Random

/** Milliseconds [server] needs to look up [domain], or null when no answer came in time. */
suspend fun timeDnsServer(server: InetAddress, domain: String, timeoutMs: Int = 2_000): Double? = try {
    closeOnCancel(open = { DatagramSocket() }, close = { it.close() }) { socket ->
        val id = Random.nextInt(0x10000)
        val question = dnsQuery(id, domain, DnsType.A)
        socket.soTimeout = timeoutMs
        socket.connect(InetSocketAddress(server, 53))
        val start = System.nanoTime()
        socket.send(DatagramPacket(question, question.size))
        // Codes above 0 mean refused or failed, which is no use to anyone however fast it came.
        if (receiveReply(socket, id).code == 0) millisSince(start) else null
    }
} catch (_: IOException) {
    null
}

/** Skips late answers to earlier questions. */
private fun receiveReply(socket: DatagramSocket, id: Int): DnsReply {
    val packet = DatagramPacket(ByteArray(1500), 1500)
    while (true) {
        socket.receive(packet)
        val reply = parseDnsReply(packet.data, packet.length)
        if (reply != null && reply.id == id) return reply
    }
}

/** The DNS server the phone uses now, as handed out by its network. */
fun currentDnsServer(context: Context): InetAddress? {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
    val servers = manager.getLinkProperties(manager.activeNetwork ?: return null)?.dnsServers.orEmpty()
    return servers.firstOrNull { it.address.size == 4 } ?: servers.firstOrNull()
}
