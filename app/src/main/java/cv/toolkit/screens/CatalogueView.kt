package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cv.toolkit.data.CatalogueEntry
import cv.toolkit.data.CatalogueSource
import cv.toolkit.data.OpenData
import cv.toolkit.data.RecentDataset
import cv.toolkit.data.RecentDatasets
import cv.toolkit.data.Topic
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppFilterChip
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.ErrorState
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.SelectSheet
import cv.toolkit.ui.components.SourceNote
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.formatNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** What is on screen: the answer to one search, with as many pages as were asked for. */
private data class Found(
    val query: String,
    val topic: String?,
    val entries: List<CatalogueEntry>,
    val total: Int,
    val next: Int?,
    val pages: Int,
)

@Stable
private class CatalogueState(private val source: CatalogueSource) {
    var found by mutableStateOf<Found?>(null)
        private set
    var topics by mutableStateOf<List<Topic>>(emptyList())
        private set

    /** The search the counts in [topics] belong to. */
    var topicsQuery by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** Shows [pages] pages of a search. The previous answer stays on screen until the new one is here. */
    suspend fun load(query: String, topic: String?, pages: Int, refresh: Boolean) {
        loading = true
        error = null
        var current = found?.takeIf { !refresh && it.query == query && it.topic == topic }
        try {
            if (current == null) {
                val page = source.page(query, topic, 0, refresh)
                current = Found(query, topic, page.entries, page.total, page.next, 1)
                val counted = page.topics ?: if (topics.isEmpty()) source.page(query, null, 0, false).topics else null
                if (counted != null) {
                    topics = counted
                    topicsQuery = query
                }
            }
            while (current != null && current.pages < pages) {
                val page = source.page(query, topic, current.next ?: break, refresh)
                // A dataset updated between two requests can move to the next page and come twice.
                val known = current.entries.mapTo(HashSet()) { it.id }
                current = current.copy(
                    entries = current.entries + page.entries.filter { it.id !in known },
                    next = page.next,
                    pages = current.pages + 1,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = OpenData.describe(e)
        }
        // Shown in one go: coming back to a list of several pages must not cut it short under the scroll position.
        if (current != null) found = current
        loading = false
    }
}

/**
 * The page every data catalogue opens on: search, topics with their counts, what was opened last,
 * then the datasets. [notice] can add a line under the count.
 */
@Composable
fun CatalogueView(
    title: String,
    source: CatalogueSource,
    onBack: () -> Unit,
    onOpen: (id: String, title: String) -> Unit,
    notice: String? = null,
) {
    val context = LocalContext.current
    val recents = remember { RecentDatasets.get(context) }
    val state = remember(source.key) { CatalogueState(source) }
    var query by rememberSaveable { mutableStateOf("") }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    val search = query.trim()
    var pages by rememberSaveable(search, topic) { mutableIntStateOf(1) }
    var attempt by remember { mutableIntStateOf(0) }
    var loadedAttempt by remember { mutableIntStateOf(0) }
    val list = rememberLazyListState()

    LaunchedEffect(search, topic, pages, attempt) {
        if (source.live && state.found != null && state.found?.query != search) delay(350)
        val refresh = attempt != loadedAttempt
        loadedAttempt = attempt
        val previous = state.found
        state.load(search, topic, pages, refresh)
        if (previous != null && (previous.query != search || previous.topic != topic)) list.scrollToItem(0)
    }

    fun open(id: String, name: String) {
        recents.add(source.key, id, name)
        onOpen(id, name)
    }

    val browsing = search.isEmpty() && topic == null
    // Where the topics are a page of their own, back returns to them first.
    val inside = source.opensOnTopics && !browsing
    fun showTopics() {
        query = ""
        topic = null
    }
    BackHandler(enabled = inside, onBack = ::showTopics)

    ToolScaffold(
        title = title,
        onBack = { if (inside) showTopics() else onBack() },
        actions = {
            if (source.live) {
                IconButton(onClick = { attempt++ }, enabled = !state.loading) { Icon(Icons.Filled.Refresh, "Refresh") }
            }
        },
    ) { padding ->
        val listTopics = browsing && source.opensOnTopics
        Column(Modifier.fillMaxSize().padding(padding)) {
            SearchField(
                query,
                { query = it },
                source.searchHint,
                Modifier.padding(horizontal = 16.dp).padding(top = 4.dp),
                container = MaterialTheme.colorScheme.surface,
            )
            if (!listTopics && state.topics.isNotEmpty()) {
                TopicChips(
                    label = source.topicLabel,
                    topics = state.topics,
                    counted = state.topicsQuery == search,
                    selected = topic,
                    onSelect = { topic = it },
                )
            }
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(4.dp)) {
                if (state.loading && state.found != null) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            val found = state.found
            val error = state.error
            val current = found != null && found.query == search && found.topic == topic
            when {
                error != null && !current -> ErrorState(error, { attempt++ })
                found == null -> LoadingState()
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                ) {
                    if (browsing) {
                        val recent = recents[source.key]
                        if (recent.isNotEmpty()) {
                            item(key = "recent") { RecentRow(recent, onOpen = { open(it.id, it.title) }, onClear = { recents.clear(source.key) }) }
                        }
                    }
                    if (listTopics) {
                        item(key = "topics-title") {
                            Column(Modifier.padding(bottom = 6.dp)) {
                                SectionTitle("Browse by ${source.topicLabel.lowercase()}")
                                if (notice != null) InfoNote(notice)
                            }
                        }
                        topicRows(state.topics, onSelect = { topic = it })
                    } else if (found.entries.isEmpty()) {
                        item(key = "none") { NothingFound(found, onClear = ::showTopics) }
                    } else {
                        item(key = "count") { CountLine(found, notice) }
                        entryRows(found, live = source.live, onOpen = { open(it.id, it.title) })
                        if (error != null) item(key = "more-error") { ErrorCard(error, Modifier.padding(top = 14.dp)) }
                        if (found.next != null) {
                            item(key = "more") {
                                ActionButton(
                                    "Show more",
                                    onClick = { if (error != null) attempt++ else pages = found.pages + 1 },
                                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                                    tone = ActionTone.SECONDARY,
                                    loading = state.loading,
                                )
                            }
                        }
                    }
                    item(key = "source") { SourceNote(source.credit, Modifier.padding(top = 14.dp)) }
                }
            }
        }
    }
}

private const val CHIPS = 8

/** The largest topics as chips, with the whole list one tap away when there are more. */
@Composable
private fun TopicChips(label: String, topics: List<Topic>, counted: Boolean, selected: String?, onSelect: (String?) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val many = topics.size > CHIPS + 2
    val largest = if (many) topics.sortedByDescending { it.count }.take(CHIPS) else topics
    val chosen = topics.find { it.key == selected }
    val shown = if (chosen == null || chosen in largest) largest else listOf(chosen) + largest
    fun name(topic: Topic) = if (counted) "${topic.name} ${formatNumber(topic.count.toDouble(), 0)}" else topic.name

    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppFilterChip(selected == null, { onSelect(null) }, { Text("All") })
        shown.forEach { topic ->
            AppFilterChip(topic.key == selected, { onSelect(topic.key.takeIf { it != selected }) }, { Text(name(topic)) })
        }
        if (many) AppFilterChip(false, { picking = true }, { Text("More") })
    }
    if (picking) {
        SelectSheet(
            title = label,
            options = remember(topics) { topics.sortedBy { it.name.lowercase() } },
            selected = chosen,
            onSelect = { onSelect(it.key) },
            onDismiss = { picking = false },
            optionSupporting = { if (counted) datasets(it.count) else null },
            optionLabel = { it.name },
        )
    }
}

