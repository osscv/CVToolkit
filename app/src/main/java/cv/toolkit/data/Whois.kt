package cv.toolkit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private const val IANA = "whois.iana.org"
private const val MAX_ANSWER = 512 * 1024

/** A date as the registry wrote it. [time] is null when its format isn't known. */
data class WhoisDate(val text: String, val time: Long?)

data class WhoisRecord(
    val query: String,
    val isAddress: Boolean,
    val isFound: Boolean,
    val registrar: String?,
    val created: WhoisDate?,
    val updated: WhoisDate?,
    val expires: WhoisDate?,
    val organization: String?,
    val country: String?,
    val nameServers: List<String>,
    val statuses: List<String>,
    /** Address block and network name, for IP addresses. */
    val network: String?,
    val networkName: String?,
    val origin: String?,
    val abuseContact: String?,
    val raw: String,
)

/** Looks up a domain or an IP address, asking the registry first and then the registrar for what is missing. */
suspend fun lookUpWhois(target: String): WhoisRecord {
    if (isIpAddress(target)) return lookUpAddress(target)
    val domain = withContext(Dispatchers.IO) { registrableDomain(target) }
    val tld = domain.substringAfterLast('.')
    val known = whoisServers[tld]
    val (server, answer) = try {
        val first = known ?: serverFromIana(tld)
        first to askWhois(first, domain)
    } catch (e: IOException) {
        // Registries move their servers now and then; IANA knows the current one.
        val current = if (known == null) throw e else serverFromIana(tld)
        if (current == known) throw e
        current to askWhois(current, domain)
    }
    checkLimit(answer)
    val record = parseWhois(domain, answer)
    val registrarServer = referral(answer, listOf("registrar whois server", "whois server"))
    if (!record.isFound || registrarServer == null || registrarServer == server || record.organization != null) return record
    val more = try {
        askWhois(registrarServer, domain)
    } catch (_: IOException) {
        return record
    }
    val details = parseWhois(domain, more)
    return record.copy(
        organization = details.organization,
        country = record.country ?: details.country,
        raw = "$answer\n\n$registrarServer\n\n$more",
    )
}

private suspend fun lookUpAddress(address: String): WhoisRecord {
    val server = referral(askWhois(IANA, address), listOf("refer", "whois")) ?: throw CodecException("No registry is responsible for this address.")
    val answer = askWhois(server, address)
    // Blocks that moved between regions are answered by another registry.
    val other = referral(answer, listOf("referralserver"))?.takeIf { it != server }
    val best = if (other == null) answer else try {
        askWhois(other, address)
    } catch (_: IOException) {
        answer
    }
    checkLimit(best)
    return parseWhois(address, best)
}

private suspend fun serverFromIana(tld: String): String = referral(askWhois(IANA, tld), listOf("refer", "whois"))
    ?: throw CodecException("The .$tld registry has no public WHOIS server.")

private fun checkLimit(answer: String) {
    if (answer.length < 1500 && Regex("(quota|limit) (is )?(exceeded|reached)|too many (requests|queries)", RegexOption.IGNORE_CASE).containsMatchIn(answer)) {
        throw CodecException("The registry allows only a few lookups at a time. Wait a minute and try again.")
    }
}

private suspend fun askWhois(server: String, query: String): String = withSocket(Socket()) { socket ->
    socket.connect(InetSocketAddress(server, 43), 10_000)
    socket.soTimeout = 15_000
    // The socket has to stay open for the answer, so the stream is flushed, not closed.
    socket.getOutputStream().apply {
        write((whoisQuery(server, query) + "\r\n").toByteArray())
        flush()
    }
    val bytes = socket.getInputStream().readAtMost(MAX_ANSWER) ?: throw IOException("Answer too long")
    if (bytes.isEmpty()) throw IOException("Empty answer")
    decodeUtf8OrNull(bytes) ?: String(bytes, Charsets.ISO_8859_1)
}

