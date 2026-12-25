package cv.toolkit.data

import android.annotation.SuppressLint
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

typealias NamedValue = Pair<String, String>

/** A request as the user put it together, before it is checked. */
data class HttpDraft(
    val method: String = "GET",
    val url: String = "",
    val headers: List<NamedValue> = emptyList(),
    val body: String = "",
    val followRedirects: Boolean = true,
    val checkCertificate: Boolean = true,
)

class HttpAnswer(
    val url: String,
    val code: Int,
    val status: String,
    val protocol: String,
    val millis: Long,
    val headers: List<NamedValue>,
    val body: WebBody,
    val redirects: List<Pair<Int, String>>,
)

/** GET and HEAD can't carry a body; every other method may. */
fun allowsBody(method: String): Boolean = method != "GET" && method != "HEAD"

private val needsBody = setOf("POST", "PUT", "PATCH")

private const val MAX_BODY = 5 * 1024 * 1024

fun List<NamedValue>.named(name: String): String? = firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

/** Adds a header unless the user already set it. */
fun List<NamedValue>.withDefault(name: String, value: String): List<NamedValue> = if (named(name) == null) this + (name to value) else this

/** What a body most likely is, for requests that don't say. */
fun guessContentType(body: String): String {
    val text = body.trim()
    return when {
        text.startsWith("{") || text.startsWith("[") -> "application/json"
        text.startsWith("<") -> "application/xml"
        text.isNotEmpty() && text.none { it.isWhitespace() } && text.split('&').all { '=' in it } -> "application/x-www-form-urlencoded"
        else -> "text/plain; charset=utf-8"
    }
}

/** @throws IllegalArgumentException when a header has characters HTTP doesn't allow. */
suspend fun sendHttp(url: HttpUrl, draft: HttpDraft, timeoutSeconds: Int = 30): HttpAnswer {
    val timeout = timeoutSeconds.toLong()
    val client = webClient.newBuilder()
        .connectTimeout(timeout, TimeUnit.SECONDS)
        .readTimeout(timeout, TimeUnit.SECONDS)
        .writeTimeout(timeout, TimeUnit.SECONDS)
        .callTimeout(timeout * 3, TimeUnit.SECONDS)
        .followRedirects(draft.followRedirects)
        .followSslRedirects(draft.followRedirects)
        .apply { if (!draft.checkCertificate) acceptAnyCertificate() }
        .build()
    // Without a media type of its own the body leaves the Content-Type header as the user wrote it.
    val hasBody = allowsBody(draft.method) && (draft.body.isNotEmpty() || draft.method in needsBody)
    val body = if (hasBody) draft.body.toByteArray().toRequestBody(null) else null
    val request = Request.Builder().url(url)
        .apply { draft.headers.withDefault("User-Agent", "CVToolkit/1.0").forEach { (name, value) -> addHeader(name.trim(), value.trim()) } }
        .method(draft.method, body)
        .build()
    val start = System.nanoTime()
    return client.await(request) { response ->
        val millis = (System.nanoTime() - start) / 1_000_000
        HttpAnswer(
            url = response.request.url.toString(),
            code = response.code,
            status = statusText(response.code, response.message),
            protocol = response.protocol.toString().uppercase(Locale.ROOT),
            millis = millis,
            headers = response.headers.map { it.first to it.second },
            body = response.readBody(MAX_BODY),
            redirects = response.redirectChain(),
        )
    }
}

/** For the user's own test servers, only after they turned the certificate check off for this request. */
@SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private fun OkHttpClient.Builder.acceptAnyCertificate() {
    val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), null) }
    sslSocketFactory(context.socketFactory, trustAll)
    hostnameVerifier { _, _ -> true }
}

/** Why a header can't be sent, or null when it is fine. */
fun headerProblem(name: String, value: String): String? = when {
    name.isBlank() -> "Enter a name."
    name.trim().any { it <= ' ' || it > '~' || it in "()<>@,;:\\\"/[]?={}" } -> "A header name has only letters, digits and dashes."
    value.any { it != '\t' && (it < ' ' || it > '~') } -> "Header values can't have line breaks, accents or emoji."
    else -> null
}

/** "Name: value" lines, as copied from a browser. Lines that aren't headers are skipped. */
fun parseHeaderLines(text: String): List<NamedValue> = text.lines().mapNotNull { line ->
    val colon = line.indexOf(':')
    // Browsers list HTTP/2 pseudo headers such as ":authority", which can't be sent by hand.
    if (colon <= 0) return@mapNotNull null
    val name = line.substring(0, colon).trim()
    val value = line.substring(colon + 1).trim()
    if (headerProblem(name, value) == null) name to value else null
}

