package cv.toolkit.network

/** Everything that follows from an IPv4 address and a prefix length. */
data class Subnet(val address: Long, val prefix: Int) {
    val mask: Long = prefixMask(prefix)
    val wildcard: Long = mask.inv() and 0xFFFFFFFFL
    val network: Long = address and mask
    val broadcast: Long = network or wildcard
    val totalAddresses: Long = wildcard + 1

    /** A /31 joins two routers and a /32 is one host, so neither gives up a network or broadcast address. */
    val usableHosts: Long = if (prefix >= 31) totalAddresses else totalAddresses - 2
    val firstHost: Long = if (prefix >= 31) network else network + 1
    val lastHost: Long = if (prefix >= 31) broadcast else broadcast - 1

    val cidr: String get() = "${longToIpv4(network)}/$prefix"

    val addressClass: String
        get() = when ((address shr 24).toInt()) {
            in 0..127 -> "A"
            in 128..191 -> "B"
            in 192..223 -> "C"
            in 224..239 -> "D (multicast)"
            else -> "E (reserved)"
        }

    /** What the address may be used for, with the block that says so. */
    val scope: String get() = specialBlocks.firstOrNull { (block, _) -> address in block }?.second ?: "Public"

    operator fun contains(other: Long): Boolean = other and mask == network
}

/** Mask of a prefix length; /0 is all zeros. */
fun prefixMask(prefix: Int): Long = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL

private val specialBlocks: List<Pair<Subnet, String>> = listOf(
    "10.0.0.0/8" to "Private",
    "172.16.0.0/12" to "Private",
    "192.168.0.0/16" to "Private",
    "100.64.0.0/10" to "Shared by carriers",
    "127.0.0.0/8" to "Loopback",
    "169.254.0.0/16" to "Link-local",
    "0.0.0.0/8" to "This network",
    "192.0.2.0/24" to "Documentation",
    "198.51.100.0/24" to "Documentation",
    "203.0.113.0/24" to "Documentation",
    "198.18.0.0/15" to "Benchmark tests",
    "224.0.0.0/4" to "Multicast",
    "240.0.0.0/4" to "Reserved",
).map { (block, use) ->
    val (address, prefix) = block.split('/')
    Subnet(ipv4ToLong(address)!!, prefix.toInt()) to "$use ($block)"
}

/** "255.255.255.0" → 24; null when it is not a mask. */
fun maskToPrefix(mask: String): Int? {
    val value = ipv4ToLong(mask) ?: return null
    return (0..32).firstOrNull { prefixMask(it) == value }
}

/** "11000000.10101000.00000001.00000000" */
fun ipv4ToBinary(value: Long): String =
    longToIpv4(value).split('.').joinToString(".") { it.toInt().toString(2).padStart(8, '0') }
