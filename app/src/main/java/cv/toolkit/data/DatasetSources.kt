package cv.toolkit.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.util.Locale

/** A problem that already says, in words for the user, what happened and what to do. */
class DatasetException(message: String) : Exception(message)

/** One part of a dataset. Statistical ones have a single table; others hold a file for each year. */
data class DatasetFile(
    val id: String,
    val name: String,
    val format: String,
    val url: String?,
    val updated: String? = null,
    val inDatastore: Boolean = false,
)

data class DatasetInfo(
    val title: String,
    val webUrl: String,
    val description: String? = null,
    /** Label and value: agency, last update, period covered. */
    val details: List<Pair<String, String>> = emptyList(),
    /** Heading and text: how the figures were made and what to watch out for. */
    val notes: List<Pair<String, String>> = emptyList(),
    val files: List<DatasetFile> = emptyList(),
    val columns: Map<String, ColumnMeta> = emptyMap(),
    val names: Map<String, String> = emptyMap(),
)

/** Some rows of a table and where the rest of them are. */
data class TablePage(
    val table: RawTable,
    /** Offset of the rows that follow, or null when these are the last. */
    val next: Int?,
    /** How many rows there are in all, when the source says. */
    val total: Int? = null,
    /** Every value of the columns with few enough to list, when the source knows more than these rows show. */
    val choices: Map<String, List<String>> = emptyMap(),
    /** Set when rows are left out that cannot be loaded here. */
    val remark: String? = null,
) {
    val complete: Boolean get() = next == null && remark == null
}

interface TableSource {
    /** True when asking for filtered rows costs no request to a rate-limited service. */
    val filtersLocally: Boolean get() = false

    /** Rows from [offset] on, keeping only those with the values in [filters]. */
    suspend fun page(offset: Int, filters: Map<String, String> = emptyMap(), refresh: Boolean = false): TablePage
}

interface DatasetSource {
    /** Name of the catalogue, for credits: "data.gov.sg". */
    val name: String

    suspend fun info(refresh: Boolean): DatasetInfo

    /** The rows of [file], or null when it is a kind of file this app cannot show as a table. */
    fun table(info: DatasetInfo, file: DatasetFile): TableSource?
}

// ─── Reading JSON ───────────────────────────────────────────────────────────

internal fun JsonObject.text(name: String): String? =
    get(name)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.ifEmpty { null }

internal fun JsonObject.child(name: String): JsonObject? = get(name) as? JsonObject

