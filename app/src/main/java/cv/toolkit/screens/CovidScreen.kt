package cv.toolkit.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.MALAYSIA
import cv.toolkit.data.dayLabel
import cv.toolkit.data.daysBefore
import cv.toolkit.data.loadCsv
import cv.toolkit.data.malaysiaNow
import cv.toolkit.data.openDataFile
import cv.toolkit.data.placesInOrder
import cv.toolkit.data.shareText
import cv.toolkit.data.shortFigure
import cv.toolkit.data.wholeNumber
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

/** One day's report for one state or the whole country. */
internal data class CovidDay(
    val date: String,
    val place: String,
    val cases: Double,
    val imported: Double,
    val recovered: Double?,
    val active: Double?,
)

private val columns = listOf("date", "state", "cases_new", "cases_import", "cases_recovered", "cases_active")

internal fun covidDay(cells: List<String>): CovidDay? {
    val cases = cells[2].toDoubleOrNull() ?: return null
    return CovidDay(cells[0], cells[1], cases, cells[3].toDoubleOrNull() ?: 0.0, cells[4].toDoubleOrNull(), cells[5].toDoubleOrNull())
}

/**
 * Oldest first, without the zeros that stand for "not reported": active cases and recoveries stopped
 * a few weeks before new cases did, and the file fills the rest with 0. A negative count is an
 * accounting correction, not a number of people.
 */
internal fun reported(days: List<CovidDay>): List<CovidDay> {
    val sorted = days.sortedBy { it.date }
    val end = sorted.lastOrNull { (it.active ?: 0.0) != 0.0 || (it.recovered ?: 0.0) != 0.0 }?.date.orEmpty()
    return sorted.map { day ->
        if (day.date > end) day.copy(recovered = null, active = null)
        else day.copy(active = day.active?.takeIf { it >= 0 })
    }
}

/** Sums by calendar month, dated on its first day. */
internal fun monthTotals(days: List<Dated>): List<Dated> =
    days.groupBy { it.date.take(7) }.toSortedMap().map { (month, same) -> Dated("$month-01", same.sumOf { it.value }) }

@Composable
fun CovidScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        loadCsv(openDataFile("healthcare/covid_cases"), columns, refresh, ::covidDay)
            .groupBy { it.place }
            .mapValues { reported(it.value) }
            .ifEmpty { throw IllegalStateException("No COVID-19 figures were published. Try again later.") }
    }
    var place by rememberSaveable { mutableStateOf(MALAYSIA) }
    val places = remember(loader.data) { placesInOrder(listOf(MALAYSIA) + loader.data?.keys.orEmpty()) }
    val days = remember(loader.data, place) { loader.data?.get(place).orEmpty() }

    DataPage(
        title = stringResource(R.string.covid_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Ministry of Health Malaysia, via data.gov.my. Days are when cases were reported.",
        filters = { PlaceField(places, place, { place = it }) },
    ) { byPlace ->
        val latest = days.lastOrNull() ?: return@DataPage
        val cases = days.map { Dated(it.date, it.cases) }
        val total = cases.sumOf { it.value }

        item(key = "hero") {
            // Reports are uneven from day to day, so the headline is a week.
            val weeks = cases.asReversed().chunked(7).filter { it.size == 7 }.map { week -> week.sumOf { it.value } }
            HeroStat(
                label = "New cases in 7 days",
                value = wholeNumber(weeks.firstOrNull()),
                period = "To ${dayLabel(latest.date)}",
                change = percentChange(weeks.getOrNull(1), weeks.firstOrNull()),
                changeNote = "since the week before",
                rise = RiseIs.BAD,
                history = weeks.take(26).asReversed().map { it.toFloat() },
                extra = if (latest.date > daysBefore(malaysiaNow(), 60)) null else {
                    {
                        Text(
                            "Daily reports stopped after ${dayLabel(latest.date)}. These are the last figures published.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
        item(key = "tiles") {
            val peak = cases.maxBy { it.value }
            val active = days.lastOrNull { it.active != null }
            val recovered = days.lastOrNull { it.recovered != null }
            val national = byPlace[MALAYSIA].orEmpty().sumOf { it.cases }
            StatGrid(
                listOf(
                    Stat(
                        "Cases in total", shortFigure(total),
                        note = if (place == MALAYSIA) "since ${dayLabel(days.first().date)}" else "${shareText(total, national)} of Malaysia",
                    ),
                    Stat("Recovered in total", shortFigure(days.sumOf { it.recovered ?: 0.0 }), note = recovered?.let { "to ${dayLabel(it.date)}" }),
                    Stat("Active cases", wholeNumber(active?.active), note = active?.let { "on ${dayLabel(it.date)}" }),
                    Stat("Most in one day", wholeNumber(peak.value), note = dayLabel(peak.date)),
                ),
            )
        }
        item(key = "months") {
            RangeChartCard(
                title = "New cases by month",
                series = listOf(RangeSeries("New cases", extendedColors.chart[0], monthTotals(cases))),
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.ALL),
                initial = HistoryRange.ALL,
                valueFormat = { wholeNumber(it) },
            )
        }
        item(key = "days") {
            RangeChartCard(
                title = "New cases by day",
                series = listOf(RangeSeries("New cases", extendedColors.chart[0], cases)),
                ranges = listOf(HistoryRange.ONE_MONTH, HistoryRange.THREE_MONTHS, HistoryRange.ONE_YEAR),
                initial = HistoryRange.THREE_MONTHS,
                dateLabel = ::dayLabel,
                valueFormat = { wholeNumber(it) },
            )
        }
        if (place == MALAYSIA) {
            item(key = "ranking") {
                val totals = (byPlace - MALAYSIA).mapValues { (_, state) -> state.sumOf { it.cases } }
                StateRankingCard("Cases by state, in total", totals) { wholeNumber(it) }
            }
        }
        item(key = "table") {
            DataTable(
                title = "By day",
                columns = listOf("Day", "New cases", "Recovered"),
                rows = days.takeLast(365).asReversed().map { day ->
                    val notes = listOfNotNull(
                        day.active?.let { "${wholeNumber(it)} active" },
                        day.imported.takeIf { it > 0 }?.let { "${wholeNumber(it)} imported" },
                    )
                    DataRow(
                        dayLabel(day.date),
                        listOf(wholeNumber(day.cases), wholeNumber(day.recovered)),
                        note = notes.joinToString(", ").ifEmpty { null },
                    )
                },
            )
        }
    }
}
