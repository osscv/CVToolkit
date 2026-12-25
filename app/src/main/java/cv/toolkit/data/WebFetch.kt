package cv.toolkit.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.GzipSource
import okio.buffer
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.IDN
import java.net.NoRouteToHostException
import java.net.ProtocolException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlin.coroutines.resumeWithException

/** Client for the tools that look at websites, where an error status is an answer like any other. */
val webClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .build()
}

/** Runs [request] and [read] off the main thread. Cancelling the coroutine also stops a download halfway. */
suspend fun <T> OkHttpClient.await(request: Request, read: (Response) -> T): T {
    val call = newCall(request)
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) =
                continuation.resumeWith(runCatching { response.use(read) })
        })
    }
}

/** A web address as people type it. Without a scheme it is https, or http for a device on the local network. */
fun parseWebUrl(text: String): HttpUrl? {
    val address = text.trim()
    if (address.isEmpty() || address.any { it.isWhitespace() }) return null
    if ("://" in address.substringBefore('?')) return address.toHttpUrlOrNull()
    val scheme = if (LocalNetworkAccess.isLocalTarget(address) || address.startsWith("localhost")) "http" else "https"
    // "test" alone is a word, not a website; "router.lan" and "localhost" are fine.
    val host = address.substringBefore('/').substringBefore('?').substringBefore('#')
    if ('.' !in host && ':' !in host && host != "localhost") return null
    return "$scheme://$address".toHttpUrlOrNull()
}

/**
 * Host and port out of whatever was typed or pasted: "example.com", "example.com:8443",
 * "https://example.com/page", "[2001:db8::1]:443". Names outside ASCII become their punycode form.
 */
fun parseHostPort(text: String): Pair<String, Int?>? {
    val address = text.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
    val bare = address.count { it == ':' } > 1 && !address.startsWith("[")
    val host = when {
        bare -> address
        address.startsWith("[") -> address.substringAfter('[').substringBefore(']')
        else -> address.substringBefore(':')
    }
    val portText = if (bare) "" else address.substringAfterLast(']').substringAfter(':', "")
    val port = if (portText.isEmpty()) null else portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
    if (host.isEmpty()) return null
    if (':' in host) return (host to port).takeIf { host.all { it == ':' || it == '.' || it == '%' || it.isLetterOrDigit() } }
    val ascii = runCatching { IDN.toASCII(host.trimEnd('.')) }.getOrNull()?.lowercase(Locale.ROOT) ?: return null
    val isValid = ascii.length in 1..253 && ascii.split('.').all { label ->
        label.length in 1..63 && label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }
    }
    return if (isValid) ascii to port else null
}

/**
 * Runs blocking work on [socket] on the IO dispatcher and closes it afterwards. Closing is also
 * what ends a connect or read that is still waiting when the user leaves.
 */
suspend fun <T> withSocket(socket: Socket, block: (Socket) -> T): T = coroutineScope {
    val work = async(Dispatchers.IO) { block(socket) }
    try {
        work.await()
    } finally {
        withContext(NonCancellable + Dispatchers.IO) { runCatching { socket.close() } }
    }
}

const val BAD_URL = "This isn't a web address. It looks like example.com or https://example.com/page."

/** What was read of a body. [isCut] is set when it was longer than the limit. */
class WebBody(val bytes: ByteArray, val isCut: Boolean, val contentType: String?) {
    /** Null for images, archives and other data that isn't text. */
    val text: String? by lazy {
        val charset = contentType?.let(::charsetIn)
        val sample = bytes.take(2000)
        when {
            charset == null && sample.any { it == 0.toByte() } -> null
            charset != null -> String(bytes, charset)
            else -> decodeUtf8OrNull(bytes) ?: if (isTextType(contentType) || isCut) String(bytes, Charsets.UTF_8) else null
        }
    }
}

private fun charsetIn(contentType: String): Charset? = Regex("charset=\"?([\\w.:-]+)", RegexOption.IGNORE_CASE).find(contentType)
    ?.let { match -> runCatching { Charset.forName(match.groupValues[1]) }.getOrNull() }

