package cv.toolkit.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Train
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.dayLabel
import cv.toolkit.data.daysBefore
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.weekdayName
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.formatCompact
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

private data class TransitService(val column: String, val name: String, val kind: String)

private const val EVERY_SERVICE = "all"

private val transitServices = listOf(
    TransitService(EVERY_SERVICE, "All services", "Rail and bus together"),
    TransitService("rail_lrt_kj", "LRT Kelana Jaya", "Klang Valley rail"),
    TransitService("rail_lrt_ampang", "LRT Ampang and Sri Petaling", "Klang Valley rail"),
    TransitService("rail_lrt_shah_alam", "LRT Shah Alam", "Klang Valley rail"),
    TransitService("rail_mrt_kajang", "MRT Kajang", "Klang Valley rail"),
    TransitService("rail_mrt_pjy", "MRT Putrajaya", "Klang Valley rail"),
    TransitService("rail_monorail", "KL Monorail", "Klang Valley rail"),
    TransitService("rail_komuter", "KTM Komuter", "Klang Valley rail"),
    TransitService("rail_komuter_utara", "KTM Komuter Utara", "Northern rail"),
    TransitService("rail_ets", "KTM ETS", "Intercity rail"),
    TransitService("rail_intercity", "KTM Intercity", "Intercity rail"),
    TransitService("rail_tebrau", "Shuttle Tebrau", "Johor Bahru to Singapore"),
    TransitService("bus_rkl", "Rapid KL buses", "Bus"),
    TransitService("bus_rpn", "Rapid Penang buses", "Bus"),
    TransitService("bus_rkn", "Rapid Kuantan buses", "Bus"),
)

/**
 * Trips a day on one service, or on all of them, oldest first. A service that is not open yet is
 * null in the dataset and one that stopped reporting is 0; neither is a day without trips.
 */
internal fun dailyTrips(rows: List<Map<String, Any?>>, column: String): List<Dated> = rows.mapNotNull { row ->
    val date = row["date"] as? String ?: return@mapNotNull null
    val count = if (column == EVERY_SERVICE) {
        row.filterKeys { it.startsWith("rail_") || it.startsWith("bus_") }.values.sumOf { (it as? Number)?.toDouble() ?: 0.0 }
    } else {
        (row[column] as? Number)?.toDouble() ?: 0.0
    }
    if (count > 0) Dated(date, count) else null
}.sortedBy { it.date }

/** Averages of seven days each, counted back from the latest day and dated by their last day. */
internal fun weeklyAverages(days: List<Dated>): List<Dated> =
    days.asReversed().chunked(7).filter { it.size == 7 }.map { week -> Dated(week.first().date, week.map { it.value }.average()) }.asReversed()

private fun List<Dated>.averageOrNull(): Double? = if (isEmpty()) null else sumOf { it.value } / size

/** 1,401,993 does not fit a tile; six digits do. */
private fun shortCount(value: Double): String = if (value >= 1e6) formatCompact(value) else formatNumber(value, 0)

@Composable
fun TransportRidershipScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        OpenData.json<List<Map<String, Any?>>>(
            malaysiaDataset("ridership_headline", limit = 400),
            object : TypeToken<List<Map<String, Any?>>>() {}.type,
            refresh,
        ).ifEmpty { throw IllegalStateException("No ridership figures were published. Try again later.") }
    }
    var column by rememberSaveable { mutableStateOf(EVERY_SERVICE) }
    var range by rememberSaveable { mutableStateOf(HistoryRange.THREE_MONTHS) }
    val service = transitServices.first { it.column == column }
    val days = remember(loader.data, column) { loader.data?.let { dailyTrips(it, column) }.orEmpty() }

    DataPage(
        title = stringResource(R.string.transport_ridership_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Prasarana and the Ministry of Transport, via data.gov.my. Counts trips, so one person can be several.",
        filters = {
            SelectField(
                label = "Service",
                options = transitServices,
                selected = service,
                onSelect = { column = it.column },
                optionSupporting = { it.kind },
                optionLabel = { it.name },
            )
        },
    ) { rows ->
        val latest = days.lastOrNull()
        if (latest == null) {
            item(key = "empty") {
                EmptyState(
                    Icons.Filled.Train,
                    "No recent figures",
                    message = "${service.name} has reported no trips in the past year.",
                )
            }
            return@DataPage
        }
        item(key = "hero") {
            val weekAgo = daysBefore(latest.date, 7)
            val before = days.find { it.date == weekAgo }
            HeroStat(
                label = "Trips on ${weekdayName(latest.date)}",
                value = formatNumber(latest.value, 0),
                period = dayLabel(latest.date),
                change = percentChange(before?.value, latest.value),
                changeNote = "vs the ${weekdayName(latest.date)} before",
                history = days.takeLast(30).map { it.value.toFloat() },
            )
        }
        item(key = "tiles") {
            val month = days.takeLast(28)
            val (weekend, weekdays) = month.partition { weekdayName(it.date).startsWith("S") }
            val busiest = days.maxBy { it.value }
            StatGrid(
                listOfNotNull(
                    month.averageOrNull()?.let { average ->
                        Stat(
                            "Daily average",
                            shortCount(average),
                            note = "Over 4 weeks",
                            change = percentChange(days.dropLast(28).takeLast(28).averageOrNull(), average),
                        )
                    },
                    Stat("Busiest day", shortCount(busiest.value), note = dayLabel(busiest.date)),
                    weekdays.averageOrNull()?.let { Stat("Monday to Friday", shortCount(it), note = "Average over 4 weeks") },
                    weekend.averageOrNull()?.let { Stat("Weekend day", shortCount(it), note = "Average over 4 weeks") },
                ),
            )
        }
        item(key = "chart") {
            val series = listOf(RangeSeries(service.name, extendedColors.chart[0], days))
            val ranges = usableRanges(listOf(HistoryRange.ONE_MONTH, HistoryRange.THREE_MONTHS, HistoryRange.ONE_YEAR), series)
            val shown = if (range in ranges) range else ranges.lastOrNull() ?: HistoryRange.ALL
            // A year of days is a blur of weekends, so it is drawn as weeks.
            val weekly = shown == HistoryRange.ONE_YEAR
            val points = inRange(series, shown).firstOrNull()?.points.orEmpty().let { if (weekly) weeklyAverages(it) else it }
            SectionCard(title = "Trips over time") {
                if (ranges.size > 1) RangeTabs(ranges, shown, { range = it })
                SimpleLineChart(
                    listOf(ChartLine(service.name, points.map { ChartPoint(dayLabel(it.date), it.value.toFloat()) }, extendedColors.chart[0])),
                    yAxisLabel = if (weekly) "A day, averaged over each week" else "Each day",
                    valueFormat = { formatNumber(it, 0) },
                )
            }
        }
        if (column == EVERY_SERVICE) {
            item(key = "services") {
                val ranking = transitServices.drop(1).mapNotNull { each ->
                    dailyTrips(rows, each.column).lastOrNull()?.takeIf { it.date == latest.date }
                        ?.let { ChartPoint(each.name, it.value.toFloat()) }
                }.sortedByDescending { it.value }
                SectionCard(title = "By service, ${dayLabel(latest.date)}") {
                    RankedBars(ranking) { formatNumber(it, 0) }
                }
            }
        }
        item(key = "table") {
            DataTable(
                title = "By day",
                columns = listOf("Date", "Trips"),
                rows = days.asReversed().map { DataRow(dayLabel(it.date), listOf(formatNumber(it.value, 0)), note = weekdayName(it.date)) },
            )
        }
    }
}
