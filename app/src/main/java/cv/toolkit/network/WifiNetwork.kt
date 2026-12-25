package cv.toolkit.network

import kotlin.math.abs
import kotlin.math.pow

/** One access point. [level] is its signal in dBm: -30 is right next to it, -90 is barely there. */
data class WifiNetwork(val ssid: String, val bssid: String, val level: Int, val frequency: Int, val capabilities: String) {
    val name: String get() = ssid.ifEmpty { "Hidden network" }
    val channel: Int get() = wifiChannel(frequency)
    val band: WifiBand? get() = wifiBand(frequency)
    val security: String get() = wifiSecurity(capabilities)
}

enum class WifiBand(val label: String) { GHZ_2("2.4 GHz"), GHZ_5("5 GHz"), GHZ_6("6 GHz") }

fun wifiBand(frequency: Int): WifiBand? = when (frequency) {
    in 2400..2500 -> WifiBand.GHZ_2
    in 5150..5900 -> WifiBand.GHZ_5
    in 5925..7125 -> WifiBand.GHZ_6
    else -> null
}

/** Channel number for a frequency in MHz, or 0 when it is outside the Wi-Fi bands. */
fun wifiChannel(frequency: Int): Int = when (wifiBand(frequency)) {
    WifiBand.GHZ_2 -> if (frequency == 2484) 14 else (frequency - 2407) / 5
    WifiBand.GHZ_5 -> (frequency - 5000) / 5
    WifiBand.GHZ_6 -> if (frequency == 5935) 2 else (frequency - 5950) / 5
    null -> 0
}

fun signalWord(level: Int): String = when {
    level >= -50 -> "Excellent"
    level >= -60 -> "Good"
    level >= -70 -> "Fair"
    else -> "Weak"
}

fun signalQuality(level: Int): Quality = when {
    level >= -60 -> Quality.GOOD
    level >= -70 -> Quality.FAIR
    else -> Quality.POOR
}

/** 0 at -100 dBm, 1 at -40 dBm and closer. */
fun signalShare(level: Int): Float = ((level + 100) / 60f).coerceIn(0f, 1f)

/** Reads flags like "[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS]". */
fun wifiSecurity(capabilities: String): String {
    val flags = capabilities.uppercase()
    return when {
        "EAP" in flags -> if ("SUITE" in flags || "WPA3" in flags) "WPA3 Enterprise" else "WPA Enterprise"
        "SAE" in flags -> if ("PSK" in flags) "WPA2 and WPA3" else "WPA3"
        "OWE" in flags -> "Open, encrypted"
        "WPA2" in flags || "RSN" in flags -> "WPA2"
        "WPA" in flags -> "WPA, outdated"
        "WEP" in flags -> "WEP, unsafe"
        else -> "Open"
    }
}

/** How many networks use each channel of a band, in channel order. */
fun channelUse(networks: List<WifiNetwork>, band: WifiBand): List<Pair<Int, Int>> =
    networks.filter { it.band == band }.groupingBy { it.channel }.eachCount().toList().sortedBy { (channel, _) -> channel }

/**
 * The channel with the least competing signal. On 2.4 GHz only 1, 6 and 11 stay out of each
 * other's way, and a network disturbs everything closer than five channels. Null for 6 GHz, where
 * routers choose well by themselves.
 */
fun quietestChannel(networks: List<WifiNetwork>, band: WifiBand): Int? {
    val (candidates, reach) = when (band) {
        WifiBand.GHZ_2 -> listOf(1, 6, 11) to 4
        // Channels every country allows, without the ones shared with radar.
        WifiBand.GHZ_5 -> listOf(36, 40, 44, 48) to 0
        WifiBand.GHZ_6 -> return null
    }
    val rivals = networks.filter { it.band == band }
    return candidates.minByOrNull { channel ->
        rivals.filter { abs(it.channel - channel) <= reach }.sumOf { 10.0.pow(it.level / 10.0) }
    }
}
