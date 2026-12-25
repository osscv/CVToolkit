package cv.toolkit.screens

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cv.toolkit.data.ColumnKind
import cv.toolkit.data.Combine
import cv.toolkit.data.DatasetColumn
import cv.toolkit.data.DatasetInfo
import cv.toolkit.data.OpenData
import cv.toolkit.data.RawTable
import cv.toolkit.data.SeriesPoint
import cv.toolkit.data.SeriesStats
import cv.toolkit.data.TablePage
import cv.toolkit.data.TableSource
import cv.toolkit.data.TypedTable
import cv.toolkit.data.ViewChoice
import cv.toolkit.data.buildSeries
import cv.toolkit.data.compareAtLatest
import cv.toolkit.data.defaultChoice
import cv.toolkit.data.defaultFilters
import cv.toolkit.data.displayPrecision
import cv.toolkit.data.figureUnit
import cv.toolkit.data.filterColumns
import cv.toolkit.data.filtered
import cv.toolkit.data.readPeriod
import cv.toolkit.data.seriesStats
import cv.toolkit.data.splitTotal
import cv.toolkit.data.typeColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A category column the figures can be held at one value of. */
data class FilterChoice(val column: DatasetColumn, val values: List<String>)

/** The other values of a filter at the latest date. */
data class Comparison(val column: DatasetColumn, val period: String, val points: List<SeriesPoint>)

/** What the user asked for. Null means the default for this table. */
data class DatasetRequest(
    val choice: ViewChoice? = null,
    val combine: Combine = Combine.AVERAGE,
    /** Years back from the latest date, or null for all of them. */
    val years: Int? = null,
)

/** Everything the page shows, worked out off the main thread. */
class DatasetFigures(
    private val whole: TypedTable,
    val table: TypedTable,
    val choice: ViewChoice,
    val values: List<DatasetColumn>,
    val alongs: List<DatasetColumn>,
    val filters: List<FilterChoice>,
    val points: List<SeriesPoint>,
    /** The entry that sums up all [points], when the table has one: "Total" next to its parts. */
    val overall: SeriesPoint?,
    val stats: SeriesStats?,
    val unit: String?,
    /** Several rows share a step and were averaged or added up. */
    val combined: Boolean,
    /** Spans worth offering: only those shorter than the data and long enough to draw. */
    val spans: List<Int>,
    val rows: List<List<String>>,
    /** Rows in the whole table, when the source says. */
    val total: Int?,
    val loaded: Int,
    val hasMore: Boolean,
    val remark: String?,
) {
    val value: DatasetColumn? get() = table.column(choice.value)
    val along: DatasetColumn? get() = table.column(choice.along)
    val isTrend: Boolean get() = along?.kind == ColumnKind.DATE

    /** A choice for a new "along" column: the filters that suited the old one may not fit. */
    fun alongWith(column: String) = ViewChoice(choice.value, column, defaultFilters(whole, choice.value, column))
}

/** Loads one table and works out its figures. Later requests replace earlier ones. */
@Stable
class DatasetState(private val source: TableSource, private val info: DatasetInfo) {
    var figures by mutableStateOf<DatasetFigures?>(null)
        private set
    var comparisons by mutableStateOf<List<Comparison>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set

    /** The figures shown are right but more rows are on their way. */
    var working by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var base: TablePage? = null
    private var typed: TypedTable? = null

    /** Rows asked for with filters on, when the plain ones hold too few of them. */
    private var narrowed: Pair<Map<String, String>, TablePage>? = null

    suspend fun load(request: DatasetRequest, refresh: Boolean) = guarded {
        loading = base == null || refresh
        val page = source.page(0, refresh = refresh)
        base = page
        narrowed = null
        typed = withContext(Dispatchers.Default) { typeColumns(page.table, info.columns, info.names, page.choices) }
        update(request)
    }

    suspend fun show(request: DatasetRequest) {
        if (base != null) guarded { update(request) }
    }

    /** Adds the rows that follow the ones already here. */
    suspend fun more(request: DatasetRequest) = guarded {
        val (filters, page) = narrowed ?: (emptyMap<String, String>() to (base ?: return@guarded))
        val next = page.next ?: return@guarded
        working = true
        val following = source.page(next, filters)
        val joined = following.copy(table = RawTable(page.table.columns, page.table.rows + aligned(following.table, page.table.columns)))
        if (narrowed != null) narrowed = filters to joined else base = joined
        typed = typed?.copy(raw = checkNotNull(base).table)
        update(request)
    }

