package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.BAD_URL
import cv.toolkit.data.CodecException
import cv.toolkit.data.SitemapEntry
import cv.toolkit.data.SitemapPage
import cv.toolkit.data.describeWebError
import cv.toolkit.data.loadSitemap
import cv.toolkit.data.parseWebUrl
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.data.sitemapDate
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.components.rememberHostInput
import java.io.IOException
import java.util.Locale

/** The clipboard and the share sheet refuse texts of about a megabyte, so long lists are cut. */
private const val MAX_COPIED = 5_000

@Composable
fun SitemapViewerScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val run = rememberToolRun()
    val host = rememberHostInput()
    var fieldError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    // The sitemap shown is the last one; those before it are the indexes that led there.
    val trail = remember { mutableStateListOf<SitemapPage>() }
    var query by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    fun open(address: String, keepTrail: Boolean) {
        val url = parseWebUrl(address)
        if (url == null) {
            if (keepTrail) problem = "This entry isn't a complete web address." else fieldError = if (address.isBlank()) "Enter the address of a website." else BAD_URL
            return
        }
        if (!keepTrail) HostHistory.get(context).add(url.host)
        gate(url.host) { granted ->
            if (!keepTrail) trail.clear()
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) run.start {
                try {
                    val page = loadSitemap(url)
                    trail += page
                    query = ""
                } catch (e: IOException) {
                    problem = describeWebError(e)
                } catch (e: CodecException) {
                    problem = e.message
                }
            }
        }
    }

    fun back() {
        if (trail.size > 1) {
            run.stop()
            problem = null
            query = ""
            trail.removeAt(trail.lastIndex)
        } else {
            navController.popBackStack()
        }
    }
    BackHandler(enabled = trail.size > 1) { back() }
    LaunchedEffect(Unit) { if (host.startNow) open(host.text, keepTrail = false) }

    val page = trail.lastOrNull()
    LaunchedEffect(page) { list.scrollToItem(0) }
    val entries = page?.sitemap?.entries.orEmpty()
    val shown = remember(page, query) {
        val wanted = query.trim()
        if (wanted.isEmpty()) entries else entries.filter { it.url.contains(wanted, ignoreCase = true) }
    }

    ListPage(
        title = stringResource(R.string.sitemap_viewer_title),
        onBack = ::back,
        state = list,
        actions = { ShareResultAction(page != null) { page?.let(::sitemapReport).orEmpty() } },
    ) {
        section("input") {
            SectionCard {
                HostField(
                    value = host.text,
                    onValueChange = {
                        host.text = it
                        fieldError = null
                    },
                    onGo = { open(host.text, keepTrail = false) },
                    label = "Website or sitemap address",
                    placeholder = "example.com/sitemap.xml",
                    suggestions = listOf("github.com", "wikipedia.org", "bbc.com"),
                    error = fieldError,
                )
                RunButton("Open sitemap", run.isRunning, { open(host.text, keepTrail = false) }, run::stop)
            }
        }
        problem?.let { section("problem") { ErrorCard(it) } }
        if (page != null) {
            section("summary") { SitemapSummary(page) }
            if (entries.isNotEmpty()) {
                cardRows(
                    key = "entries",
                    rows = shown,
                    rowKey = { it.url },
                    header = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (shown.size == entries.size) countText(entries.size, page.sitemap.isIndex) else "${shown.size} of ${countText(entries.size, page.sitemap.isIndex)}",
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            CopyButton(shown.take(MAX_COPIED).joinToString("\n") { it.url }, description = "Copy addresses")
                        }
                        if (entries.size > 15) SearchField(query, { query = it }, "Filter addresses")
                        if (shown.isEmpty()) HintText("No address contains “${query.trim()}”.")
                    },
                ) { entry ->
                    EntryRow(entry, page.sitemap.isIndex) { if (page.sitemap.isIndex) open(entry.url, keepTrail = true) else context.copyText(entry.url) }
                }
            }
            section("raw") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { RawTextCard("File text", page.raw) }
            }
        }
    }
}

private fun countText(count: Int, isIndex: Boolean): String {
    val number = String.format(Locale.getDefault(), "%,d", count)
    return if (isIndex) "$number ${if (count == 1) "sitemap" else "sitemaps"}" else "$number ${if (count == 1) "page" else "pages"}"
}

@Composable
private fun SitemapSummary(page: SitemapPage) {
    val sitemap = page.sitemap
    val count = countText(sitemap.entries.size, sitemap.isIndex)
    val problem = sitemap.problem
    val newest = remember(page) { newestDate(sitemap.entries) }
    val path = page.url.substringAfter("://")
    when {
        problem != null -> VerdictCard(CheckLevel.WARNING, "$count read", problem)
        sitemap.entries.isEmpty() -> VerdictCard(CheckLevel.WARNING, "Empty sitemap", "$path is a valid file, but lists nothing.")
        else -> VerdictCard(
            CheckLevel.GOOD,
            count,
            if (newest == null) path else "$path, last changed ${dayText(newest)}",
        ) {
            if (page.byteCount > 0) InfoRows(listOf("Size" to formatByteSize(page.byteCount.toLong()), "Loaded in" to "${page.millis} ms"))
        }
    }
}

private fun newestDate(entries: List<SitemapEntry>): Long? =
    entries.mapNotNull { it.modified?.take(10) }.maxOrNull()?.let(::sitemapDate)

@Composable
private fun EntryRow(entry: SitemapEntry, isIndex: Boolean, onClick: () -> Unit) {
    HostRow(onClick) {
        Column(Modifier.weight(1f)) {
            val path = entry.url.substringAfter("://")
            Text(path, style = MaterialTheme.typography.bodyMedium)
            entryNote(entry)?.let { HintText(it) }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            if (isIndex) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Filled.ContentCopy,
            if (isIndex) null else "Copy address",
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun entryNote(entry: SitemapEntry): String? = listOfNotNull(
    entry.modified?.let { "Changed ${sitemapDate(it)?.let(::dayText) ?: it}" },
    entry.frequency?.let { "updated $it" },
    entry.priority?.let { "priority $it" },
).joinToString(", ").takeIf { it.isNotEmpty() }?.replaceFirstChar { it.uppercase() }

private fun sitemapReport(page: SitemapPage): String {
    val entries = page.sitemap.entries
    val rest = entries.size - MAX_COPIED
    val listed = entries.take(MAX_COPIED).joinToString("\n") { it.url } + if (rest > 0) "\n… and $rest more" else ""
    return resultReport("Sitemap ${page.url}", listOf("Lists" to countText(entries.size, page.sitemap.isIndex))) + "\n\n" + listed
}