private fun datasets(count: Int) = if (count == 1) "1 dataset" else "${formatNumber(count.toDouble(), 0)} datasets"

@Composable
private fun RecentRow(recent: List<RecentDataset>, onOpen: (RecentDataset) -> Unit, onClear: () -> Unit) {
    Column(Modifier.padding(bottom = 10.dp)) {
        SectionTitle("Recently opened") {
            IconButton(onClick = onClear) { Icon(Icons.Filled.Close, "Clear recently opened", Modifier.size(20.dp)) }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            recent.forEach { dataset ->
                AppCard(onClick = { onOpen(dataset) }, modifier = Modifier.width(190.dp).fillMaxHeight(), shape = MaterialTheme.shapes.medium) {
                    Text(
                        dataset.title,
                        Modifier.padding(14.dp),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CountLine(found: Found, notice: String?) {
    val text = buildString {
        append(datasets(found.total))
        if (found.query.isNotEmpty()) append(if (found.total == 1) " matches “${found.query}”" else " match “${found.query}”")
    }
    Column(Modifier.padding(horizontal = 4.dp).padding(top = 2.dp, bottom = 8.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (notice != null) Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NothingFound(found: Found, onClear: () -> Unit) {
    EmptyState(
        icon = Icons.Filled.SearchOff,
        title = if (found.query.isEmpty()) "Nothing here yet" else "No dataset matches “${found.query}”",
        message = "Try fewer words, another spelling, or look under all topics.",
        action = { ActionButton("Show all", onClear, tone = ActionTone.SECONDARY) },
    )
}

/** A row that is one slice of a white card, so that a card can hold thousands of rows and stay lazy. */
@Composable
internal fun CardSlice(first: Boolean, last: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large.slice(first, last), color = MaterialTheme.colorScheme.surface) {
        Column {
            if (!first) RowDivider(Modifier.padding(horizontal = 14.dp))
            content()
        }
    }
}

private fun CornerBasedShape.slice(first: Boolean, last: Boolean): Shape {
    fun CornerSize.keep(kept: Boolean) = if (kept) this else ZeroCornerSize
    return copy(topStart.keep(first), topEnd.keep(first), bottomEnd.keep(last), bottomStart.keep(last))
}

private fun LazyListScope.topicRows(topics: List<Topic>, onSelect: (String) -> Unit) {
    val sorted = topics.sortedByDescending { it.count }
    items(sorted.size, key = { "topic-${sorted[it].key}" }) { i ->
        CardSlice(i == 0, i == sorted.lastIndex) {
            ListRow(sorted[i].name, onClick = { onSelect(sorted[i].key) }, subtitle = datasets(sorted[i].count))
        }
    }
}

private fun LazyListScope.entryRows(found: Found, live: Boolean, onOpen: (CatalogueEntry) -> Unit) {
    val entries = found.entries
    // Headings only while the list is in catalogue order; a search ranks by match instead.
    val grouped = found.query.isEmpty() && !live
    fun heading(i: Int): String? = entries.getOrNull(i)?.group?.takeIf { grouped }?.let { group ->
        if (found.topic == null) group else group.substringAfter(" · ", "").ifEmpty { null }
    }
    if (live && found.query.isEmpty()) item(key = "newest") { SectionTitle("Recently updated") }
    items(entries.size, key = { entries[it].id }) { i ->
        val entry = entries[i]
        val heading = heading(i)
        val first = i == 0 || heading != heading(i - 1)
        val last = i == entries.lastIndex || heading != heading(i + 1)
        Column {
            if (first && heading != null) SectionTitle(heading, Modifier.padding(top = if (i == 0) 0.dp else 14.dp))
            CardSlice(first, last) {
                ListRow(
                    entry.title,
                    onClick = { onOpen(entry) },
                    subtitle = listOfNotNull(
                        entry.agency?.takeIf { it != found.topic },
                        entry.topic?.takeIf { !grouped && it != entry.agency && it != found.topic },
                        entry.updated,
                        entry.formats,
                    ).joinToString(" · "),
                )
            }
        }
    }
}