/** Some registries need a prefix to give the full record of exactly this name, in English. */
private fun whoisQuery(server: String, query: String): String = when (server) {
    "whois.verisign-grs.com" -> "domain $query"
    "whois.denic.de" -> "-T dn,ace $query"
    "whois.jprs.jp" -> "$query/e"
    "whois.arin.net" -> "n + $query"
    else -> query
}

fun isIpAddress(text: String): Boolean =
    text.count { it == ':' } > 1 || text.split('.').let { parts -> parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 } }

/** The part of a host name that can be registered: "www.shop.example.co.uk" → "example.co.uk". */
fun registrableDomain(host: String): String {
    val listed = try {
        "https://$host".toHttpUrlOrNull()?.topPrivateDomain()
    } catch (_: Exception) {
        // The public suffix list isn't available; the rule below covers the common cases.
        null
    }
    if (listed != null) return listed
    val labels = host.split('.')
    val hasSecondLevel = labels.size > 2 && labels.last().length == 2 &&
        labels[labels.size - 2] in setOf("co", "com", "net", "org", "gov", "edu", "ac", "or", "ne", "go", "my", "sch", "mil")
    return labels.takeLast(if (hasSecondLevel) 3 else 2).joinToString(".")
}

/** The server a WHOIS answer points to in one of [keys]. */
internal fun referral(answer: String, keys: List<String>): String? = whoisFields(answer)
    .firstOrNull { (key, value) -> key in keys && '.' in value }
    ?.second?.substringAfter("://")?.substringBefore('/')?.substringBefore(':')?.trim()?.lowercase(Locale.ROOT)
    ?.takeIf { ' ' !in it }

private val notFound = Regex(
    "no match|not found|no entries found|no data found|no object found|nothing found|no information available|" +
        "status:\\s*(free|available)|available for registration|domain is available|not registered|no such domain",
    RegexOption.IGNORE_CASE,
)

fun parseWhois(query: String, answer: String): WhoisRecord {
    val isAddress = isIpAddress(query)
    // ARIN lists the large block first and the customer's part of it last.
    val fields = whoisFields(if (isAddress) answer.substringAfterLast("# start") else answer)
    fun all(vararg keys: String) = keys.flatMap { key -> fields.filter { it.first == key }.map { it.second } }
    fun first(vararg keys: String) = all(*keys).firstOrNull { !isHidden(it) }
    fun date(vararg keys: String) = first(*keys)?.let { WhoisDate(it, parseWhoisDate(it)) }

    val registrar = first("registrar", "registrar name", "sponsoring registrar", "registrar organization")
    val created = date(
        "creation date", "created", "created on", "created date", "registered on", "registration time", "registration date",
        "domain registration date", "registered date", "registered", "regdate",
    )
    val nameServers = all("name server", "name servers", "nserver", "nameserver", "nameservers", "ns")
        .map { it.substringBefore(' ').substringBefore('\t').trimEnd('.').lowercase(Locale.ROOT) }
        .filter { '.' in it }.distinct()
    val network = first("cidr", "inetnum", "inet6num", "netrange", "route", "route6")
    return WhoisRecord(
        query = query,
        isAddress = isAddress,
        isFound = if (isAddress) network != null else registrar != null || created != null || nameServers.isNotEmpty() || !notFound.containsMatchIn(answer),
        registrar = registrar,
        created = created,
        updated = date(
            "updated date", "last updated", "last updated on", "last updated date", "last-update", "last-updated", "last modified",
            "last-modified", "updated on", "updated", "changed", "modified",
        ),
        expires = date(
            "registry expiry date", "registrar registration expiration date", "expiration date", "expiry date", "expires", "expires on",
            "expiration time", "expire date", "expiration", "paid-till", "renewal date", "free-date",
        ),
        organization = first(
            "registrant organization", "registrant organisation", "orgname", "org-name", "organization", "organisation", "owner",
            "holder", "registrant", "registrant name", "descr", "org",
        ),
        country = first("registrant country", "registrant country/economy", "country"),
        nameServers = nameServers,
        statuses = all("domain status", "status", "state", "eppstatus").map { it.substringBefore("http").trim(' ', '(', ')') }
            .filter { it.isNotEmpty() }.distinct(),
        network = network,
        networkName = first("netname"),
        origin = first("originas", "origin"),
        abuseContact = first("orgabuseemail", "abuse-mailbox", "abuse contact email", "registrar abuse contact email"),
        raw = answer.trim(),
    )
}

