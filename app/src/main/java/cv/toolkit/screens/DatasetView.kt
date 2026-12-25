package cv.toolkit.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import cv.toolkit.data.inNaturalOrder
import cv.toolkit.data.ColumnKind
import cv.toolkit.data.Combine
import cv.toolkit.data.DatasetColumn
import cv.toolkit.data.DatasetFile
import cv.toolkit.data.DatasetInfo
import cv.toolkit.data.DatasetSource
import cv.toolkit.data.SeriesPoint
import cv.toolkit.data.TypedTable
import cv.toolkit.data.ViewChoice
import cv.toolkit.data.defaultFile
import cv.toolkit.data.displayPrecision
import cv.toolkit.data.figureDecimals
import cv.toolkit.data.isMissing
import cv.toolkit.data.parseNumber
import cv.toolkit.data.periodText
import cv.toolkit.data.pointsText
import cv.toolkit.data.readPeriod
import cv.toolkit.data.thin
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.ErrorState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.SourceNote
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.components.formatCompact
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.shareText
import cv.toolkit.ui.components.signedPercent
import cv.toolkit.ui.theme.NumberText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val PageMargin = 16.dp
private val CardGap = 14.dp

/** Years and combining, then the figure, what it runs along, and each filter with its value. */
private val RequestSaver: Saver<DatasetRequest, Any> = listSaver<DatasetRequest, String>(
    save = { request ->
        buildList {
            add("${request.years ?: 0}")
            add(request.combine.name)
            request.choice?.let { choice ->
                add(choice.value.orEmpty())
                add(choice.along.orEmpty())
                choice.filters.forEach { (column, value) -> add(column); add(value) }
            }
        }
    },
    restore = { saved ->
        DatasetRequest(
            choice = if (saved.size < 4) null else ViewChoice(
                value = saved[2].ifEmpty { null },
                along = saved[3].ifEmpty { null },
                filters = saved.drop(4).chunked(2).associate { it[0] to it[1] },
            ),
            combine = Combine.valueOf(saved[1]),
            years = saved[0].toInt().takeIf { it > 0 },
        )
    },
)

/**
 * The page of one dataset: what it is, what to show of it, then the figure, its chart and the rows.
 * Every catalogue in the app opens its datasets here.
 */
@Composable
fun DatasetView(source: DatasetSource, title: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val info = rememberLoader(source) { refresh -> source.info(refresh) }
    var fileId by rememberSaveable { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val loaded = info.data
    val file = remember(loaded, fileId) { loaded?.files?.find { it.id == fileId } ?: loaded?.files?.let(::defaultFile) }
    val state = remember(loaded, file) {
        if (loaded == null || file == null) null else source.table(loaded, file)?.let { DatasetState(it, loaded) }
    }
    var request by rememberSaveable(stateSaver = RequestSaver) { mutableStateOf(DatasetRequest()) }

    // One job at a time: a new choice replaces whatever was still loading for the last one.
    val scope = rememberCoroutineScope()
    val job = remember { mutableStateOf<Job?>(null) }
    fun start(work: suspend () -> Unit) {
        job.value?.cancel()
        job.value = scope.launch { work() }
    }
    fun ask(next: DatasetRequest) {
        request = next
        if (state != null) start { state.show(next) }
    }
    LaunchedEffect(state, attempt) {
        if (state != null) start { state.load(request, refresh = attempt > 0) }
    }

    val figures = state?.figures
    ToolScaffold(
        title = "Dataset",
        onBack = onBack,
        actions = {
            if (loaded != null && figures != null) {
                IconButton(onClick = { context.shareText(summary(loaded, figures, source.name)) }) { Icon(Icons.Filled.Share, "Share figures") }
            }
            IconButton(
                onClick = { if (state == null) info.reload() else attempt++ },
                enabled = !info.loading && state?.loading != true && state?.working != true,
            ) { Icon(Icons.Filled.Refresh, "Refresh") }
        },
    ) { padding ->
        val problem = info.error
        when {
            loaded == null && problem != null -> ErrorState(problem, info::reload, Modifier.padding(padding))
            loaded == null -> LoadingState(Modifier.padding(padding))
            else -> {
                val rowState = rememberRowState(figures)
                var opened by remember { mutableStateOf<List<String>?>(null) }
                val sideways = rememberScrollState()
                LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
                    block("title") { TitleCard(loaded, title) }
                    if (loaded.files.size > 1 || figures?.hasChoices() == true) {
                        block("choices") {
                            Choices(
                                files = loaded.files,
                                file = file,
                                onFile = {
                                    fileId = it.id
                                    request = DatasetRequest()
                                },
                                figures = figures,
                                request = request,
                                onRequest = ::ask,
                            )
                        }
                    }
                    when {
                        state == null -> block("unreadable") { Unreadable(file) { context.openPage(file?.url ?: loaded.webUrl) } }
                        figures == null && state.error != null -> block("error") {
                            ErrorState(state.error.orEmpty(), { attempt++ })
                        }
                        figures == null -> block("loading") {
                            LoadingState(Modifier.height(220.dp), "Loading the table")
                        }
                        else -> {
                            state.error?.let { block("problem") { ErrorCard(it) } }
                            if (state.working || state.loading) {
                                item(key = "working") {
                                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(bottom = CardGap))
                                }
                            }
                            figureBlocks(figures, state.comparisons)
                            tableBlocks(figures, rowState, sideways, state.working, onOpen = { opened = it }) {
                                start { state.more(request) }
                            }
                        }
                    }
                    block("about") { AboutCard(loaded, source.name) { context.openPage(loaded.webUrl) } }
                    item(key = "source") { SourceNote(source.name, Modifier.padding(horizontal = PageMargin)) }
                }
                val row = opened
                val columns = rowState.state?.columns
                if (row != null && columns != null) RowSheet(columns, row) { opened = null }
            }
        }
    }
}

