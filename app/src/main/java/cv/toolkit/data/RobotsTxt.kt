package cv.toolkit.data

import okhttp3.HttpUrl
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

/** One Allow or Disallow line. An empty Disallow blocks nothing. */
data class RobotsRule(val isAllow: Boolean, val path: String)

/** The rules under one or more User-agent lines. */
data class RobotsGroup(val agents: List<String>, val rules: List<RobotsRule>, val crawlDelay: String?)

data class RobotsFile(val groups: List<RobotsGroup>, val sitemaps: List<String>, val host: String?) {
    val hasRules: Boolean get() = groups.any { group -> group.rules.any { it.path.isNotEmpty() } }
}

data class RobotsDecision(
    val isAllowed: Boolean,
    /** The line that decided, or null when none applies and the path is allowed. */
    val rule: RobotsRule?,
    /** The User-agent the bot follows, or null when the file has no rules for it. */
    val agent: String?,
)

/** Reads the file the way RFC 9309 describes and Google's own parser does. */
fun parseRobots(text: String): RobotsFile {
    val groups = mutableListOf<RobotsGroup>()
    val sitemaps = mutableListOf<String>()
    var host: String? = null
    var agents = mutableListOf<String>()
    var rules = mutableListOf<RobotsRule>()
    var delay: String? = null
    var hasLines = false
    fun close() {
        if (agents.isNotEmpty()) groups += RobotsGroup(agents, rules, delay)
        agents = mutableListOf()
        rules = mutableListOf()
        delay = null
        hasLines = false
    }
    for (raw in text.removePrefix("\uFEFF").lines()) {
        val line = raw.substringBefore('#').trim()
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        val value = line.substring(colon + 1).trim()
        when (line.substring(0, colon).trim().lowercase(Locale.ROOT)) {
            // Several User-agent lines in a row share the rules that follow them.
            "user-agent" -> {
                if (hasLines) close()
                if (value.isNotEmpty()) agents += value
            }
            "allow" -> {
                hasLines = true
                if (value.isNotEmpty()) rules += RobotsRule(true, value)
            }
            "disallow" -> {
                hasLines = true
                rules += RobotsRule(false, value)
            }
            "crawl-delay" -> {
                hasLines = true
                delay = value.takeIf { it.toDoubleOrNull() != null } ?: delay
            }
            "sitemap" -> if (value.isNotEmpty()) sitemaps += value
            "host" -> if (value.isNotEmpty()) host = value
        }
    }
    close()
    return RobotsFile(groups, sitemaps.distinct(), host)
}

/** The sitemap addresses named in a robots.txt. */
fun sitemapsIn(robots: String): List<String> = parseRobots(robots).sitemaps

/** Whether [bot], such as "Googlebot", may fetch [path]. The longest matching rule wins; Allow wins a tie. */
fun RobotsFile.check(bot: String, path: String): RobotsDecision {
    val name = bot.lowercase(Locale.ROOT)
    fun token(agent: String) = agent.substringBefore('/').trim().lowercase(Locale.ROOT)
    // "Googlebot-News" follows its own group, or the one for "Googlebot" when there is none.
    val agent = groups.flatMap { it.agents }.map(::token).filter { it.isNotEmpty() && (it == name || name.startsWith("$it-")) }.maxByOrNull { it.length }
        ?: "*".takeIf { groups.any { group -> group.agents.any { token(it) == "*" } } }
        ?: return RobotsDecision(true, null, null)
    if (path == "/robots.txt") return RobotsDecision(true, null, agent)
    val target = encodePath(path)
    val rule = groups.filter { group -> group.agents.any { token(it) == agent } }.flatMap { it.rules }
        .filter { it.path.isNotEmpty() && matchesRobotsPath(encodePath(it.path), target) }
        .maxWithOrNull(compareBy<RobotsRule>({ encodePath(it.path).length }, { it.isAllow }))
    return RobotsDecision(rule?.isAllow ?: true, rule, agent)
}