/** Adds [params] to the query, before the fragment. */
fun HttpUrl.withParams(params: List<NamedValue>): HttpUrl =
    newBuilder().apply { params.filter { it.first.isNotBlank() }.forEach { (name, value) -> addQueryParameter(name.trim(), value) } }.build()

/** "name=value" lines as a form body. */
fun formBody(lines: String): String = lines.lines().filter { it.isNotBlank() }.joinToString("&") { line ->
    val name = line.substringBefore('=').trim()
    val value = line.substringAfter('=', "").trim()
    "${formEncode(name)}=${formEncode(value)}"
}

private fun formEncode(text: String) = URLEncoder.encode(text, "UTF-8")

/** The address and headers of [draft], as [sendHttp] sends them, as a command for a terminal. */
fun buildCurl(draft: HttpDraft): String {
    val hasBody = allowsBody(draft.method) && draft.body.isNotEmpty()
    val first = buildString {
        append("curl")
        when {
            draft.method == "HEAD" -> append(" -I")
            draft.method != "GET" -> append(" -X ${draft.method}")
        }
        if (draft.followRedirects) append(" -L")
        if (!draft.checkCertificate) append(" -k")
    }
    val parts = listOf(first, shellQuote(draft.url)) +
        draft.headers.map { (name, value) -> "-H " + shellQuote(if (value.isBlank()) "$name;" else "$name: $value") } +
        (if (hasBody) listOf("--data-raw " + shellQuote(draft.body)) else emptyList())
    return parts.joinToString(" \\\n  ")
}

private fun shellQuote(text: String) = "'" + text.replace("'", "'\\''") + "'"

private val valueFlags = setOf(
    'X', 'H', 'd', 'u', 'A', 'b', 'e', 'F', 'o', 'm', 'x', 'c', 'D', 'E', 'K', 'T', 'w', 'r', 'y', 'Y', 'z', 'U', 'C', 'P', 'Q', 't',
)
private val longNames = mapOf(
    "--request" to "-X", "--header" to "-H", "--data" to "-d", "--data-ascii" to "-d", "--data-binary" to "-d", "--user" to "-u",
    "--user-agent" to "-A", "--cookie" to "-b", "--referer" to "-e", "--form" to "-F", "--form-string" to "-F", "--upload-file" to "-T",
    "--head" to "-I", "--insecure" to "-k", "--location" to "-L", "--location-trusted" to "-L", "--get" to "-G",
)
private val longWithValue = setOf(
    "--data-raw", "--data-urlencode", "--json", "--url", "--output", "--max-time", "--connect-timeout", "--proxy", "--retry", "--cookie-jar",
    "--cert", "--key", "--cacert", "--resolve", "--write-out", "--config", "--interface", "--limit-rate", "--max-redirs", "--range",
    "--dump-header", "--ciphers", "--tls-max", "--proxy-user", "--retry-delay", "--retry-max-time", "--unix-socket", "--dns-servers",
    "--url-query", "--oauth2-bearer", "--stderr", "--trace", "--trace-ascii",
)

