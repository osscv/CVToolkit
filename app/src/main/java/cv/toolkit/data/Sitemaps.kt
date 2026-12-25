package cv.toolkit.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.IOException
import java.io.StringReader
import java.util.zip.GZIPInputStream
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory

data class SitemapEntry(
    val url: String,
    val modified: String? = null,
    val frequency: String? = null,
    val priority: String? = null,
)

class Sitemap(
    /** An index lists other sitemaps instead of pages. */
    val isIndex: Boolean,
    val entries: List<SitemapEntry>,
    /** Where reading stopped, when the file is broken or cut. */
    val problem: String? = null,
)

class SitemapPage(val url: String, val sitemap: Sitemap, val raw: String, val byteCount: Int, val millis: Long)

private const val MAX_DOWNLOAD = 15 * 1024 * 1024
private const val MAX_UNPACKED = 30 * 1024 * 1024
private const val RAW_LENGTH = 40_000

/** Loads one sitemap file. A site without a path is searched for its sitemaps first. */
suspend fun loadSitemap(url: HttpUrl): SitemapPage {
    if (url.encodedPath != "/" || url.encodedQuery != null) return fetchSitemap(url)
    val usual = url.resolve("/sitemap.xml") ?: url
    val failure = try {
        return fetchSitemap(usual)
    } catch (e: CodecException) {
        e
    }
    // robots.txt is the official place to name sitemaps that have another address.
    val robots = url.resolve("/robots.txt") ?: throw failure
    val listed = webClient.await(sitemapRequest(robots)) { response ->
        if (response.isSuccessful) sitemapsIn(response.readBody(512 * 1024).text.orEmpty()) else emptyList()
    }
    return when (listed.size) {
        0 -> throw failure
        1 -> fetchSitemap(listed[0].toHttpUrlOrNull() ?: throw failure)
        else -> SitemapPage(robots.toString(), Sitemap(isIndex = true, listed.map { SitemapEntry(it) }), listed.joinToString("\n"), 0, 0)
    }
}

private fun sitemapRequest(url: HttpUrl) =
    Request.Builder().url(url).header("User-Agent", "CVToolkit/1.0").header("Accept", "application/xml, text/xml, text/plain, */*").build()

private suspend fun fetchSitemap(url: HttpUrl): SitemapPage {
    val start = System.nanoTime()
    return webClient.await(sitemapRequest(url)) { response ->
        if (response.code == 404 || response.code == 410) throw CodecException("There is no sitemap at ${url.host}${url.encodedPath}.")
        if (!response.isSuccessful) throw CodecException("The server answered ${statusText(response.code, response.message)} instead of a sitemap.")
        val body = response.readBody(MAX_DOWNLOAD)
        val bytes = unpackGzip(body.bytes, MAX_UNPACKED)
        val sitemap = parseSitemap(bytes, body.contentType)
        SitemapPage(
            url = response.request.url.toString(),
            sitemap = if (body.isCut) Sitemap(sitemap.isIndex, sitemap.entries, "The file is very large, so only the first part was read.") else sitemap,
            raw = sitemapText(bytes.copyOf(minOf(bytes.size, RAW_LENGTH * 2)), body.contentType).take(RAW_LENGTH),
            byteCount = bytes.size,
            millis = (System.nanoTime() - start) / 1_000_000,
        )
    }
}

/** Sitemaps are often stored as .xml.gz. Other data comes back unchanged. */
internal fun unpackGzip(bytes: ByteArray, limit: Int): ByteArray {
    if (bytes.size < 2 || bytes[0] != 0x1F.toByte() || bytes[1] != 0x8B.toByte()) return bytes
    return try {
        GZIPInputStream(bytes.inputStream()).use { it.readAtMost(limit) } ?: throw CodecException("The sitemap is too large to open.")
    } catch (_: IOException) {
        throw CodecException("The packed sitemap is damaged.")
    }
}

private fun sitemapText(bytes: ByteArray, contentType: String?): String =
    WebBody(bytes, true, contentType).text ?: String(bytes, Charsets.UTF_8)

fun parseSitemap(bytes: ByteArray, contentType: String? = null): Sitemap {
    val start = String(bytes, 0, minOf(bytes.size, 4096), Charsets.ISO_8859_1).removePrefix("\u00EF\u00BB\u00BF").trimStart()
    if (!start.startsWith("<")) return parseTextSitemap(sitemapText(bytes, contentType))
    // Entities can blow a small file up to gigabytes, and sitemaps have no use for them.
    if (start.contains("<!ENTITY", ignoreCase = true)) throw CodecException("The file declares its own entities, which isn't safe to open.")
    val handler = SitemapHandler()
    var problem: String? = null
    try {
        // Blank lines before the XML declaration are common, and the parser would stop there.
        val from = bytes.indexOf('<'.code.toByte())
        SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().parse(bytes.inputStream(from, bytes.size - from), handler)
    } catch (e: SAXParseException) {
        problem = "The file is broken at line ${e.lineNumber}. Only what comes before it is shown."
    } catch (_: SAXException) {
        problem = "The file is broken. Only the first part is shown."
    } catch (_: IOException) {
        problem = "The file has characters that can't be read. Only the first part is shown."
    } catch (e: ParserConfigurationException) {
        throw IllegalStateException(e)
    }
    val isIndex = when (handler.root) {
        "sitemapindex" -> true
        "urlset" -> false
        "html" -> throw CodecException("This is a web page, not a sitemap.")
        else -> throw CodecException("This file isn't a sitemap.")
    }
    return Sitemap(isIndex, handler.entries.distinctBy { it.url }, problem)
}

/** The plain variant: one address per line. */
private fun parseTextSitemap(text: String): Sitemap {
    val lines = text.removePrefix("\uFEFF").lines().map { it.trim() }.filter { it.isNotEmpty() }
    val urls = lines.filter { it.startsWith("http://") || it.startsWith("https://") }
    if (urls.isEmpty() || urls.size < lines.size / 2) throw CodecException("This file isn't a sitemap.")
    return Sitemap(isIndex = false, urls.distinct().map { SitemapEntry(it) })
}

private class SitemapHandler : DefaultHandler() {
    var root: String? = null
    val entries = mutableListOf<SitemapEntry>()
    private val path = ArrayDeque<String>()
    private val text = StringBuilder()
    private var entry = SitemapEntry("")

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
        val name = elementName(localName, qName)
        if (root == null) root = name
        path.addLast(name)
        text.clear()
        if (path.size == 2) entry = SitemapEntry("")
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if (path.size == 3) text.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String?) {
        val value = text.toString().trim()
        // Exactly three levels deep, so that image:loc inside a page isn't taken for the page itself.
        if (path.size == 3 && value.isNotEmpty()) {
            when (path.last()) {
                "loc" -> entry = entry.copy(url = value)
                "lastmod" -> entry = entry.copy(modified = value)
                "changefreq" -> entry = entry.copy(frequency = value)
                "priority" -> entry = entry.copy(priority = value)
            }
        }
        if (path.size == 2 && entry.url.isNotEmpty()) entries += entry
        path.removeLast()
        text.clear()
    }

    // Never load anything a document points to.
    override fun resolveEntity(publicId: String?, systemId: String?): InputSource = InputSource(StringReader(""))

    private fun elementName(localName: String?, qName: String?): String =
        (localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')).lowercase()
}

/** "2026-03-12T08:00:00+00:00" → its date. Null when it isn't one. */
fun sitemapDate(text: String): Long? = parseWhoisDate(text.take(10))
