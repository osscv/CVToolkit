package cv.toolkit.data

import android.content.Context
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Locale

data class CatalogueEntry(
    val id: String,
    val title: String,
    val agency: String? = null,
    /** When it was last updated, or how often it is, ready to show. */
    val updated: String? = null,
    val formats: String? = null,
    /** Heading this entry goes under when the whole catalogue is listed. */
    val group: String? = null,
    val topic: String? = null,
)

data class Topic(val key: String, val name: String, val count: Int)

data class CataloguePage(
    val entries: List<CatalogueEntry>,
    val total: Int,
    /** Offset of the entries that follow, or null when these are the last. */
    val next: Int?,
    /** Topics of everything that matches the search, or null when the answer does not say. */
    val topics: List<Topic>?,
)

interface CatalogueSource {
    /** Short name that keeps the recently opened datasets of each catalogue apart. */
    val key: String
    val credit: String
    val searchHint: String

    /** What the topics are: "Topic" or "Agency". */
    val topicLabel: String

    /** False for a list that comes with the app, where asking again would change nothing. */
    val live: Boolean get() = true

    /** Open on the topics themselves instead of on datasets that share nothing but their place in the list. */
    val opensOnTopics: Boolean get() = false

    suspend fun page(query: String, topic: String?, offset: Int, refresh: Boolean): CataloguePage
}

// ─── Catalogues that come with the app ──────────────────────────────────────

/** A catalogue listed in the app, for sites whose API cannot search. */
class BundledCatalogue(
    override val key: String,
    override val credit: String,
    override val searchHint: String,
    override val topicLabel: String,
    override val opensOnTopics: Boolean = false,
    private val load: suspend () -> List<CatalogueEntry>,
) : CatalogueSource {
    override val live get() = false

    override suspend fun page(query: String, topic: String?, offset: Int, refresh: Boolean): CataloguePage {
        val all = load()
        return withContext(Dispatchers.Default) { pageOf(all, query, topic, offset) }
    }
}

private const val BUNDLED_PAGE = 60

/** One page of [all] after searching and filtering, with the topics counted over the whole search. */
fun pageOf(all: List<CatalogueEntry>, query: String, topic: String?, offset: Int, size: Int = BUNDLED_PAGE): CataloguePage {
    val found = searchCatalogue(all, query)
    val topics = found.groupingBy { it.topic.orEmpty() }.eachCount().filterKeys { it.isNotEmpty() }.map { (name, count) -> Topic(name, name, count) }
    val shown = if (topic == null) found else found.filter { it.topic == topic }
    val end = minOf(offset + size, shown.size)
    return CataloguePage(
        entries = if (offset >= shown.size) emptyList() else shown.subList(offset, end),
        total = shown.size,
        next = end.takeIf { it < shown.size },
        topics = topics,
    )
}