/** Reads a curl command as copied from a browser, a manual or a terminal. */
fun parseCurl(command: String): HttpDraft {
    val words = splitShellWords(command)
    if (words.firstOrNull()?.substringAfterLast('/')?.removeSuffix(".exe") != "curl") throw CodecException("The command has to start with curl.")
    var method: String? = null
    var url: String? = null
    val headers = mutableListOf<NamedValue>()
    val data = mutableListOf<String>()
    var isJson = false
    var isHead = false
    var dataInUrl = false
    var follow = false
    var check = true

    fun use(flag: String, value: String) {
        when (flag) {
            "-X" -> method = value.uppercase(Locale.ROOT)
            "-H" -> if (value.endsWith(";") && ':' !in value) headers += value.dropLast(1) to "" else headers += parseHeaderLines(value)
            "-d" -> if (value.startsWith("@")) throw CodecException("The command sends a file, which can't be imported.") else data += value
            "--data-raw" -> data += value
            "--data-urlencode" -> data += urlEncodedData(value)
            "--json" -> {
                data += value
                isJson = true
            }
            "-u" -> headers += "Authorization" to basicAuth(value.substringBefore(':'), value.substringAfter(':', ""))
            "--oauth2-bearer" -> headers += "Authorization" to "Bearer $value"
            "-A" -> headers += "User-Agent" to value
            "-b" -> if ('=' in value) headers += "Cookie" to value
            "-e" -> headers += "Referer" to value
            "-F", "-T" -> throw CodecException("The command uploads a file or a multipart form, which can't be imported.")
            "--url" -> if (url == null) url = value
        }
    }

    var index = 1
    fun next(flag: String): String = words.getOrNull(index++) ?: throw CodecException("$flag needs a value after it.")
    while (index < words.size) {
        val word = words[index++]
        val flag = longNames[word] ?: word
        when {
            word == "--" -> Unit
            flag.startsWith("--") -> if (flag in longWithValue) use(flag, next(flag))
            flag.length > 1 && flag[0] == '-' -> {
                // Short flags can share one dash, and a value can follow without a space: "-sSL", "-XPOST".
                var at = 1
                while (at < flag.length) {
                    val letter = flag[at++]
                    if (letter in valueFlags) {
                        val rest = flag.substring(at)
                        use("-$letter", rest.ifEmpty { next(word) })
                        break
                    }
                    when (letter) {
                        'I' -> isHead = true
                        'G' -> dataInUrl = true
                        'L' -> follow = true
                        'k' -> check = false
                    }
                }
            }
            url == null -> url = word
        }
    }

    var address = url?.takeIf { it.isNotBlank() } ?: throw CodecException("The command has no web address.")
    var body = data.joinToString("&")
    if (dataInUrl && body.isNotEmpty()) {
        address += (if ('?' in address) "&" else "?") + body
        body = ""
    }
    var all: List<NamedValue> = headers
    if (isJson) all = all.withDefault("Content-Type", "application/json").withDefault("Accept", "application/json")
    if (body.isNotEmpty()) all = all.withDefault("Content-Type", "application/x-www-form-urlencoded")
    return HttpDraft(
        method = method ?: if (isHead) "HEAD" else if (body.isNotEmpty()) "POST" else "GET",
        url = address,
        headers = all,
        body = body,
        followRedirects = follow,
        checkCertificate = check,
    )
}

fun basicAuth(user: String, password: String): String = "Basic " + base64Encode("$user:$password".toByteArray(), urlSafe = false, padding = true)

private fun urlEncodedData(value: String): String {
    val equals = value.indexOf('=')
    if (equals < 0 && '@' in value) throw CodecException("The command sends a file, which can't be imported.")
    return if (equals < 0) formEncode(value) else value.substring(0, equals).let { if (it.isEmpty()) "" else "$it=" } + formEncode(value.substring(equals + 1))
}

/** Splits a command the way a Unix shell does: quotes, escapes and lines continued with a backslash. */
internal fun splitShellWords(command: String): List<String> {
    val words = mutableListOf<String>()
    val word = StringBuilder()
    var inWord = false
    var at = 0
    fun unclosed(): Nothing = throw CodecException("A quote in the command isn't closed.")
    while (at < command.length) {
        val char = command[at++]
        when {
            char.isWhitespace() -> {
                if (inWord) words += word.toString()
                word.clear()
                inWord = false
            }
            char == '\\' -> {
                val next = command.getOrNull(at++)
                if (next == '\r' && command.getOrNull(at) == '\n') at++
                if (next != null && next != '\n' && next != '\r') {
                    word.append(next)
                    inWord = true
                }
            }
            char == '\'' -> {
                val end = command.indexOf('\'', at).takeIf { it >= 0 } ?: unclosed()
                word.append(command, at, end)
                at = end + 1
                inWord = true
            }
            char == '$' && command.getOrNull(at) == '\'' -> {
                at = readEscapedQuote(command, at + 1, word) ?: unclosed()
                inWord = true
            }
            char == '"' -> {
                inWord = true
                while (true) {
                    val next = command.getOrNull(at++) ?: unclosed()
                    if (next == '"') break
                    val escaped = command.getOrNull(at)
                    if (next == '\\' && escaped != null && escaped in "\"\\\$`\n") {
                        at++
                        if (escaped != '\n') word.append(escaped)
                    } else {
                        word.append(next)
                    }
                }
            }
            else -> {
                word.append(char)
                inWord = true
            }
        }
    }
    if (inWord) words += word.toString()
    return words
}

/** The inside of $'…', which browsers use when the text has quotes or line breaks. Gives the position after it. */
private fun readEscapedQuote(command: String, start: Int, out: StringBuilder): Int? {
    var at = start
    while (at < command.length) {
        val char = command[at++]
        if (char == '\'') return at
        if (char != '\\') {
            out.append(char)
            continue
        }
        when (val code = command.getOrNull(at++) ?: return null) {
            'n' -> out.append('\n')
            'r' -> out.append('\r')
            't' -> out.append('\t')
            'u', 'x' -> {
                val digits = command.drop(at).take(if (code == 'u') 4 else 2).takeWhile { it.digitToIntOrNull(16) != null }
                digits.toIntOrNull(16)?.let { out.append(it.toChar()) }
                at += digits.length
            }
            else -> out.append(code)
        }
    }
    return null
}
