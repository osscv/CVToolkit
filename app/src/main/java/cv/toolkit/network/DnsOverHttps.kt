package cv.toolkit.network

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import cv.toolkit.data.OpenData
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

data class DnsRecord(val type: String, val value: String, val ttlSeconds: Long? = null)

/** [status] is the DNS result code: 0 for success, 3 when the name does not exist. */
data class DnsAnswer(val status: Int, val records: List<DnsRecord>) {
    val nameExists: Boolean get() = status != 3
}

/** Asks Google Public DNS over HTTPS, which works whatever the phone's own DNS server filters. */
suspend fun queryDns(name: String, type: String): DnsAnswer {
    val url = "https://dns.google/resolve".toHttpUrl().newBuilder()
        .addQueryParameter("name", name)
        .addQueryParameter("type", type)
        .build()
    return OpenData.fetch(Request.Builder().url(url).build()) { parseDnsAnswer(it.body.string()) }
}

private val recordTypes = mapOf(
    1 to "A", 2 to "NS", 5 to "CNAME", 6 to "SOA", 12 to "PTR", 15 to "MX", 16 to "TXT", 28 to "AAAA", 33 to "SRV", 257 to "CAA",
)

/**
 * Reads the JSON answer. Each record keeps its own type: asking for the A records of an alias also
 * returns the CNAME on the way there.
 */
internal fun parseDnsAnswer(json: String): DnsAnswer {
    val root = JsonParser.parseString(json) as? JsonObject ?: throw JsonParseException("Not a DNS answer")
    val records = root.getAsJsonArray("Answer")?.mapNotNull { element ->
        val answer = element as? JsonObject ?: return@mapNotNull null
        val type = recordTypes[answer.get("type")?.asInt] ?: return@mapNotNull null
        val value = answer.get("data")?.asString?.removeSurrounding("\"")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        DnsRecord(type, value, answer.get("TTL")?.asLong)
    }.orEmpty()
    return DnsAnswer(root.get("Status")?.asInt ?: 0, records)
}
