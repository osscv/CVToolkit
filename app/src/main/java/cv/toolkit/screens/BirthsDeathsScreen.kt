package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.MALAYSIA
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.loadCsv
import cv.toolkit.data.placeName
import cv.toolkit.data.placesInOrder
import cv.toolkit.data.signedCount
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearDate
import cv.toolkit.data.yearLabel
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Births or deaths of one place in one year; [rate] is per 1,000 people. */
internal data class VitalRow(val place: String, val year: Int, val count: Double, val rate: Double?)

internal data class VitalYear(val place: String, val year: Int, val births: VitalRow?, val deaths: VitalRow?) {
    val increase: Double? get() = if (births == null || deaths == null) null else births.count - deaths.count
}

/** Births and deaths joined by place and year, oldest first. A year known to only one of them is kept. */
internal fun vitalYears(births: List<VitalRow>, deaths: List<VitalRow>): List<VitalYear> {
    val born = births.associateBy { it.place to it.year }
    val died = deaths.associateBy { it.place to it.year }
    return (born.keys + died.keys)
        .map { key -> VitalYear(key.first, key.second, born[key], died[key]) }
        .sortedBy { it.year }
}

private suspend fun loadVitals(refresh: Boolean): List<VitalYear> = coroutineScope {
    fun read(file: String, byState: Boolean) = async {
        val columns = listOfNotNull("date", "abs", "rate", if (byState) "state" else null)
        loadCsv(statisticsFile("demography/$file"), columns, refresh) { cells ->
            val year = yearOf(cells[0])
            val count = cells[1].toDoubleOrNull()
            if (year == null || count == null) null
            else VitalRow(if (byState) cells[3] else MALAYSIA, year, count, cells[2].toDoubleOrNull())
        }
    }
    val births = listOf(read("birth", byState = false), read("birth_state", byState = true))
    val deaths = listOf(read("death", byState = false), read("death_state", byState = true))
    vitalYears(births.flatMap { it.await() }, deaths.flatMap { it.await() })
}

private fun vitalRate(row: VitalRow?): String = row?.rate?.let { fixedNumber(it, 1) } ?: "–"

@Composable
fun BirthsDeathsScreen(navController: NavController) {
    val loader = rememberLoader { refresh -> loadVitals(refresh) }
    var place by rememberSaveable { mutableStateOf(MALAYSIA) }
    var chosenYear by rememberSaveable { mutableStateOf<Int?>(null) }

    val all = loader.data
    val places = remember(all) { placesInOrder(listOf(MALAYSIA) + all.orEmpty().map { it.place }) }
    val mine = remember(all, place) { all.orEmpty().filter { it.place == place } }
    val years = remember(mine) { mine.map { it.year }.sortedDescending() }
    val year = chosenYear?.takeIf { it in years } ?: years.firstOrNull()

    DataPage(
        title = stringResource(R.string.births_deaths_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "National Registration Department and Department of Statistics Malaysia. States are where the mother or the deceased lived.",
        filters = { PlaceYearFilters(places, place, { place = it }, years, year, { chosenYear = it }) },
    ) { rows ->
        val current = mine.find { it.year == year } ?: return@DataPage
        val before = mine.find { it.year == current.year - 1 }
        val increase = current.increase
        val change = before?.increase?.let { old -> increase?.minus(old) }

        item(key = "hero") {
            HeroStat(
                label = "Births minus deaths",
                value = wholeNumber(increase),
                period = "${current.year}",
                change = change,
                changeText = change?.let(::signedCount),
                changeNote = "since ${current.year - 1}",
                history = mine.filter { it.year <= current.year }.mapNotNull { it.increase?.toFloat() },
            )
        }
        item(key = "tiles") {
            val colors = extendedColors.chart
            val since = before?.let { "since ${it.year}" }
            StatGrid(
                listOf(
                    Stat(
                        "Births", wholeNumber(current.births?.count), note = since, color = colors[0],
                        change = percentChange(before?.births?.count, current.births?.count),
                    ),
                    Stat(
                        "Deaths", wholeNumber(current.deaths?.count), note = since, color = colors[1],
                        change = percentChange(before?.deaths?.count, current.deaths?.count),
                    ),
                    Stat("Birth rate", vitalRate(current.births), note = "per 1,000 people"),
                    Stat("Death rate", vitalRate(current.deaths), note = "per 1,000 people"),
                ),
            )
        }
        item(key = "counts") {
            RangeChartCard(
                title = "Births and deaths by year",
                series = vitalSeries(mine, extendedColors.chart) { it?.count },
                ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.ALL),
                unit = "People",
                initial = HistoryRange.ALL,
                dateLabel = ::yearLabel,
                valueFormat = { wholeNumber(it) },
            )
        }
        item(key = "rates") {
            RangeChartCard(
                title = "Birth and death rates",
                series = vitalSeries(mine, extendedColors.chart) { it?.rate },
                ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.ALL),
                unit = "Per 1,000 people",
                initial = HistoryRange.ALL,
                dateLabel = ::yearLabel,
                valueFormat = { fixedNumber(it, 1) },
            )
        }
        if (place == MALAYSIA) {
            val rates = rows
                .filter { it.year == current.year && it.place != MALAYSIA }
                .mapNotNull { row -> row.births?.rate?.let { row.place to it } }
            item(key = "ranking") {
                StateRankingCard("Birth rate by state, ${current.year}", rates.toMap(), "Per 1,000 people") { fixedNumber(it, 1) }
            }
        }
        item(key = "table") {
            DataTable(
                title = "By year, ${placeName(place)}",
                columns = listOf("Year", "Births", "Deaths"),
                rows = mine.asReversed().map { row ->
                    DataRow(
                        "${row.year}",
                        listOf(wholeNumber(row.births?.count), wholeNumber(row.deaths?.count)),
                        note = row.increase?.let { "${signedCount(it)} people" },
                    )
                },
            )
        }
    }
}

private fun vitalSeries(rows: List<VitalYear>, colors: List<Color>, value: (VitalRow?) -> Double?): List<RangeSeries> {
    fun line(label: String, i: Int, pick: (VitalYear) -> VitalRow?) =
        RangeSeries(label, colors[i], rows.mapNotNull { row -> value(pick(row))?.let { Dated(yearDate(row.year), it) } })
    return listOf(line("Births", 0) { it.births }, line("Deaths", 1) { it.deaths })
}
