package cv.toolkit.network

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import cv.toolkit.data.Company
import cv.toolkit.data.Connection
import cv.toolkit.data.Continent
import cv.toolkit.data.Country
import cv.toolkit.data.IpInfo
import cv.toolkit.data.Location
import cv.toolkit.data.OpenData
import cv.toolkit.data.Region
import cv.toolkit.data.Security
import cv.toolkit.data.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException

/** A failed lookup, worded for the user. */
class IpLookupException(message: String) : IOException(message)

/** Client for ipinfo.dkly.net. The full answer needs the app's key; without it a shorter one is used. */
object IpLookup {
    private const val BASE_URL = "https://ipinfo.dkly.net"
    private const val API_KEY = "85048f15d8349252d7ec19da71cae9ab7f9177fac57cda34854acee52b916dc9"
    private const val IPV4_URL = "https://ipv4-check-perf.radar.cloudflare.com/"
    private const val IPV6_URL = "https://ipv6-check-perf.radar.cloudflare.com/"

    /** This phone's public addresses: IPv4 first, then IPv6. Empty when neither could be found. */
    suspend fun myAddresses(): List<String> = coroutineScope {
        listOf(IPV4_URL, IPV6_URL).map { url -> async { publicAddress(url) } }.mapNotNull { it.await() }.distinct()
    }

    private suspend fun publicAddress(url: String): String? = try {
        OpenData.fetch(Request.Builder().url(url).build()) { response ->
            JsonParser.parseString(response.body.string()).asJsonObject.text("ip_address")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // Most networks have only one of the two.
    }

    /** The address behind [input], which may already be one. */
    suspend fun resolve(input: String): String {
        val host = input.trim().removePrefix("[").removeSuffix("]")
        if (isIpAddress(host)) return host
        return withContext(Dispatchers.IO) {
            try {
                InetAddress.getByName(host).hostAddress ?: throw UnknownHostException(host)
            } catch (_: UnknownHostException) {
                throw IpLookupException("Can't find an address for “$host”. Check the spelling and your connection.")
            }
        }
    }

    suspend fun find(ip: String): IpInfo {
        val url = "$BASE_URL/api/".toHttpUrl().newBuilder().addQueryParameter("ip", ip).build()
        val body = OpenData.fetch(Request.Builder().url(url).header("X-API-Key", API_KEY).build(), requireSuccess = false) {
            it.body.string()
        }
        val answer = parseObject(body)
        return when (val code = answer?.text("code")) {
            null -> answer?.takeIf { it.has("ip") }?.let { OpenData.gson.fromJson(it, IpInfo::class.java) } ?: findShort(ip)
            "BOGON_IP", "INVALID_IP" -> throw IpLookupException(lookupError(code, ip))
            else -> findShort(ip) // Key, quota or server trouble.
        }
    }

    private suspend fun findShort(ip: String): IpInfo {
        val url = BASE_URL.toHttpUrl().newBuilder().addPathSegment(ip).addPathSegment("json").build()
        val body = OpenData.fetch(Request.Builder().url(url).build(), requireSuccess = false) { it.body.string() }
        return parseShortAnswer(parseObject(body) ?: throw JsonParseException("Not JSON"), ip)
    }

    private fun parseObject(body: String): JsonObject? =
        runCatching { JsonParser.parseString(body).takeIf { it.isJsonObject }?.asJsonObject }.getOrNull()
}

internal fun isIpAddress(text: String): Boolean {
    if (':' in text) return text.count { it == ':' } >= 2 && text.all { it in "0123456789abcdefABCDEF:." }
    val parts = text.split('.')
    return parts.size == 4 && parts.all { part -> part.length in 1..3 && part.all(Char::isDigit) && part.toInt() <= 255 }
}

internal fun lookupError(code: String?, ip: String): String = when (code) {
    "BOGON_IP" -> "$ip is a private or reserved address. It is used inside networks, so it has no public location."
    "INVALID_IP" -> "“$ip” is not a valid IP address."
    "RATE_LIMIT_EXCEEDED", "QUOTA_EXCEEDED" -> "Too many lookups right now. Wait a minute and try again."
    else -> "The lookup service could not answer. Try again later."
}

/** Reads the keyless answer, which is flat and has fewer fields, into the same model as the full one. */
internal fun parseShortAnswer(json: JsonObject, ip: String): IpInfo {
    if (json.flag("bogon") == true) throw IpLookupException(lookupError("BOGON_IP", ip))
    json.get("error")?.let { error ->
        val code = if (error.isJsonObject) error.asJsonObject.text("code") else null
        throw IpLookupException(lookupError(code?.uppercase(), ip))
    }
    val address = json.text("ip") ?: throw JsonParseException("No address in the answer")
    val security = json.get("security")?.takeIf { it.isJsonObject }?.asJsonObject
    return IpInfo(
        ip = address,
        type = if (':' in address) "IPv6" else "IPv4",
        hostname = json.text("hostname"),
        company = json.text("org")?.let { Company(name = it) },
        location = Location(
            continent = json.text("continent")?.let { Continent(name = it) },
            country = Country(code = json.text("country_code"), name = json.text("country")),
            region = json.text("region")?.let { Region(name = it) },
            city = json.text("city"),
            postal = json.text("postal"),
            latitude = json.text("latitude")?.toDoubleOrNull(),
            longitude = json.text("longitude")?.toDoubleOrNull(),
        ),
        timeZone = json.text("timezone")?.let { TimeZone(id = it) },
        connection = Connection(
            asn = json.text("asn")?.filter(Char::isDigit)?.toLongOrNull(),
            organization = json.text("org"),
            route = json.text("route"),
            type = json.text("connection_type"),
        ),
        security = security?.let {
            Security(isVpn = it.flag("vpn"), isProxy = it.flag("proxy"), isTor = it.flag("tor"), isCloudProvider = it.flag("hosting"))
        },
    )
}

private fun JsonObject.text(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }

private fun JsonObject.flag(name: String): Boolean? =
    get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