    private suspend fun guarded(work: suspend () -> Unit) {
        error = null
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = OpenData.describe(e)
        }
        loading = false
        working = false
    }

    private suspend fun update(request: DatasetRequest) {
        val all = typed ?: return
        val page = base ?: return
        val choice = request.choice ?: withContext(Dispatchers.Default) { defaultChoice(all) }
        val held = narrowed?.takeIf { it.first == choice.filters }
        if (held == null) narrowed = null
        val shown = held?.second ?: page
        val first = compute(all, shown, choice, request)
        figures = first
        loading = false

        val sparse = first.isTrend && first.points.size < ENOUGH_POINTS
        if (held == null && !page.complete && choice.filters.isNotEmpty() && (source.filtersLocally || sparse)) {
            working = true
            val answer = source.page(0, choice.filters)
            narrowed = choice.filters to answer
            figures = compute(all, answer, choice, request)
        }
        comparisons = compare(all, page, choice)
        working = false
    }

    private suspend fun compute(
        all: TypedTable,
        shown: TablePage,
        choice: ViewChoice,
        request: DatasetRequest,
    ): DatasetFigures = withContext(Dispatchers.Default) {
        val table = all.copy(raw = shown.table)
        val along = table.column(choice.along)
        var points = buildSeries(table, choice, request.combine)
        val combined = points.any { it.rows > 1 }
        // The oldest step of a table loaded in part is cut short, which would skew its total or average.
        if (along?.kind == ColumnKind.DATE && combined && shown.next != null && points.size > 2) points = points.drop(1)
        val spans = if (along?.kind == ColumnKind.DATE) spansOf(points) else emptyList()
        var overall: SeriesPoint? = null
        if (along?.kind != ColumnKind.DATE) splitTotal(points).let { (total, parts) -> overall = total; points = parts }
        val visible = request.years?.takeIf { it in spans }?.let { lastYears(points, it) } ?: points
        DatasetFigures(
            whole = all,
            table = table,
            choice = choice,
            values = table.ofKind(ColumnKind.NUMBER),
            alongs = table.ofKind(ColumnKind.DATE, ColumnKind.CATEGORY, ColumnKind.TEXT).filter { column ->
                column.kind != ColumnKind.TEXT || column.name == choice.along
            },
            filters = filterColumns(all, choice.along).map { FilterChoice(it, all.valuesOf(it.name)) },
            points = visible,
            overall = overall,
            stats = seriesStats(visible),
            unit = figureUnit(table, choice),
            combined = combined,
            spans = spans,
            rows = shown.table.filtered(choice.filters),
            total = shown.total,
            loaded = shown.table.rows.size,
            hasMore = shown.next != null,
            remark = shown.remark,
        )
    }

    /** The latest figure next to its siblings, for each of the first filters it makes sense for. */
    private suspend fun compare(all: TypedTable, page: TablePage, choice: ViewChoice): List<Comparison> {
        val along = all.column(choice.along)?.takeIf { it.kind == ColumnKind.DATE } ?: return emptyList()
        if (page.table.rows.isEmpty()) return emptyList()
        val index = all.raw.index(along.name)
        val precision = withContext(Dispatchers.Default) {
            displayPrecision(all.valuesOf(along.name).mapNotNull(::readPeriod))
        }
        val held = filterColumns(all, choice.along).filter { it.name in choice.filters }.take(MAX_COMPARISONS)
        return held.mapNotNull { column ->
            val rows = when {
                page.complete -> page.table
                source.filtersLocally -> source.page(0, choice.filters - column.name).table
                // Rows come newest first, so once an older date follows, the latest one is all here.
                page.table.rows.first()[index] != page.table.rows.last()[index] -> page.table
                else -> return@mapNotNull null
            }
            withContext(Dispatchers.Default) { compareAtLatest(all.copy(raw = rows), choice, column.name) }
                ?.let { (period, points) -> Comparison(column, period.label(precision), points) }
        }
    }

    private companion object {
        const val ENOUGH_POINTS = 12
        const val MAX_COMPARISONS = 3
    }
}

/** Later pages of an API can list their columns in another order, or leave out an empty one. */
private fun aligned(table: RawTable, columns: List<String>): List<List<String>> {
    if (table.columns == columns) return table.rows
    val places = columns.map(table::index)
    return table.rows.map { row -> places.map { if (it < 0) "" else row[it] } }
}

private fun lastYears(points: List<SeriesPoint>, years: Int): List<SeriesPoint> {
    val last = points.lastOrNull()?.period ?: return points
    val from = last.key - years * 100_000_000L
    return points.filter { (it.period?.key ?: 0L) >= from }
}

private fun spansOf(points: List<SeriesPoint>): List<Int> {
    val first = points.firstOrNull()?.period ?: return emptyList()
    val last = points.last().period ?: return emptyList()
    val years = last.year - first.year
    return listOf(1, 5, 10).filter { it < years && lastYears(points, it).size >= 5 }
}