internal fun JsonObject.children(name: String): List<JsonObject> =
    (get(name) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

internal suspend fun jsonAt(url: String, refresh: Boolean, headers: Map<String, String> = emptyMap(), maxAgeMinutes: Int = 60): JsonElement {
    val body = OpenData.text(url, refresh, maxAgeMinutes, headers)
    return withContext(Dispatchers.Default) { JsonParser.parseString(body) }
}

internal suspend fun jsonObjectAt(url: String, refresh: Boolean, headers: Map<String, String> = emptyMap(), maxAgeMinutes: Int = 60): JsonObject =
    jsonAt(url, refresh, headers, maxAgeMinutes) as? JsonObject ?: throw UnreadableTableException()

private val Tag = Regex("<[^>]{1,200}>")
private val MarkdownLink = Regex("\\[([^]]+)]\\((?:https?:|mailto:)[^)]*\\)")

/** Descriptions arrive as HTML, Markdown or plain text; this leaves the words and the paragraphs. */
fun plainText(text: String): String = text
    .replace(Regex("(?i)<br ?/?>|</li>|</tr>|<[uo]l[^>]*>"), "\n")
    .replace(Regex("(?i)</p>|</h\\d>|</[uo]l>"), "\n\n")
    .replace(Regex("(?i)<li[^>]*>"), "• ")
    .replace(Tag, "")
    .replace(MarkdownLink, "$1")
    .replace(Regex("\\*\\*|__|(?m)^#{1,6} "), "")
    .replace(Regex("(?m)^ *[-*] +"), "• ")
    .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
    .replace("\r", "")
    .replace(Regex("[ \\t]+"), " ")
    .replace(Regex(" ?\\n ?"), "\n")
    .replace(Regex("\\n{3,}"), "\n\n")
    .trim()

/** "2026-12-25T02:10:18+08:00" → "25 Dec 2026"; anything else comes back as it is. */
fun readableDate(text: String?): String? =
    text?.trim()?.ifEmpty { null }?.let { parsePeriod(it)?.label() ?: it }

// ─── Datastores ─────────────────────────────────────────────────────────────

/** Tables that data.gov.sg and CKAN catalogues keep in a queryable store. */
class DatastoreTable(
    private val api: String,
    private val resourceId: String,
    private val sort: String? = null,
) : TableSource {
    override suspend fun page(offset: Int, filters: Map<String, String>, refresh: Boolean): TablePage {
        // The period of a table with a column per year does not exist in the store.
        val stored = filters - PERIOD_COLUMN
        val url = "$api/datastore_search".toHttpUrl().newBuilder()
            .addQueryParameter("resource_id", resourceId)
            .addQueryParameter("limit", "$PAGE")
            .addQueryParameter("offset", "$offset")
            .apply {
                if (sort != null) addQueryParameter("sort", sort)
                if (stored.isNotEmpty()) addQueryParameter("filters", OpenData.gson.toJson(stored))
            }
            .build()
        val result = jsonObjectAt("$url", refresh).child("result") ?: throw UnreadableTableException()
        return withContext(Dispatchers.Default) { readDatastore(result, offset) }
    }

    companion object {
        const val PAGE = 3000
    }
}

fun readDatastore(result: JsonObject, offset: Int): TablePage {
    val records = result.children("records")
    val names = result.children("fields").mapNotNull { it.text("id") }.filterNot { it == "_id" || it == "_full_text" }
    if (names.isEmpty()) throw UnreadableTableException()
    val rows = records.map { record -> names.map { record.text(it).orEmpty() } }
    val total = result.text("total")?.toIntOrNull()
    val end = offset + records.size
    val more = records.isNotEmpty() && if (total != null) end < total else records.size >= DatastoreTable.PAGE
    val raw = RawTable(names, rows)
    val long = unpivot(raw)
    return TablePage(long, next = if (more) end else null, total = if (long === raw) total else null)
}

// ─── Files ──────────────────────────────────────────────────────────────────

private val ReadableFormats = listOf("CSV", "TSV", "XLSX", "GEOJSON", "JSON")

fun isReadableFormat(format: String) = format in ReadableFormats

/** One name for the many ways publishers write a format; falls back on the file name in the address. */
fun normalFormat(format: String?, url: String?): String {
    val text = format.orEmpty().trim().uppercase(Locale.US).removePrefix(".").substringAfterLast('/')
    return when {
        text.startsWith("VND.OPENXMLFORMATS") -> "XLSX"
        text == "VND.MS-EXCEL" -> "XLS"
        text == "TAB" || text == "TAB-SEPARATED-VALUES" -> "TSV"
        text.isNotEmpty() -> text
        else -> url.orEmpty().substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
            .uppercase(Locale.US).takeIf { it.length in 2..5 } ?: "File"
    }
}

/** A table in a file, downloaded once and read from the phone's cache after that. */
class FileTable(private val urls: List<String>, private val format: String, private val folder: File) : TableSource {
    override val filtersLocally get() = true

    private var whole: TablePage? = null

    override suspend fun page(offset: Int, filters: Map<String, String>, refresh: Boolean): TablePage {
        if (refresh) whole = null
        // Files other than CSV are held in full, so filtering them again finds nothing new.
        whole?.let { return it }
        val download = downloadFirst(refresh)
        return withContext(Dispatchers.IO) {
            if (format == "CSV" || format == "TSV") {
                val scan = openText(download.file.inputStream()).use { scanCsv(it, filters) }
                val long = unpivot(scan.table)
                val remark = when {
                    download.remark != null -> download.remark
                    !scan.complete -> String.format(Locale.US, "Based on the first %,d of %,d rows. Pick filters to look at the rest.", scan.rows.size, scan.matching)
                    else -> null
                }
                TablePage(long, null, if (long === scan.table) scan.matching else null, if (long === scan.table) scan.choices else emptyMap(), remark)
            } else {
                val table = when (format) {
                    "XLSX" -> readXlsx(download.file)
                    else -> openText(download.file.inputStream()).use(::readJsonTable)
                }
                TablePage(unpivot(table), null).also { whole = it }
            }
        }
    }

    private suspend fun downloadFirst(refresh: Boolean): Download {
        urls.dropLast(1).forEach { url ->
            try {
                return downloadDataset(url, format, folder, refresh)
            } catch (e: HttpStatusException) {
                if (e.code != 404) throw e
            }
        }
        return downloadDataset(urls.last(), format, folder, refresh)
    }
}

// ─── data.gov.my ────────────────────────────────────────────────────────────

private const val MALAYSIA_API = "https://api.data.gov.my/data-catalogue/"
private const val MALAYSIA_META = "https://raw.githubusercontent.com/data-gov-my/datagovmy-meta/main/data-catalogue"

private val FieldTag = Regex("\\s*\\[([^]]*)]\\s*(.*)", RegexOption.DOT_MATCHES_ALL)

/** "[Float, RM mil] Value of exports" → a number in RM mil, described as "Value of exports". */
fun malaysiaColumn(title: String?, description: String?): ColumnMeta {
    val (tag, text) = FieldTag.matchEntire(description.orEmpty())?.destructured ?: return ColumnMeta(title, description?.let(::plainText))
    val kind = when (tag.substringBefore(',').trim().lowercase(Locale.US)) {
        "date", "timestamp" -> ColumnKind.DATE
        "integer", "float", "numeric" -> ColumnKind.NUMBER
        "categorical", "kategori", "boolean" -> ColumnKind.CATEGORY
        "string" -> ColumnKind.TEXT
        else -> null
    }
    val unit = tag.substringAfter(',', "").trim().ifEmpty { null }
    return ColumnMeta(title, plainText(text), kind, unit)
}

class MalaysiaDataset(private val id: String, private val title: String, private val folder: File) : DatasetSource {
    override val name = "data.gov.my"
    private val webUrl = "https://data.gov.my/data-catalogue/$id"

    override suspend fun info(refresh: Boolean): DatasetInfo = try {
        readMalaysiaInfo(jsonObjectAt("$MALAYSIA_META/$id.json", refresh), id, title, webUrl)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // The description is a separate file; the figures load without it.
        DatasetInfo(title, webUrl, files = listOf(DatasetFile(id, title, "API", null, inDatastore = true)))
    }

    override fun table(info: DatasetInfo, file: DatasetFile): TableSource =
        if (file.url != null) FileTable(malaysiaFileUrls(file.url, file.updated), "CSV", folder)
        else MalaysiaApiTable(id, info.columns)
}

/** Files kept a year or a month at a time have a pattern in their address; the year comes from the last update. */
fun malaysiaFileUrls(link: String, dataAsOf: String?): List<String> {
    if ("YYYY" !in link) return listOf(link)
    val date = dataAsOf.orEmpty()
    fun with(part: String) = link.replace(Regex("YYYY(-MM)?(-DD)?"), part)
    return listOf(with(date.take(4)), with(date.take(7))).distinct()
}

fun readMalaysiaInfo(meta: JsonObject, id: String, title: String, webUrl: String): DatasetInfo {
    val columns = meta.children("fields").mapNotNull { field ->
        field.text("name")?.let { it to malaysiaColumn(field.text("title_en"), field.text("description_en")) }
    }.toMap()
    val asOf = meta.text("data_as_of")
    // The API keeps an outdated copy of the datasets marked this way, so those are read from their file.
    val link = meta.text("link_csv")?.takeIf { meta.text("exclude_openapi") == "true" }
    val agencies = (meta.get("data_source") as? JsonArray)?.mapNotNull { if (it.isJsonPrimitive) it.asString else null }.orEmpty()
    val name = meta.text("title_en") ?: title
    return DatasetInfo(
        title = name,
        webUrl = webUrl,
        description = meta.text("description_en")?.let(::plainText),
        details = listOfNotNull(
            agencies.joinToString(", ").ifEmpty { null }?.let { "Published by" to it },
            asOf?.let { "Data up to" to readableDate(it).orEmpty() },
            readableDate(meta.text("last_updated"))?.let { "Last updated" to it },
            readableDate(meta.text("next_update"))?.let { "Next update" to it },
        ),
        notes = listOfNotNull(
            meta.text("methodology_en")?.let { "How it is measured" to plainText(it) },
            meta.text("caveat_en")?.let { "Keep in mind" to plainText(it) },
        ),
        files = listOf(DatasetFile(id, name, if (link == null) "API" else "CSV", link, asOf, inDatastore = link == null)),
        columns = columns,
        names = meta.child("translations_en")?.let(::textFields).orEmpty(),
    )
}

private class MalaysiaApiTable(private val id: String, private val columns: Map<String, ColumnMeta>) : TableSource {
    private var sortByDate = columns.isEmpty() || columns["date"] != null

    override suspend fun page(offset: Int, filters: Map<String, String>, refresh: Boolean): TablePage {
        val rows = try {
            load(offset, filters, refresh)
        } catch (e: HttpStatusException) {
            // Without a description there is no telling whether the table has dates to sort by.
            if (e.code != 400 || !sortByDate) throw e
            sortByDate = false
            load(offset, filters, refresh)
        }
        return withContext(Dispatchers.Default) {
            val records = rows.map(::textFields)
            val names = LinkedHashSet<String>()
            val present = records.flatMapTo(HashSet()) { it.keys }
            names.addAll(columns.keys.filter { it in present })
            records.forEach { names.addAll(it.keys) }
            val table = RawTable(names.toList(), records.map { record -> names.map { record[it].orEmpty() } })
            val more = rows.size >= PAGE
            TablePage(table, if (more) offset + rows.size else null, if (more) null else offset + rows.size)
        }
    }

    private suspend fun load(offset: Int, filters: Map<String, String>, refresh: Boolean): List<JsonObject> {
        // Commas and @ separate filters in this API, so a value that holds one is filtered on the phone instead.
        val filter = filters.filter { (_, value) -> ',' !in value && '@' !in value }.map { (column, value) -> "$value@$column" }
        val url = MALAYSIA_API.toHttpUrl().newBuilder()
            .addQueryParameter("id", id)
            .addQueryParameter("limit", "$PAGE")
            .apply {
                if (sortByDate) addQueryParameter("sort", "-date")
                if (offset > 0) addQueryParameter("offset", "$offset")
                if (filter.isNotEmpty()) addQueryParameter("filter", filter.joinToString(","))
            }
            .build()
        return (jsonAt("$url", refresh) as? JsonArray)?.filterIsInstance<JsonObject>() ?: throw UnreadableTableException()
    }

    private companion object {
        const val PAGE = 3000
    }
}

// ─── data.gov.sg ────────────────────────────────────────────────────────────

private const val SINGAPORE_META = "https://api-production.data.gov.sg/v2/public/api/datasets"
private const val SINGAPORE_FILES = "https://api-open.data.gov.sg/v1/public/api/datasets"

/** How many datasets data.gov.sg lists today. */
suspend fun singaporeDatasetCount(headers: Map<String, String>): Int =
    jsonObjectAt("$SINGAPORE_META?page=1", refresh = false, headers = headers, maxAgeMinutes = 24 * 60)
        .child("data")?.text("totalRowCount")?.toIntOrNull() ?: 0

class SingaporeDataset(private val id: String, private val title: String, private val folder: File) : DatasetSource {
    override val name = "data.gov.sg"

    override suspend fun info(refresh: Boolean): DatasetInfo {
        val data = jsonObjectAt("$SINGAPORE_META/$id/metadata", refresh).child("data") ?: throw UnreadableTableException()
        return readSingaporeInfo(data, id, title)
    }

    override fun table(info: DatasetInfo, file: DatasetFile): TableSource? = when (file.format) {
        "CSV" -> DatastoreTable(
            "https://data.gov.sg/api/action",
            id,
            // Newest first, so that a long table opens on its latest rows.
            info.columns.entries.firstOrNull { (name, meta) -> meta.kind == ColumnKind.DATE && name.matches(Regex("[A-Za-z0-9_]+")) }
                ?.let { "${it.key} desc" },
        )
        "XLSX", "GEOJSON" -> SingaporeFile(file.format)
        else -> null
    }

    private inner class SingaporeFile(private val format: String) : TableSource {
        override val filtersLocally get() = true
        private var file: FileTable? = null

        override suspend fun page(offset: Int, filters: Map<String, String>, refresh: Boolean): TablePage {
            val table = file?.takeIf { !refresh } ?: run {
                val answer = jsonObjectAt("$SINGAPORE_FILES/$id/poll-download", refresh = true)
                val url = answer.child("data")?.text("url") ?: throw DatasetException("The file is being prepared. Try again in a moment.")
                FileTable(listOf(url), format, folder).also { file = it }
            }
            return table.page(offset, filters, refresh)
        }
    }
}

fun readSingaporeInfo(data: JsonObject, id: String, title: String): DatasetInfo {
    val from = readableDate(data.text("coverageStart"))
    val to = readableDate(data.text("coverageEnd"))
    val columns = data.child("columnMetadata")?.child("metaMapping")?.entrySet().orEmpty()
        .mapNotNull { (_, value) -> value as? JsonObject }
        .sortedBy { it.text("index")?.toIntOrNull() ?: 0 }
        .mapNotNull { column -> column.text("name")?.let { it to singaporeColumn(column.text("columnTitle"), column.text("dataType")) } }
        .toMap()
    val name = data.text("name") ?: title
    return DatasetInfo(
        title = name,
        webUrl = "https://data.gov.sg/datasets/$id/view",
        description = data.text("description")?.let(::plainText),
        details = listOfNotNull(
            data.text("managedBy")?.let { "Published by" to it },
            readableDate(data.text("lastUpdatedAt"))?.let { "Last updated" to it },
            if (from != null && to != null) "Covers" to "$from to $to" else null,
        ),
        files = listOf(DatasetFile(id, name, normalFormat(data.text("format"), null), null)),
        columns = columns,
    )
}

private fun singaporeColumn(title: String?, type: String?): ColumnMeta {
    val text = type.orEmpty()
    val kind = when {
        // "Month (YYYY-MM)", "Date (YYYY-MM-DD)", "Quarter (YYYY-QN)"
        "YYYY" in text || text.startsWith("Date") -> ColumnKind.DATE
        text.startsWith("Num") || text.startsWith("Int") -> ColumnKind.NUMBER
        else -> null
    }
    return ColumnMeta(title, kind = kind)
}

// ─── CKAN: data.gov.ie and catalog.sarawak.gov.my ───────────────────────────

enum class CkanSite(val label: String, val api: String, val page: String) {
    IRELAND("data.gov.ie", "https://data.gov.ie/api/3/action", "https://data.gov.ie/dataset/"),
    SARAWAK("catalog.sarawak.gov.my", "https://catalog.sarawak.gov.my/api/3/action", "https://catalog.sarawak.gov.my/dataset/"),
}

class CkanDataset(private val site: CkanSite, private val id: String, private val title: String, private val folder: File) : DatasetSource {
    override val name = site.label

    override suspend fun info(refresh: Boolean): DatasetInfo {
        val url = "${site.api}/package_show".toHttpUrl().newBuilder().addQueryParameter("id", id).build()
        val result = jsonObjectAt("$url", refresh).child("result") ?: throw UnreadableTableException()
        return readCkanInfo(result, title, site.page)
    }

    override fun table(info: DatasetInfo, file: DatasetFile): TableSource? = when {
        // Spreadsheets are laid out for reading, and the store takes their title for the header.
        file.inDatastore && file.format != "XLSX" -> DatastoreTable(site.api, file.id)
        file.url != null && isReadableFormat(file.format) -> FileTable(listOf(file.url), file.format, folder)
        else -> null
    }
}

/** The English text of a field that may come translated. */
internal fun JsonObject.english(name: String): String? =
    child("${name}_translated")?.text("en") ?: text(name)

fun readCkanInfo(result: JsonObject, title: String, page: String): DatasetInfo {
    val name = result.english("title") ?: title
    val files = result.children("resources").mapNotNull { resource ->
        val url = resource.text("url") ?: resource.text("download_url")
        DatasetFile(
            id = resource.text("id") ?: return@mapNotNull null,
            name = resource.english("name") ?: resource.text("description") ?: name,
            format = normalFormat(resource.text("format"), url),
            url = url,
            updated = readableDate(resource.text("last_modified") ?: resource.text("created")),
            inDatastore = resource.text("datastore_active") == "true",
        )
    }
    return DatasetInfo(
        title = name,
        webUrl = page + (result.text("name") ?: result.text("id").orEmpty()),
        description = result.english("notes")?.let(::plainText)?.takeIf { it != name },
        details = listOfNotNull(
            result.child("organization")?.text("title")?.let { "Published by" to it },
            readableDate(result.text("metadata_modified"))?.let { "Last updated" to it },
            result.text("frequency")?.let { "Update frequency" to it },
            result.text("license_title")?.let { "Licence" to it },
        ),
        files = files,
    )
}

private val YearInName = Regex("(?:19|20)\\d\\d")

/** The file to open first: one the app can read, the easiest format, and the latest year. */
fun defaultFile(files: List<DatasetFile>): DatasetFile? {
    fun rank(file: DatasetFile) = when {
        file.format in ReadableFormats -> ReadableFormats.indexOf(file.format)
        file.inDatastore -> 0
        else -> ReadableFormats.size
    }
    val best = files.minOfOrNull(::rank) ?: return null
    return files.filter { rank(it) == best }.maxByOrNull { file ->
        YearInName.findAll(file.name).maxOfOrNull { it.value.toInt() } ?: 0
    }
}