private fun isTextType(contentType: String?): Boolean {
    val type = contentType.orEmpty().lowercase(Locale.ROOT)
    return type.startsWith("text/") || listOf("json", "xml", "javascript", "x-www-form-urlencoded", "yaml").any { it in type }
}

fun Response.readBody(limit: Int): WebBody {
    // OkHttp unpacks gzip itself, except when the request asked for it by hand.
    val isPacked = header("Content-Encoding").equals("gzip", ignoreCase = true)
    val source = if (isPacked) GzipSource(body.source()).buffer() else body.source()
    val isCut = source.request(limit + 1L)
    val bytes = if (isCut) source.readByteArray(limit.toLong()) else source.readByteArray()
    return WebBody(bytes, isCut, header("Content-Type"))
}

/** The responses that led here, oldest first, as status code and address. */
fun Response.redirectChain(): List<Pair<Int, String>> =
    generateSequence(priorResponse) { it.priorResponse }.map { it.code to it.request.url.toString() }.toList().asReversed()

/** "404 Not Found". HTTP/2 has no reason phrase, so the usual one is filled in. */
fun statusText(code: Int, message: String = ""): String = listOf("$code", message.ifBlank { httpReasons[code].orEmpty() }).joinToString(" ").trim()

private val httpReasons = mapOf(
    100 to "Continue", 101 to "Switching Protocols", 103 to "Early Hints",
    200 to "OK", 201 to "Created", 202 to "Accepted", 204 to "No Content", 206 to "Partial Content",
    301 to "Moved Permanently", 302 to "Found", 303 to "See Other", 304 to "Not Modified", 307 to "Temporary Redirect", 308 to "Permanent Redirect",
    400 to "Bad Request", 401 to "Unauthorized", 402 to "Payment Required", 403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed",
    406 to "Not Acceptable", 408 to "Request Timeout", 409 to "Conflict", 410 to "Gone", 411 to "Length Required", 413 to "Content Too Large",
    414 to "URI Too Long", 415 to "Unsupported Media Type", 418 to "I'm a Teapot", 422 to "Unprocessable Content", 425 to "Too Early",
    426 to "Upgrade Required", 429 to "Too Many Requests", 431 to "Request Header Fields Too Large", 451 to "Unavailable For Legal Reasons",
    500 to "Internal Server Error", 501 to "Not Implemented", 502 to "Bad Gateway", 503 to "Service Unavailable", 504 to "Gateway Timeout",
    520 to "Unknown Error", 521 to "Web Server Is Down", 522 to "Connection Timed Out", 523 to "Origin Is Unreachable", 524 to "A Timeout Occurred",
    525 to "SSL Handshake Failed", 526 to "Invalid SSL Certificate",
)

/** Why a connection to a site the user typed failed, in words that say what to check. */
fun describeWebError(error: Throwable): String = when (error) {
    is CodecException -> error.message
    is UnknownHostException -> "No server was found at this address. Check the spelling and your internet connection."
    is ConnectException, is NoRouteToHostException -> "The server refused the connection. It may be down, or not listening on this port."
    is SocketTimeoutException, is InterruptedIOException -> "The server took too long to answer. Try again in a moment."
    is SSLPeerUnverifiedException -> "The server's certificate is for a different address, so the connection was stopped."
    is SSLHandshakeException -> "No secure connection could be made: the server's certificate isn't trusted, or it uses outdated encryption."
    is SSLException -> "The server doesn't offer a secure connection at this address. Try http:// in front of it."
    is ProtocolException -> if (error.message.orEmpty().startsWith("Too many follow-up")) {
        "The site keeps redirecting in a loop."
    } else {
        "The server sent an answer that isn't valid HTTP."
    }
    is IOException -> "The connection was interrupted. Try again."
    is IllegalArgumentException -> "The request contains characters that aren't allowed there."
    else -> "Something went wrong. Try again."
}
