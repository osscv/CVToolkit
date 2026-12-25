package cv.toolkit.data

import cv.toolkit.network.connects
import cv.toolkit.network.timed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.util.Locale

/** Networks that say in their answer which of their locations served it. */
enum class EdgeNetwork(val label: String, internal val url: String) {
    CLOUDFLARE("Cloudflare", "https://www.cloudflare.com/cdn-cgi/trace"),
    CLOUDFRONT("CloudFront", "https://d1.awsstatic.com"),
    FASTLY("Fastly", "https://any.pops.fastly-analytics.com"),
    ALIBABA("Alibaba Cloud", "https://www.alibabacloud.com"),
}

data class CdnEdge(val code: String, val place: String?)

/** The location of [network] that serves this phone, or null when the answer doesn't say. */
suspend fun findEdge(network: EdgeNetwork): CdnEdge? {
    val request = Request.Builder().url(network.url).header("User-Agent", "CVToolkit/1.0")
    if (network != EdgeNetwork.CLOUDFLARE) request.head()
    return webClient.await(request.build()) { response ->
        when (network) {
            EdgeNetwork.CLOUDFLARE -> cloudflareEdge(response.readBody(8 * 1024).text.orEmpty())
            EdgeNetwork.CLOUDFRONT -> response.header("X-Amz-Cf-Pop")?.let(::airportEdge)
            EdgeNetwork.FASTLY -> response.header("X-Served-By")?.let { airportEdge(it.substringAfterLast('-')) }
            EdgeNetwork.ALIBABA -> response.header("Via")?.let(::alibabaEdge)
        }
    }
}

internal fun cloudflareEdge(trace: String): CdnEdge? =
    trace.lines().firstOrNull { it.startsWith("colo=") }?.substringAfter('=')?.trim()?.takeIf { it.isNotEmpty() }?.let(::airportEdge)

/** Codes start with the airport next to the location: "KUL50-P2". */
internal fun airportEdge(code: String): CdnEdge? {
    val name = code.trim().uppercase(Locale.ROOT)
    return if (name.length < 3) null else CdnEdge(name, airportPlaces[name.take(3)])
}

/** "ens-cache11.l2my1[10,0], ens-cache4.my8[0,0]": the last cache is the one the phone talked to. */
internal fun alibabaEdge(via: String): CdnEdge? {
    val code = Regex("cache\\d+\\.(?:l2)?([a-z]{2})[a-z]*\\d*").findAll(via).lastOrNull() ?: return null
    val country = Locale.Builder().setRegion(code.groupValues[1]).build().getDisplayCountry(Locale.ENGLISH)
    return CdnEdge(code.value.substringAfter('.').uppercase(Locale.ROOT), country.takeIf { it.length > 2 })
}

/** Fastest of [tries] TCP handshakes in milliseconds, or null when the server can't be reached. */
suspend fun connectMillis(host: String, tries: Int): Double? = withContext(Dispatchers.IO) {
    val address = try {
        InetAddress.getByName(host)
    } catch (_: IOException) {
        return@withContext null
    }
    var best: Double? = null
    repeat(tries) {
        ensureActive()
        val time = timed { connects(address, 443, 3_000) } ?: return@withContext best
        best = minOf(best ?: time, time)
    }
    best
}

private val airportPlaces = mapOf(
    "KUL" to "Kuala Lumpur, Malaysia", "JHB" to "Johor Bahru, Malaysia", "PEN" to "Penang, Malaysia", "SIN" to "Singapore", "QPG" to "Singapore",
    "HKG" to "Hong Kong", "TPE" to "Taipei, Taiwan", "NRT" to "Tokyo, Japan", "HND" to "Tokyo, Japan", "KIX" to "Osaka, Japan", "ITM" to "Osaka, Japan",
    "ICN" to "Seoul, South Korea", "BKK" to "Bangkok, Thailand", "MNL" to "Manila, Philippines", "CGK" to "Jakarta, Indonesia", "SGN" to "Ho Chi Minh City, Vietnam",
    "HAN" to "Hanoi, Vietnam", "BOM" to "Mumbai, India", "DEL" to "Delhi, India", "MAA" to "Chennai, India", "BLR" to "Bengaluru, India", "HYD" to "Hyderabad, India",
    "CCU" to "Kolkata, India", "SYD" to "Sydney, Australia", "MEL" to "Melbourne, Australia", "BNE" to "Brisbane, Australia", "PER" to "Perth, Australia",
    "AKL" to "Auckland, New Zealand", "DXB" to "Dubai, UAE", "FJR" to "Fujairah, UAE", "BAH" to "Manama, Bahrain", "DOH" to "Doha, Qatar",
    "TLV" to "Tel Aviv, Israel", "CAI" to "Cairo, Egypt", "JNB" to "Johannesburg, South Africa", "CPT" to "Cape Town, South Africa", "NBO" to "Nairobi, Kenya",
    "LHR" to "London, UK", "LCY" to "London, UK", "LON" to "London, UK", "MAN" to "Manchester, UK", "DUB" to "Dublin, Ireland", "CDG" to "Paris, France",
    "PAR" to "Paris, France", "MRS" to "Marseille, France", "FRA" to "Frankfurt, Germany", "MUC" to "Munich, Germany", "HAM" to "Hamburg, Germany",
    "TXL" to "Berlin, Germany", "DUS" to "Düsseldorf, Germany", "AMS" to "Amsterdam, Netherlands", "BRU" to "Brussels, Belgium", "MAD" to "Madrid, Spain",
    "BCN" to "Barcelona, Spain", "LIS" to "Lisbon, Portugal", "MXP" to "Milan, Italy", "FCO" to "Rome, Italy", "ARN" to "Stockholm, Sweden",
    "CPH" to "Copenhagen, Denmark", "OSL" to "Oslo, Norway", "HEL" to "Helsinki, Finland", "ZRH" to "Zurich, Switzerland", "VIE" to "Vienna, Austria",
    "WAW" to "Warsaw, Poland", "PRG" to "Prague, Czechia", "BUD" to "Budapest, Hungary", "ATH" to "Athens, Greece", "SOF" to "Sofia, Bulgaria",
    "OTP" to "Bucharest, Romania", "IST" to "Istanbul, Türkiye", "IAD" to "Virginia, USA", "BOS" to "Boston, USA", "EWR" to "Newark, USA", "JFK" to "New York, USA",
    "LGA" to "New York, USA", "PHL" to "Philadelphia, USA", "ATL" to "Atlanta, USA", "MIA" to "Miami, USA", "ORD" to "Chicago, USA", "CHI" to "Chicago, USA",
    "DFW" to "Dallas, USA", "IAH" to "Houston, USA", "DEN" to "Denver, USA", "PHX" to "Phoenix, USA", "LAX" to "Los Angeles, USA", "BUR" to "Los Angeles, USA",
    "SFO" to "San Francisco, USA", "SJC" to "San Jose, USA", "PAO" to "Palo Alto, USA", "SEA" to "Seattle, USA", "BFI" to "Seattle, USA", "HIO" to "Portland, USA",
    "YVR" to "Vancouver, Canada", "YYZ" to "Toronto, Canada", "YUL" to "Montreal, Canada", "GRU" to "São Paulo, Brazil", "GIG" to "Rio de Janeiro, Brazil",
    "SCL" to "Santiago, Chile", "BOG" to "Bogotá, Colombia", "LIM" to "Lima, Peru", "EZE" to "Buenos Aires, Argentina", "MEX" to "Mexico City, Mexico",
    "QRO" to "Querétaro, Mexico",
)
