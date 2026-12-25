package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.BAD_URL
import cv.toolkit.data.await
import cv.toolkit.data.describeWebError
import cv.toolkit.data.parseWebUrl
import cv.toolkit.data.redirectChain
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.data.statusText
import cv.toolkit.data.webClient
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.rememberHostInput
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

private class HeaderResult(
    val url: String,
    val isSecure: Boolean,
    val code: Int,
    val status: String,
    val protocol: String,
    val millis: Long,
    val redirects: List<Pair<Int, String>>,
    val headers: List<Pair<String, String>>,
) {
    fun value(name: String) = headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second
}

/** HEAD saves the download. Servers that don't support it answer with one of these, so they get a GET. */
private val headRefusals = setOf(400, 403, 404, 405, 501, 503)

private suspend fun fetchHeaders(url: HttpUrl, followRedirects: Boolean): HeaderResult {
    val client = webClient.newBuilder().followRedirects(followRedirects).followSslRedirects(followRedirects).build()
    val request = Request.Builder().url(url).header("User-Agent", "CVToolkit/1.0")
    suspend fun send(request: Request): HeaderResult {
        val start = System.nanoTime()
        return client.await(request) { it.toHeaderResult((System.nanoTime() - start) / 1_000_000) }
    }
    val head = send(request.head().build())
    return if (head.code in headRefusals) send(request.get().build()) else head
}

private fun Response.toHeaderResult(millis: Long) = HeaderResult(
    url = request.url.toString(),
    isSecure = request.url.isHttps,
    code = code,
    status = statusText(code, message),
    protocol = protocol.toString().uppercase(),
    millis = millis,
    redirects = redirectChain(),
    headers = headers.map { it.first to it.second },
)

@Composable
fun HttpHeadersScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val run = rememberToolRun()
    val host = rememberHostInput()
    var follow by rememberSaveable { mutableStateOf(true) }
    var fieldError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<HeaderResult?>(null) }

    fun start() {
        val url = parseWebUrl(host.text)
        if (url == null) {
            fieldError = if (host.text.isBlank()) "Enter the address of a website." else BAD_URL
            return
        }
        HostHistory.get(context).add(url.host)
        gate(url.host) { granted ->
            result = null
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) run.start {
                try {
                    result = fetchHeaders(url, follow)
                } catch (e: IOException) {
                    problem = describeWebError(e)
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (host.startNow) start() }

    ToolPage(
        title = stringResource(R.string.http_headers_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(result != null) {
                result?.let { resultReport("Headers of ${it.url}", listOf("Status" to it.status, "Time" to "${it.millis} ms") + it.headers) }.orEmpty()
            }
        },
    ) {
        SectionCard {
            HostField(
                value = host.text,
                onValueChange = {
                    host.text = it
                    fieldError = null
                },
                onGo = ::start,
                label = "Website or URL",
                suggestions = listOf("google.com", "github.com", "cloudflare.com"),
                error = fieldError,
            )
            SwitchRow("Follow redirects", follow, { follow = it }, subtitle = "Shows the page you end up on")
            RunButton("Get headers", run.isRunning, ::start, run::stop)
        }
        problem?.let { ErrorCard(it) }
        result?.let { Headers(it) }
    }
}

@Composable
private fun Headers(result: HeaderResult) {
    VerdictCard(statusLevel(result.code), result.status, "Answered in ${result.millis} ms over ${result.protocol}.")
    InfoRowsCard(
        "Response",
        listOf(
            "Address" to result.url,
            "Server" to result.value("Server"),
            "Content type" to result.value("Content-Type"),
            "Size" to result.value("Content-Length")?.toLongOrNull()?.let(::formatByteSize),
            "Caching" to result.value("Cache-Control"),
            "Redirects to" to result.value("Location"),
        ),
    )
    if (result.redirects.isNotEmpty()) {
        SectionCard(title = "Redirects") {
            Column {
                result.redirects.forEachIndexed { index, (code, url) ->
                    if (index > 0) RowDivider()
                    InfoRow(statusText(code), url)
                }
            }
        }
    }
    SecurityHeaders(result)
    HeadersCard("All ${result.headers.size} headers", result.headers)
}

@Composable
private fun SecurityHeaders(result: HeaderResult) {
    fun check(name: String, title: String, meaning: String) = Triple(result.value(name) != null, title, meaning)
    val checks = listOf(
        Triple(result.isSecure, "HTTPS", "Traffic can't be read on the way"),
        check("Strict-Transport-Security", "HSTS", "Browsers refuse to go back to http"),
        check("Content-Security-Policy", "Content policy", "Limits what scripts can run"),
        check("X-Content-Type-Options", "No type guessing", "Files are only used as what they are"),
        Triple(
            result.value("X-Frame-Options") != null || "frame-ancestors" in result.value("Content-Security-Policy").orEmpty(),
            "No framing",
            "Other sites can't show it inside theirs",
        ),
        check("Referrer-Policy", "Referrer policy", "Controls what other sites learn"),
    )
    SectionCard(title = "Security: ${checks.count { it.first }} of ${checks.size}") {
        Column {
            checks.forEachIndexed { index, (passed, title, meaning) ->
                if (index > 0) RowDivider()
                CheckRow(if (passed) CheckLevel.GOOD else CheckLevel.WARNING, title, meaning, if (passed) "On" else "Missing")
            }
        }
    }
}