/** [rule] matches from the start of the path; * stands for anything and a final $ for the end. */
internal fun matchesRobotsPath(rule: String, path: String): Boolean {
    val mustEnd = rule.endsWith("$")
    val parts = rule.removeSuffix("$").split('*')
    if (!path.startsWith(parts[0])) return false
    var at = parts[0].length
    for (index in 1 until parts.size) {
        val part = parts[index]
        if (mustEnd && index == parts.lastIndex) return path.length - part.length >= at && path.endsWith(part)
        at = path.indexOf(part, at).takeIf { it >= 0 }?.plus(part.length) ?: return false
    }
    return !mustEnd || at == path.length
}

/** Letters outside ASCII as %XX, and existing escapes in capitals, so that both spellings match. */
private fun encodePath(path: String): String = buildString {
    val bytes = path.toByteArray()
    var index = 0
    while (index < bytes.size) {
        val byte = bytes[index].toInt() and 0xFF
        when {
            byte > 0x7E || byte <= 0x20 -> append('%').append(byte.toString(16).uppercase(Locale.ROOT).padStart(2, '0'))
            byte == '%'.code && index + 2 < bytes.size -> {
                append(String(bytes, index, 3, Charsets.ISO_8859_1).uppercase(Locale.ROOT))
                index += 2
            }
            else -> append(byte.toChar())
        }
        index++
    }
}

/** A rule as a path that can be opened, or null when its wildcards stand for something unknown. */
fun robotsRuleAsPath(rule: String): String? = rule.removeSuffix("$").removeSuffix("*").takeIf { it.startsWith("/") && '*' !in it }

// ─── Visiting a site as a bot ───────────────────────────────────────────────

data class WebBot(val name: String, val userAgent: String)

val webBots = listOf(
    WebBot("Googlebot", "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)"),
    WebBot("Bingbot", "Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm)"),
    WebBot("curl", "curl/8.4.0"),
    WebBot("Postman", "PostmanRuntime/7.36.0"),
)

private const val BROWSER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

/** What one visit to a page gave. [code] is null when there was no answer. */
data class PageVisit(
    val code: Int?,
    val status: String,
    val millis: Long,
    val size: Int = 0,
    val type: String? = null,
    val finalUrl: String = "",
) {
    val isReachable: Boolean get() = code in 200..299
}

/** Visits [url] as [bot], or as an ordinary browser when it is null. */
suspend fun visitPage(url: HttpUrl, bot: WebBot?): PageVisit {
    val request = Request.Builder().url(url).header("User-Agent", bot?.userAgent ?: BROWSER_AGENT).build()
    val start = System.nanoTime()
    fun millis() = (System.nanoTime() - start) / 1_000_000
    return try {
        webClient.await(request) { response ->
            val time = millis()
            PageVisit(
                code = response.code,
                status = statusText(response.code, response.message),
                millis = time,
                size = response.readBody(2 * 1024 * 1024).bytes.size,
                type = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT),
                finalUrl = response.request.url.toString(),
            )
        }
    } catch (e: IOException) {
        PageVisit(null, describeWebError(e), millis())
    }
}

/**
 * How a bot's page differs from what a browser gets. Pages change a little on every visit (dates,
 * tokens, adverts), so only a clearly different size counts.
 */
fun visitDifferences(bot: PageVisit, browser: PageVisit): List<String> = buildList {
    if (bot.code == null && browser.code == null) return@buildList
    if (bot.code != browser.code) {
        add("${bot.code ?: "no answer"} instead of ${browser.code ?: "no answer"}")
        return@buildList
    }
    if (bot.finalUrl != browser.finalUrl) add("sent to ${bot.finalUrl}")
    if (bot.type != browser.type) add("${bot.type ?: "no type"} instead of ${browser.type ?: "no type"}")
    val larger = maxOf(bot.size, browser.size)
    if (larger > 4096 && abs(bot.size - browser.size) > larger * 0.3) add(if (bot.size < browser.size) "a much shorter page" else "a much longer page")
}
