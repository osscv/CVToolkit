package cv.toolkit.network

/** What usually listens on a port. A guess from the number, not proof of what is running. */
data class PortService(val name: String, val description: String)

fun portService(port: Int): PortService? = services[port]

private val services: Map<Int, PortService> = mapOf(
    20 to PortService("FTP data", "File transfer"),
    21 to PortService("FTP", "File transfer, not encrypted"),
    22 to PortService("SSH", "Remote terminal and SFTP"),
    23 to PortService("Telnet", "Remote terminal, not encrypted"),
    25 to PortService("SMTP", "Mail between servers"),
    53 to PortService("DNS", "Name lookups"),
    67 to PortService("DHCP", "Hands out IP addresses"),
    80 to PortService("HTTP", "Website, not encrypted"),
    88 to PortService("Kerberos", "Windows domain sign-in"),
    110 to PortService("POP3", "Mail download, not encrypted"),
    111 to PortService("RPC", "Unix service directory"),
    119 to PortService("NNTP", "Newsgroups"),
    123 to PortService("NTP", "Clock synchronisation"),
    135 to PortService("MS RPC", "Windows service directory"),
    139 to PortService("NetBIOS", "Windows file sharing, old"),
    143 to PortService("IMAP", "Mail, not encrypted"),
    161 to PortService("SNMP", "Network device monitoring"),
    389 to PortService("LDAP", "Directory of users"),
    443 to PortService("HTTPS", "Website"),
    445 to PortService("SMB", "Windows file sharing"),
    465 to PortService("SMTPS", "Mail sending"),
    515 to PortService("LPD", "Printer, old"),
    548 to PortService("AFP", "Apple file sharing"),
    554 to PortService("RTSP", "Camera or video stream"),
    587 to PortService("SMTP submission", "Mail sending"),
    631 to PortService("IPP", "Printer"),
    636 to PortService("LDAPS", "Directory of users"),
    853 to PortService("DNS over TLS", "Encrypted name lookups"),
    873 to PortService("rsync", "File synchronisation"),
    993 to PortService("IMAPS", "Mail"),
    995 to PortService("POP3S", "Mail download"),
    1080 to PortService("SOCKS", "Proxy"),
    1194 to PortService("OpenVPN", "VPN"),
    1433 to PortService("SQL Server", "Microsoft database"),
    1521 to PortService("Oracle", "Oracle database"),
    1723 to PortService("PPTP", "VPN, old and unsafe"),
    1883 to PortService("MQTT", "Smart home messages"),
    2049 to PortService("NFS", "Unix file sharing"),
    2375 to PortService("Docker", "Container control, not encrypted"),
    3000 to PortService("Web app", "Often a development server"),
    3128 to PortService("Squid", "Web proxy"),
    3306 to PortService("MySQL", "MySQL or MariaDB database"),
    3389 to PortService("RDP", "Windows remote desktop"),
    5000 to PortService("UPnP", "Synology or AirPlay"),
    5001 to PortService("Synology", "NAS admin page"),
    5060 to PortService("SIP", "Internet calls"),
    5222 to PortService("XMPP", "Chat and push messages"),
    5432 to PortService("PostgreSQL", "PostgreSQL database"),
    5555 to PortService("ADB", "Android debugging"),
    5672 to PortService("AMQP", "Message queue"),
    5900 to PortService("VNC", "Remote desktop"),
    5901 to PortService("VNC", "Remote desktop, second screen"),
    6379 to PortService("Redis", "In-memory database"),
    6443 to PortService("Kubernetes", "Cluster control"),
    7000 to PortService("AirPlay", "Apple screen and sound"),
    8000 to PortService("HTTP", "Website, other port"),
    8080 to PortService("HTTP", "Website or proxy, other port"),
    8291 to PortService("Winbox", "MikroTik admin"),
    8443 to PortService("HTTPS", "Website, other port"),
    8883 to PortService("MQTT", "Smart home messages, encrypted"),
    9000 to PortService("Web app", "Often Portainer or PHP"),
    9090 to PortService("Web app", "Often Prometheus or Cockpit"),
    9100 to PortService("JetDirect", "Printer"),
    9200 to PortService("Elasticsearch", "Search database"),
    10001 to PortService("Ubiquiti", "Device discovery"),
    11211 to PortService("Memcached", "Memory cache"),
    27017 to PortService("MongoDB", "MongoDB database"),
    32400 to PortService("Plex", "Media server"),
    51820 to PortService("WireGuard", "VPN"),
    62078 to PortService("iPhone sync", "iPhone or iPad"),
)

/** Addresses from [from] to [to], or null when either is not IPv4 or the order is wrong. */
fun ipv4Range(from: String, to: String): LongRange? {
    val first = ipv4ToLong(from) ?: return null
    // The end may be written as just the last number: "192.168.1.1" to "50".
    val last = ipv4ToLong(to) ?: ipv4ToLong("${from.substringBeforeLast('.')}.$to") ?: return null
    return if (last >= first) first..last else null
}

/** "22, 80, 8000-8100" as a sorted list, or null when something in it is not a port from 1 to 65535. */
fun parsePorts(text: String): List<Int>? {
    val ports = sortedSetOf<Int>()
    for (part in text.split(',', ';', ' ').filter { it.isNotBlank() }) {
        val ends = part.split('-', '–').map { it.toIntOrNull()?.takeIf { port -> port in 1..65535 } ?: return null }
        if (ends.size > 2 || ends.last() < ends.first()) return null
        ports += ends.first()..ends.last()
    }
    return ports.toList().ifEmpty { null }
}