private fun isHidden(value: String): Boolean =
    listOf("redacted", "privacy", "not disclosed", "data protected", "withheld").any { value.contains(it, ignoreCase = true) }

/**
 * Key and value of every line, keys in lower case. Also reads "[Key] value" (Japan) and values that
 * are on the indented lines below their key (United Kingdom).
 */
internal fun whoisFields(answer: String): List<Pair<String, String>> = buildList {
    var heading: String? = null
    for (line in answer.lines()) {
        val text = line.trim()
        if (text.isEmpty()) heading = null
        if (text.isEmpty() || text[0] in "%#>") continue
        val bracket = Regex("^\\[([^]]+)]\\s*(.*)$").find(text)
        val colon = text.indexOf(':')
        // A colon with nothing after it but more text is part of a value, such as "2001:db8::".
        val isField = colon > 0 && (colon == text.length - 1 || text[colon + 1].isWhitespace())
        when {
            bracket != null -> if (bracket.groupValues[2].isNotEmpty()) add(bracket.groupValues[1].lowercase(Locale.ROOT) to bracket.groupValues[2])
            isField || (colon > 0 && heading == null && text.count { it == ':' } == 1) -> {
                val key = text.substring(0, colon).trim().trimEnd('.').lowercase(Locale.ROOT)
                val value = text.substring(colon + 1).trim()
                if (value.isEmpty()) heading = key else add(key to value)
            }
            heading != null && line[0].isWhitespace() -> add(heading to text)
        }
    }
}

private val datePatterns = listOf(
    "yyyy-MM-dd'T'HH:mm:ss" to 19,
    "yyyy-MM-dd HH:mm:ss" to 19,
    "yyyy-MM-dd" to 10,
    "yyyy/MM/dd" to 10,
    "yyyy.MM.dd" to 10,
    "dd.MM.yyyy" to 10,
    "dd-MMM-yyyy" to 11,
    "dd MMM yyyy" to 11,
    "yyyyMMdd" to 8,
)

/** Null when the format isn't one the registries are known to use. */
fun parseWhoisDate(text: String): Long? {
    val value = text.trim().removePrefix("before ").trim()
    for ((pattern, length) in datePatterns) {
        if (value.length < length) continue
        // "20260312" is a date, but the first eight digits of a longer number aren't.
        if (value.length > length && value[length].isLetterOrDigit() && value[length] != 'T' && value[length] != 'Z') continue
        val format = SimpleDateFormat(pattern, Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val position = ParsePosition(0)
        val date = format.parse(value.take(length), position)
        if (date != null && position.index == length) return date.time
    }
    return null
}

/** What a registry status means, in plain words. */
fun whoisStatusText(status: String): String = when (status.substringBefore(' ').trimEnd(',').lowercase(Locale.ROOT).replace("-", "").replace("_", "")) {
    "ok", "active", "connect", "registered", "assigned" -> "Active"
    "inactive" -> "No name servers set"
    "clienttransferprohibited", "servertransferprohibited" -> "Transfer locked"
    "clientdeleteprohibited", "serverdeleteprohibited" -> "Deletion locked"
    "clientupdateprohibited", "serverupdateprohibited" -> "Changes locked"
    "clientrenewprohibited", "serverrenewprohibited" -> "Renewal locked"
    "clienthold", "serverhold" -> "On hold, not reachable"
    "pendingdelete" -> "About to be deleted"
    "pendingtransfer" -> "Being transferred"
    "redemptionperiod" -> "Expired, can still be recovered"
    "autorenewperiod" -> "Just renewed automatically"
    "addperiod" -> "Just registered"
    else -> "Status"
}
