package cv.toolkit.screens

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
import cv.toolkit.data.loadCsv
import cv.toolkit.data.monthLabel
import cv.toolkit.data.monthsBefore
import cv.toolkit.data.nationalityName
import cv.toolkit.data.openDataFile
import cv.toolkit.data.shareText
import cv.toolkit.data.shortFigure
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearBefore
import cv.toolkit.data.yearLabel
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

private const val EVERYONE = "ALL"

/** People of one nationality entering Malaysia in one month. */
internal data class ArrivalMonth(val date: String, val country: String, val total: Double, val men: Double?, val women: Double?)

/** Sum over the [months] months that end [skip] months before [latest], or null if some are missing. */
internal fun sumOfMonths(series: List<Dated>, latest: String, months: Int, skip: Int = 0): Double? {
    val to = monthsBefore(latest, skip)
    val from = monthsBefore(latest, skip + months)
    val part = series.filter { it.date > from && it.date <= to }
    return if (part.size < months) null else part.sumOf { it.value }
}

@Composable
fun ImmigrationScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        loadCsv(
            openDataFile("demography/arrivals"),
            listOf("date", "country", "arrivals", "arrivals_male", "arrivals_female"),
            refresh,
        ) { (date, country, total, men, women) ->
            total.toDoubleOrNull()?.let { ArrivalMonth(date, country, it, men.toDoubleOrNull(), women.toDoubleOrNull()) }
        }.sortedBy { it.date }.ifEmpty { throw IllegalStateException("No arrivals were published. Try again later.") }
    }
    var country by rememberSaveable { mutableStateOf(EVERYONE) }

    val all = loader.data
    val latest = all?.last()?.date.orEmpty()
    // The last twelve months, by nationality, busiest first.
    val lastYear = remember(all) {
        all.orEmpty()
            .filter { it.date > monthsBefore(latest, 12) }
            .groupBy { it.country }
            .mapValues { (_, months) -> months.sumOf { it.total } }
    }
    val countries = remember(all) {
        val seen = all.orEmpty().filter { it.total > 0 }.mapTo(LinkedHashSet()) { it.country } - EVERYONE
        listOf(EVERYONE) + seen.sortedByDescending { lastYear[it] ?: 0.0 }
    }
    val months = remember(all, country) { all.orEmpty().filter { it.country == country } }

    DataPage(
        title = stringResource(R.string.immigration_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Immigration Department of Malaysia, via data.gov.my. Counts foreigners entering by air, land and sea, each time they enter.",
        filters = {
            SelectField(
                label = "Nationality",
                options = countries,
                selected = country,
                onSelect = { country = it },
                optionSupporting = { if (it == EVERYONE) null else it },
                optionLabel = { nationalityName(it) },
            )
        },
    ) {
        val current = months.lastOrNull() ?: return@DataPage
        val series = months.map { Dated(it.date, it.total) }
        val before = series.yearBefore(series.last())
        val year = sumOfMonths(series, latest, 12)
        val soFar = latest.drop(5).take(2).toIntOrNull() ?: 12

        item(key = "hero") {
            HeroStat(
                label = "Foreign arrivals",
                value = wholeNumber(current.total),
                period = monthLabel(current.date),
                change = percentChange(before?.value, current.total),
                changeNote = before?.let { "since ${monthLabel(it.date)}" },
                history = series.takeLast(25).map { it.value.toFloat() },
            )
        }
        item(key = "tiles") {
            StatGrid(
                listOf(
                    Stat(
                        "Last 12 months", year?.let(::shortFigure) ?: "–",
                        note = "since the 12 months before",
                        change = percentChange(sumOfMonths(series, latest, 12, skip = 12), year),
                    ),
                    Stat(
                        "So far in ${yearLabel(latest)}", sumOfMonths(series, latest, soFar)?.let(::shortFigure) ?: "–",
                        note = "since the same months a year earlier",
                        change = percentChange(sumOfMonths(series, latest, soFar, skip = 12), sumOfMonths(series, latest, soFar)),
                    ),
                    Stat("Men", shareText(current.men, current.total), note = wholeNumber(current.men)),
                    Stat("Women", shareText(current.women, current.total), note = wholeNumber(current.women)),
                ),
            )
        }
        item(key = "trend") {
            RangeChartCard(
                title = "Arrivals by month",
                series = listOf(RangeSeries(nationalityName(country), extendedColors.chart[0], series)),
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.ALL),
                initial = HistoryRange.ALL,
                valueFormat = { wholeNumber(it) },
            )
        }
        if (country == EVERYONE) {
            item(key = "ranking") {
                RankingCard(
                    title = "Top nationalities",
                    values = (lastYear - EVERYONE).mapKeys { nationalityName(it.key) },
                    unit = "Arrivals in the last 12 months",
                    limit = 10,
                ) { shortFigure(it) }
            }
        }
        item(key = "table") {
            DataTable(
                title = "By month",
                columns = listOf("Month", "Arrivals"),
                rows = months.asReversed().map { row ->
                    DataRow(
                        monthLabel(row.date),
                        listOf(wholeNumber(row.total)),
                        note = if (row.men == null || row.women == null) null
                        else "${wholeNumber(row.men)} men, ${wholeNumber(row.women)} women",
                    )
                },
            )
        }
    }
}
