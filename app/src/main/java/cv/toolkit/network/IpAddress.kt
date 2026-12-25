package cv.toolkit.network

/** The host in whatever was typed or pasted: "https://me@example.com:8443/path" → "example.com". */
fun hostOf(input: String): String {
    val authority = input.trim().substringAfter("://").substringBefore('/').substringBefore('?')
        .substringBefore('#').substringAfterLast('@')
    if (authority.startsWith("[")) return authority.drop(1).substringBefore(']')
    // More than one colon is an IPv6 address, not a port.
    return if (authority.count { it == ':' } == 1) authority.substringBefore(':') else authority
}

/** "192.168.1.10" as a number, or null when it is not an IPv4 address. */
fun ipv4ToLong(text: String): Long? {
    val parts = text.split('.')
    if (parts.size != 4) return null
    return parts.fold(0L) { value, part ->
        if (part.length !in 1..3 || !part.all { it in '0'..'9' }) return null
        val octet = part.toLong()
        if (octet > 255) return null
        (value shl 8) or octet
    }
}

fun longToIpv4(value: Long): String = listOf(24, 16, 8, 0).joinToString(".") { "${(value shr it) and 0xFF}" }

/** The 4 or 16 bytes of an address, or null when [text] is a name. Never asks the network. */
fun parseIpAddress(text: String): ByteArray? {
    ipv4ToLong(text)?.let { value -> return ByteArray(4) { i -> (value shr (24 - 8 * i)).toByte() } }
    val address = text.substringBefore('%')
    if (address.count { it == ':' } < 2) return null
    val halves = address.split("::")
    if (halves.size > 2) return null
    val head = ipv6Groups(halves[0]) ?: return null
    val tail = if (halves.size == 2) ipv6Groups(halves[1]) ?: return null else emptyList()
    val missing = 8 - head.size - tail.size
    val complete = if (halves.size == 2) missing >= 1 else missing == 0
    if (!complete) return null
    val groups = head + List(missing) { 0 } + tail
    return ByteArray(16) { i -> (groups[i / 2] shr (if (i % 2 == 0) 8 else 0)).toByte() }
}

private fun ipv6Groups(part: String): List<Int>? {
    if (part.isEmpty()) return emptyList()
    val words = part.split(':')
    val groups = mutableListOf<Int>()
    words.forEachIndexed { i, word ->
        if ('.' in word) {
            // "::ffff:192.168.1.1": an IPv4 address may stand for the last two groups.
            val value = (if (i == words.lastIndex) ipv4ToLong(word) else null) ?: return null
            groups += (value shr 16).toInt()
            groups += (value and 0xFFFF).toInt()
        } else {
            if (word.length !in 1..4 || !word.all { it.isLetterOrDigit() }) return null
            groups += word.toIntOrNull(16) ?: return null
        }
    }
    return groups
}

/** Name to ask for a reverse (PTR) lookup, or null when [ip] is not an address. */
fun reverseDnsName(ip: String): String? {
    val bytes = parseIpAddress(ip) ?: return null
    return if (bytes.size == 4) {
        bytes.reversed().joinToString(".", postfix = ".in-addr.arpa") { "${it.toInt() and 0xFF}" }
    } else {
        bytes.reversed().joinToString(".", postfix = ".ip6.arpa") { byte ->
            val value = byte.toInt() and 0xFF
            "${(value and 0xF).toString(16)}.${(value shr 4).toString(16)}"
        }
    }
}

/** What an address is for: "Private (10.0.0.0/8)", "Loopback", "Public". Null when [ip] is not an address. */
fun addressScope(ip: String): String? {
    val bytes = parseIpAddress(ip) ?: return null
    if (bytes.size == 4) return Subnet(ipv4ToLong(ip) ?: return null, 32).scope
    val first = bytes[0].toInt() and 0xFF
    val second = bytes[1].toInt() and 0xFF
    val leading = bytes.dropLast(1).all { it.toInt() == 0 }
    return when {
        leading && bytes.last().toInt() == 1 -> "Loopback"
        leading && bytes.last().toInt() == 0 -> "Unspecified"
        first == 0xFF -> "Multicast"
        first == 0xFE && second and 0xC0 == 0x80 -> "Link-local"
        first and 0xFE == 0xFC -> "Private (fc00::/7)"
        first == 0x20 && second == 0x01 && bytes[2].toInt() == 0x0D && bytes[3].toInt() == 0xB8.toByte().toInt() -> "Documentation"
        else -> "Public"
    }
}