/** Entries that hold every word of [query]. Those with all the words in the title come first. */
fun searchCatalogue(all: List<CatalogueEntry>, query: String): List<CatalogueEntry> {
    val words = query.lowercase(Locale.ROOT).split(Regex("[\\s_]+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return all
    val inTitle = ArrayList<CatalogueEntry>()
    val elsewhere = ArrayList<CatalogueEntry>()
    for (entry in all) {
        val title = entry.title.lowercase(Locale.ROOT)
        if (words.all { it in title }) {
            inTitle.add(entry)
        } else {
            val rest = "$title ${entry.id} ${entry.agency} ${entry.topic} ${entry.group}".lowercase(Locale.ROOT)
            if (words.all { it in rest }) elsewhere.add(entry)
        }
    }
    return inTitle + elsewhere
}

/** Topic, subtopic, id, title, agency and frequency on each line. */
fun readMalaysiaList(text: String): List<CatalogueEntry> = text.lineSequence().mapNotNull { line ->
    val cells = line.split('\t')
    if (cells.size < 6) return@mapNotNull null
    CatalogueEntry(
        id = cells[2],
        title = cells[3],
        agency = cells[4].ifEmpty { null },
        updated = cells[5].ifEmpty { null },
        group = if (cells[1].isEmpty() || cells[1] == cells[0]) cells[0] else "${cells[0]} · ${cells[1]}",
        topic = cells[0],
    )
}.toList()

/** Agency names on the first line, then id, agency number, format and title on each line. */
fun readSingaporeList(text: String): List<CatalogueEntry> {
    val lines = text.lineSequence().iterator()
    if (!lines.hasNext()) return emptyList()
    val agencies = lines.next().split('\t')
    return lines.asSequence().mapNotNull { line ->
        val cells = line.split('\t')
        val agency = cells.getOrNull(1)?.toIntOrNull()?.let(agencies::getOrNull)
        if (cells.size < 4 || agency == null) return@mapNotNull null
        CatalogueEntry(cells[0], cells[3], agency = agency, formats = cells[2], group = agency, topic = agency)
    }.toList()
}

/** The lists change only with the app, so each is read once. */
object BundledLists {
    private val lists = HashMap<String, List<CatalogueEntry>>()

    suspend fun malaysia(context: Context) = read(context, "my_datasets.tsv", ::readMalaysiaList)
    suspend fun singapore(context: Context) = read(context, "sg_datasets.tsv", ::readSingaporeList)

    private suspend fun read(context: Context, asset: String, parse: (String) -> List<CatalogueEntry>): List<CatalogueEntry> {
        synchronized(lists) { lists[asset] }?.let { return it }
        val list = withContext(Dispatchers.IO) { parse(context.assets.open(asset).bufferedReader().use { it.readText() }) }
        synchronized(lists) { lists[asset] = list }
        return list
    }
}

// ─── CKAN catalogues ────────────────────────────────────────────────────────

class CkanCatalogue(private val site: CkanSite) : CatalogueSource {
    override val key = site.name.lowercase(Locale.US)
    override val credit = site.label
    override val searchHint = "Search datasets"
    override val topicLabel = "Topic"

    private val facet = if (site == CkanSite.IRELAND) "theme" else "groups"

    override suspend fun page(query: String, topic: String?, offset: Int, refresh: Boolean): CataloguePage {
        val words = searchWords(query)
        val url = "${site.api}/package_search".toHttpUrl().newBuilder()
            .addQueryParameter("rows", "$PAGE")
            .addQueryParameter("start", "$offset")
            .addQueryParameter("facet.field", "[\"$facet\"]")
            .addQueryParameter("facet.limit", "50")
            .apply {
                if (words.isNotEmpty()) addQueryParameter("q", words) else addQueryParameter("sort", "metadata_modified desc")
                if (topic != null) addQueryParameter("fq", "$facet:\"${topic.replace("\"", "")}\"")
            }
            .build()
        val result = jsonObjectAt("$url", refresh, maxAgeMinutes = 30).child("result") ?: throw UnreadableTableException()
        return withContext(Dispatchers.Default) { readCkanPage(result, facet, offset, filtered = topic != null) }
    }

    private companion object {
        const val PAGE = 30
    }
}

private val SearchSyntax = Regex("[^\\p{L}\\p{N}\\s]+")

/** What the user typed as plain words: brackets, quotes and colons mean something to the search server. */
fun searchWords(query: String): String = query.replace(SearchSyntax, " ").trim().replace(Regex("\\s+"), " ")

fun readCkanPage(result: JsonObject, facet: String, offset: Int, filtered: Boolean): CataloguePage {
    val packages = result.children("results")
    val total = result.text("count")?.toIntOrNull() ?: 0
    val end = offset + packages.size
    return CataloguePage(
        entries = packages.mapNotNull(::ckanEntry),
        total = total,
        next = end.takeIf { packages.isNotEmpty() && it < total },
        // With a topic picked the server counts only that one.
        topics = if (filtered) null else result.child("search_facets")?.child(facet)?.children("items").orEmpty()
            .mapNotNull { item ->
                val key = item.text("name") ?: return@mapNotNull null
                Topic(key, item.text("display_name") ?: key, item.text("count")?.toIntOrNull() ?: 0)
            }
            .sortedByDescending { it.count },
    )
}

private fun ckanEntry(item: JsonObject): CatalogueEntry? {
    val formats = item.children("resources")
        .map { normalFormat(it.text("format"), it.text("url")) }
        .distinct()
        .sortedByDescending(::isReadableFormat)
    return CatalogueEntry(
        id = item.text("id") ?: return null,
        title = item.english("title") ?: item.text("name") ?: return null,
        agency = item.child("organization")?.text("title"),
        updated = readableDate(item.text("metadata_modified")),
        formats = when {
            formats.isEmpty() -> null
            formats.size > 3 -> formats.take(3).joinToString(", ") + " +${formats.size - 3}"
            else -> formats.joinToString(", ")
        },
    )
}