/** A list item with the page's margins and the gap to the next card. */
private fun LazyListScope.block(key: String, content: @Composable () -> Unit) = item(key = key) {
    Box(Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(bottom = CardGap)) { content() }
}

private fun Context.openPage(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        shareText(url)
    }
}

// ─── What it is ─────────────────────────────────────────────────────────────

@Composable
private fun TitleCard(info: DatasetInfo, title: String) {
    SectionCard(title = info.title.ifEmpty { title }) {
        val line = info.details.take(2).joinToString("\n") { (label, value) -> "$label: $value" }
        if (line.isNotEmpty()) {
            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!info.description.isNullOrBlank()) FoldedText(info.description, lines = 4)
    }
}

/** Text cut to [lines] with a way to see the rest, shown only when there is more. */
@Composable
private fun FoldedText(text: String, lines: Int) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    Column {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (open) Int.MAX_VALUE else lines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow },
        )
        if (cut || open) {
            Text(
                if (open) "Show less" else "Read more",
                Modifier.clickable { open = !open }.padding(vertical = 14.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun AboutCard(info: DatasetInfo, site: String, onOpen: () -> Unit) {
    SectionCard(title = "About this data") {
        if (info.details.isNotEmpty()) {
            Column {
                info.details.forEachIndexed { i, (label, value) ->
                    if (i > 0) RowDivider()
                    InfoRow(label, value)
                }
            }
        }
        info.notes.forEach { (heading, text) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(heading, style = MaterialTheme.typography.titleSmall)
                FoldedText(text, lines = 3)
            }
        }
        ActionButton("Open on $site", onOpen, Modifier.fillMaxWidth(), ActionTone.SECONDARY, Icons.AutoMirrored.Filled.OpenInNew)
    }
}

@Composable
private fun Unreadable(file: DatasetFile?, onOpen: () -> Unit) {
    EmptyState(
        icon = Icons.Filled.TableChart,
        title = if (file == null) "No files to show" else "This file can't be shown as a table",
        message = when {
            file == null -> "The publisher lists this dataset without any files. Its page may say more."
            file.format == "HTML" || file.format == "API" -> "It is a web page or a live service. Open it in your browser."
            else -> "It is a ${file.format} file. Open it in your browser or in an app that reads this format."
        },
        action = { ActionButton(if (file == null) "Open page" else "Open file", onOpen, icon = Icons.AutoMirrored.Filled.OpenInNew) },
    )
}

// ─── What to show ───────────────────────────────────────────────────────────

private const val FIRST_FILTERS = 3

private fun DatasetFigures.hasChoices() =
    values.isNotEmpty() && (values.size > 1 || alongs.size > 1 || filters.isNotEmpty() || spans.isNotEmpty() || combined)

@Composable
private fun Choices(
    files: List<DatasetFile>,
    file: DatasetFile?,
    onFile: (DatasetFile) -> Unit,
    figures: DatasetFigures?,
    request: DatasetRequest,
    onRequest: (DatasetRequest) -> Unit,
) {
    var allFilters by rememberSaveable(file?.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("What to show")
        if (files.size > 1) {
            SelectField(
                label = "File",
                options = files,
                selected = file,
                onSelect = onFile,
                optionSupporting = { listOfNotNull(it.format, it.updated).joinToString(" · ") },
                optionLabel = { it.name },
            )
        }
        if (figures == null || figures.values.isEmpty()) return@Column
        val choice = figures.choice
        if (figures.values.size > 1) {
            SelectField(
                label = "Figure",
                options = figures.values,
                selected = figures.value,
                onSelect = { onRequest(request.copy(choice = choice.copy(value = it.name))) },
                optionSupporting = { listOfNotNull(it.unit, it.description).joinToString(" · ").ifEmpty { null } },
                optionLabel = { it.title },
            )
        }
        if (figures.alongs.size > 1) {
            SelectField(
                label = if (figures.isTrend) "Over time, by" else "Compare by",
                options = figures.alongs,
                selected = figures.along,
                onSelect = { onRequest(request.copy(choice = figures.alongWith(it.name), years = null)) },
                optionSupporting = { it.description },
                optionLabel = { it.title },
            )
        }
        val shown = if (allFilters) figures.filters else figures.filters.take(FIRST_FILTERS)
        shown.forEach { filter ->
            val name = filter.column.name
            SelectField<String?>(
                label = filter.column.title,
                options = listOf<String?>(null) + filter.values,
                selected = choice.filters[name],
                onSelect = { value ->
                    onRequest(request.copy(choice = choice.copy(filters = if (value == null) choice.filters - name else choice.filters + (name to value))))
                },
                placeholder = "All",
                optionLabel = { value -> value?.let { cell(figures.table, filter.column, it) } ?: "All" },
            )
        }
        if (figures.filters.size > FIRST_FILTERS) {
            ActionButton(
                if (allFilters) "Fewer filters" else "More filters (${figures.filters.size - FIRST_FILTERS})",
                onClick = { allFilters = !allFilters },
                modifier = Modifier.fillMaxWidth(),
                tone = ActionTone.SECONDARY,
            )
        }
        if (figures.combined) {
            PillTabs(Combine.entries, request.combine, { onRequest(request.copy(combine = it)) }, Modifier.fillMaxWidth()) {
                if (it == Combine.AVERAGE) "Average" else "Total"
            }
            Text(
                "Several rows share each ${if (figures.isTrend) "date" else "name"}, so they are combined into one figure.",
                Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (figures.spans.isNotEmpty()) {
            PillTabs(
                options = figures.spans + 0,
                selected = request.years?.takeIf { it in figures.spans } ?: 0,
                onSelect = { onRequest(request.copy(years = it.takeIf { years -> years > 0 })) },
                modifier = Modifier.fillMaxWidth(),
            ) { years -> if (years == 0) "All" else if (years == 1) "1 year" else "$years years" }
        }
    }
}

// ─── Figures ────────────────────────────────────────────────────────────────

private fun figure(value: Double): String =
    if (abs(value) >= 1e10) formatCompact(value) else formatNumber(value, figureDecimals(value))

/** Charts hold less exact numbers, so large ones are shortened instead of shown with wrong last digits. */
private fun chartFigure(value: Double): String =
    if (abs(value) >= 1e7) formatCompact(value) else formatNumber(value, figureDecimals(value))

private fun DatasetFigures.isShare() = unit?.contains('%') == true

/** How a figure moved: in points for a percentage, as a share of the start for everything else. */
private fun DatasetFigures.change(start: SeriesPoint?, end: SeriesPoint): Pair<Double, String>? {
    if (start == null) return null
    if (isShare()) {
        val points = end.value - start.value
        return points to pointsText(points)
    }
    val percent = percentChange(start.value, end.value) ?: return null
    return percent to signedPercent(percent)
}

/** What the filters hold still, in words: "Johor · Both sexes". */
private fun DatasetFigures.held(): String =
    filters.mapNotNull { filter -> choice.filters[filter.column.name]?.let { cell(table, filter.column, it) } }.joinToString(" · ")

private fun LazyListScope.figureBlocks(figures: DatasetFigures, comparisons: List<Comparison>) {
    val stats = figures.stats
    when {
        figures.values.isEmpty() -> block("no-figure") { Note("This table has no column of figures to chart. Its rows are below.") }
        stats == null -> block("no-points") { Note("No figures match these filters. Choose “All” in one of them.") }
        figures.isTrend -> {
            block("hero") { TrendHero(figures) }
            block("stats") { TrendStats(figures) }
            if (figures.points.size > 1) block("chart") { TrendChart(figures) }
            if (comparisons.isNotEmpty()) block("compare") { CompareCard(comparisons) }
        }
        else -> {
            block("hero") { RankHero(figures) }
            block("stats") { RankStats(figures) }
            if (figures.points.size > 1) block("chart") { RankChart(figures) }
        }
    }
    figures.remark?.let { block("remark") { Note(it) } }
}

@Composable
private fun Note(text: String) {
    Text(text, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Held(figures: DatasetFigures, before: String? = null) {
    val text = listOfNotNull(before, figures.held().ifEmpty { null }).joinToString(" · ")
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TrendHero(figures: DatasetFigures) {
    val latest = figures.points.last()
    val before = figures.points.getOrNull(figures.points.size - 2)
    val change = figures.change(before, latest)
    HeroStat(
        label = figures.value?.title.orEmpty(),
        value = figure(latest.value),
        unit = figures.unit,
        period = latest.label,
        change = change?.first,
        changeText = change?.second,
        changeNote = before?.let { "since ${it.label}" },
        extra = if (figures.held().isEmpty()) null else { { Held(figures) } },
    )
}

@Composable
private fun TrendStats(figures: DatasetFigures) {
    val stats = figures.stats ?: return
    val first = figures.points.first()
    val sinceStart = if (figures.points.size > 2) figures.change(first, figures.points.last()) else null
    StatGrid(
        listOfNotNull(
            Stat("Average", figure(stats.average), "${first.label} to ${figures.points.last().label}"),
            sinceStart?.let { Stat("Change since ${first.label}", it.second) },
            Stat("Lowest", figure(stats.min.value), stats.min.label),
            Stat("Highest", figure(stats.max.value), stats.max.label),
        ),
    )
}

@Composable
private fun TrendChart(figures: DatasetFigures) {
    val points = remember(figures) { thin(figures.points, 360).map { ChartPoint(it.label, it.value.toFloat()) } }
    val title = figures.value?.title.orEmpty()
    SectionCard(title = title) {
        SimpleLineChart(
            lines = listOf(ChartLine(title, points, MaterialTheme.colorScheme.primary)),
            modifier = Modifier.fillMaxWidth(),
            yAxisLabel = figures.unit,
            valueFormat = ::chartFigure,
        )
    }
}

private const val BARS = 12

@Composable
private fun CompareCard(comparisons: List<Comparison>) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = comparisons.find { it.column.name == picked } ?: comparisons.first()
    SectionCard(title = "By ${lowerTitle(shown.column)}, ${shown.period}") {
        if (comparisons.size > 1) {
            PillTabs(comparisons, shown, { picked = it.column.name }, Modifier.fillMaxWidth()) { it.column.title }
        }
        Bars(shown.points)
    }
}

/** "State" → "state", but "GDP" stays. */
private fun lowerTitle(column: DatasetColumn) =
    if (column.title.drop(1).any(Char::isUpperCase)) column.title else column.title.lowercase(Locale.US)

@Composable
private fun Bars(points: List<SeriesPoint>) {
    val shown = if (points.size <= BARS) inNaturalOrder(points) ?: points else points
    RankedBars(shown.map { ChartPoint(it.label, it.value.toFloat()) }, Modifier.fillMaxWidth(), maxBars = BARS, valueFormat = ::chartFigure)
    if (points.size > BARS) {
        Text(
            "The highest $BARS of ${points.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RankHero(figures: DatasetFigures) {
    val top = figures.overall ?: figures.points.first()
    HeroStat(
        label = figures.value?.title.orEmpty(),
        value = figure(top.value),
        unit = figures.unit,
        extra = { Held(figures, if (figures.overall == null && figures.points.size > 1) "Highest: ${top.label}" else top.label) },
    )
}

@Composable
private fun RankStats(figures: DatasetFigures) {
    val stats = figures.stats ?: return
    if (figures.points.size < 2) return
    val middle = figures.points[figures.points.size / 2]
    StatGrid(
        listOf(
            if (figures.overall == null) Stat("Average", figure(stats.average)) else Stat("Highest", figure(stats.max.value), stats.max.label),
            Stat("Lowest", figure(stats.min.value), stats.min.label),
            Stat("Median", figure(middle.value), middle.label),
            Stat("Entries", formatNumber(figures.points.size.toDouble(), 0)),
        ),
    )
}

@Composable
private fun RankChart(figures: DatasetFigures) {
    SectionCard(title = "By ${figures.along?.let(::lowerTitle)}") { Bars(figures.points) }
}

// ─── Rows ───────────────────────────────────────────────────────────────────

private const val FIRST_ROWS = 25
private const val MORE_ROWS = 50

/** The table under the chart: which columns, how wide, and which rows after searching and sorting. */
private class RowState(val columns: List<TableColumn>, val rows: List<List<String>>, val matches: Int)

private class TableColumn(val column: DatasetColumn, val index: Int, val width: Dp, val format: (String) -> String) {
    val isNumber get() = column.kind == ColumnKind.NUMBER

    /** Figures and dates sort highest or latest first, names from A; the second tap turns either round. */
    fun isAscending(turned: Boolean) = if (isNumber || column.kind == ColumnKind.DATE) turned else !turned
}

private class RowControls(
    val query: String,
    val onQuery: (String) -> Unit,
    val sort: Pair<String, Boolean>?,
    val onSort: (String) -> Unit,
    val shown: Int,
    val onMore: () -> Unit,
    val state: RowState?,
)

@Composable
private fun rememberRowState(figures: DatasetFigures?): RowControls {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var shown by remember(figures?.choice, query, sort) { mutableIntStateOf(FIRST_ROWS) }
    var state by remember { mutableStateOf<RowState?>(null) }
    LaunchedEffect(figures, query, sort) {
        state = if (figures == null) null else withContext(Dispatchers.Default) { arrange(figures, query.trim(), sort) }
    }
    return RowControls(
        query = query,
        onQuery = { query = it },
        sort = sort,
        // The first tap sorts, the second turns the order round, the third goes back to the original.
        onSort = { name ->
            sort = when (sort) {
                name to false -> name to true
                name to true -> null
                else -> name to false
            }
        },
        shown = shown,
        onMore = { shown += MORE_ROWS },
        state = state,
    )
}

private fun arrange(figures: DatasetFigures, query: String, sort: Pair<String, Boolean>?): RowState {
    val table = figures.table
    // What was picked comes first; codes and columns the filters hold at one value come last.
    val columns = table.columns.sortedBy { column ->
        when {
            column.name == figures.choice.along -> 0
            column.name == figures.choice.value -> 1
            column.name in figures.choice.filters -> 4
            column.kind == ColumnKind.ID -> 3
            else -> 2
        }
    }.map { tableColumn(table, it) }
    var rows = figures.rows
    if (query.isNotEmpty()) {
        rows = rows.filter { row -> row.any { it.contains(query, true) || table.names[it]?.contains(query, true) == true } }
    }
    columns.find { it.column.name == sort?.first }?.let { column ->
        val i = column.index
        val descending = !column.isAscending(sort?.second == true)
        // Missing values stay at the end whichever way the rest is sorted.
        val (missing, known) = rows.partition { isMissing(it[i]) }
        val sorted = when (column.column.kind) {
            ColumnKind.NUMBER -> sortRows(known, descending) { parseNumber(it[i]) }
            ColumnKind.DATE -> sortRows(known, descending) { readPeriod(it[i]) }
            else -> sortRows(known, descending) { column.format(it[i]).lowercase(Locale.ROOT) }
        }
        rows = sorted + missing
    }
    return RowState(columns, rows, rows.size)
}

private fun <K : Comparable<K>> sortRows(rows: List<List<String>>, descending: Boolean, key: (List<String>) -> K?): List<List<String>> {
    val keyed = rows.map { key(it) to it }
    return (if (descending) keyed.sortedByDescending { it.first } else keyed.sortedBy { it.first }).map { it.second }
}

/** A value as the page writes it: dates and coded values in words, figures with separators. */
private fun cell(table: TypedTable, column: DatasetColumn, value: String): String = when {
    isMissing(value) -> "–"
    column.kind == ColumnKind.DATE -> readPeriod(value)?.let { periodText(value, it, displayPrecision(listOf(it))) } ?: value
    column.kind == ColumnKind.NUMBER -> parseNumber(value)?.let { formatNumber(it, figureDecimals(it)) } ?: value
    else -> table.valueName(value)
}

private fun tableColumn(table: TypedTable, column: DatasetColumn): TableColumn {
    val i = table.raw.index(column.name)
    val precision = if (column.kind != ColumnKind.DATE) null else {
        displayPrecision(table.valuesOf(column.name).mapNotNull(::readPeriod))
    }
    val format = { value: String ->
        val period = if (precision == null || isMissing(value)) null else readPeriod(value)
        if (period == null || precision == null) cell(table, column, value) else periodText(value, period, precision)
    }
    val longest = table.raw.rows.take(60).maxOfOrNull { format(it[i]).length } ?: 0
    val width = when (column.kind) {
        ColumnKind.NUMBER -> (maxOf(longest, column.title.length / 2 + 2) * 9 + 24).coerceIn(92, 160)
        ColumnKind.DATE -> 116
        else -> (maxOf(longest, column.title.length) * 8 + 24).coerceIn(92, 220)
    }
    return TableColumn(column, i, width.dp, format)
}

private fun LazyListScope.tableBlocks(
    figures: DatasetFigures,
    controls: RowControls,
    sideways: ScrollState,
    working: Boolean,
    onOpen: (List<String>) -> Unit,
    onLoadMore: () -> Unit,
) {
    val state = controls.state ?: return
    item(key = "rows-title") {
        Column(Modifier.padding(horizontal = PageMargin).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionTitle("Rows")
            if (figures.rows.size > 15) {
                SearchField(controls.query, controls.onQuery, "Search these rows", container = MaterialTheme.colorScheme.surface)
            }
        }
    }
    if (state.rows.isEmpty()) {
        block("no-rows") { Note(if (controls.query.isBlank()) "No rows match these filters." else "No row contains “${controls.query.trim()}”.") }
        return
    }
    stickyHeader(key = "rows-header") {
        // The page shows behind the rounded corners while rows pass under the header.
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(horizontal = PageMargin)) {
            CardSlice(first = true, last = false) { HeaderRow(state.columns, controls, sideways) }
        }
    }
    val count = minOf(controls.shown, state.rows.size)
    items(count, contentType = { "row" }) { i ->
        CardSlice(first = false, last = i == count - 1, Modifier.padding(horizontal = PageMargin)) {
            BodyRow(state.columns, state.rows[i], sideways) { onOpen(state.rows[i]) }
        }
    }
    item(key = "rows-more") {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = PageMargin).padding(top = 10.dp, bottom = CardGap),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                rowCount(count, state.matches, figures),
                Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val hidden = count < state.rows.size
            if (hidden || figures.hasMore) {
                ActionButton(
                    if (hidden) "Show more" else "Load more rows",
                    onClick = { if (hidden) controls.onMore() else { controls.onMore(); onLoadMore() } },
                    modifier = Modifier.fillMaxWidth(),
                    tone = ActionTone.SECONDARY,
                    loading = working && !hidden,
                )
            }
        }
    }
}

private fun rowCount(shown: Int, matches: Int, figures: DatasetFigures): String {
    fun number(value: Int) = formatNumber(value.toDouble(), 0)
    val total = figures.total
    val rows = if (shown < matches) "${number(shown)} of ${number(matches)} rows" else if (matches == 1) "1 row" else "${number(matches)} rows"
    return if (figures.hasMore && total != null) "$rows, from the ${number(figures.loaded)} of ${number(total)} loaded so far" else rows
}

@Composable
private fun HeaderRow(columns: List<TableColumn>, controls: RowControls, sideways: ScrollState) {
    Row(Modifier.horizontalScroll(sideways).height(IntrinsicSize.Min).padding(horizontal = 4.dp)) {
        columns.forEach { column ->
            val sorted = controls.sort?.takeIf { it.first == column.column.name }
            Row(
                Modifier
                    .width(column.width)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = "Sort by ${column.column.title}") { controls.onSort(column.column.name) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (column.isNumber) Arrangement.End else Arrangement.Start,
            ) {
                Text(
                    listOfNotNull(column.column.title, column.column.unit).joinToString(", "),
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (sorted == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    textAlign = if (column.isNumber) TextAlign.End else TextAlign.Start,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sorted != null) {
                    val ascending = column.isAscending(sorted.second)
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        if (ascending) "Ascending" else "Descending",
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BodyRow(columns: List<TableColumn>, row: List<String>, sideways: ScrollState, onClick: () -> Unit) {
    Row(
        Modifier.clickable(onClickLabel = "Show the whole row", onClick = onClick).horizontalScroll(sideways).heightIn(min = 48.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        columns.forEach { column ->
            Text(
                remember(row, column) { column.format(row[column.index]) },
                Modifier.width(column.width).padding(horizontal = 10.dp, vertical = 8.dp),
                style = if (column.isNumber) NumberText.Small else MaterialTheme.typography.bodyMedium,
                textAlign = if (column.isNumber) TextAlign.End else TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** One row with every column in full. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowSheet(columns: List<TableColumn>, row: List<String>, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 16.dp)) {
            columns.sortedBy { it.index }.forEachIndexed { i, column ->
                if (i > 0) RowDivider()
                val value = column.format(row.getOrElse(column.index) { "" })
                InfoRow(column.column.title, listOfNotNull(value, column.column.unit?.takeIf { value != "–" }).joinToString(" "))
            }
        }
    }
}

// ─── Sharing ────────────────────────────────────────────────────────────────

private fun summary(info: DatasetInfo, figures: DatasetFigures, site: String): String = buildString {
    val stats = figures.stats
    val unit = figures.unit?.let { " $it" }.orEmpty()
    appendLine(info.title)
    if (stats != null) {
        appendLine()
        appendLine(listOfNotNull(figures.value?.title, figures.held().ifEmpty { null }).joinToString(" · "))
        if (figures.isTrend) {
            val latest = figures.points.last()
            appendLine("${latest.label}: ${figure(latest.value)}$unit")
            appendLine("Average ${figures.points.first().label} to ${latest.label}: ${figure(stats.average)}$unit")
            appendLine("Lowest: ${figure(stats.min.value)}$unit (${stats.min.label})")
            appendLine("Highest: ${figure(stats.max.value)}$unit (${stats.max.label})")
        } else {
            figures.points.take(BARS).forEach { appendLine("${it.label}: ${figure(it.value)}$unit") }
        }
    }
    appendLine()
    appendLine("Source: $site")
    appendLine(info.webUrl)
    append("Read on ${SimpleDateFormat("d MMM yyyy, HH:mm", Locale.US).format(Date())}")
}
