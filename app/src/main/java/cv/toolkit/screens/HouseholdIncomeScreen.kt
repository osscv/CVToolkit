package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.MALAYSIA
import cv.toolkit.data.growthPerYear
import cv.toolkit.data.loadCsv
import cv.toolkit.data.placeName
import cv.toolkit.data.placesInOrder
import cv.toolkit.data.rankText
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearDate
import cv.toolkit.data.yearLabel
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.signedPercent
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs

/** Monthly household income found by one survey. Some early surveys published no median. */
internal data class IncomeSurvey(val place: String, val year: Int, val mean: Double?, val median: Double?)

private enum class IncomeMeasure(val label: String, val value: (IncomeSurvey) -> Double?) {
    MEDIAN("Median", { it.median }),
    MEAN("Mean", { it.mean }),
}

private fun income(value: Double?): String = value?.let { "RM ${wholeNumber(it)}" } ?: "–"

/** The survey closest to ten years before [year], for a growth rate that skips short-term swings. */
internal fun surveyTenYearsBefore(years: Collection<Int>, year: Int): Int? =
    years.filter { it <= year - 5 }.minByOrNull { abs(year - 10 - it) }

private suspend fun loadIncome(refresh: Boolean): List<IncomeSurvey> = coroutineScope {
    fun read(file: String, byState: Boolean) = async {
        val columns = listOfNotNull("date", "income_mean", "income_median", if (byState) "state" else null)
        loadCsv(statisticsFile("hies/$file"), columns, refresh) { cells ->
            yearOf(cells[0])?.let { year ->
                IncomeSurvey(if (byState) cells[3] else MALAYSIA, year, cells[1].toDoubleOrNull(), cells[2].toDoubleOrNull())
            }
        }
    }
    val files = listOf(read("hh_income", byState = false), read("hh_income_state", byState = true))
    files.flatMap { it.await() }.sortedBy { it.year }
}

@Composable
fun HouseholdIncomeScreen(navController: NavController) {
    val loader = rememberLoader { refresh -> loadIncome(refresh) }
    var place by rememberSaveable { mutableStateOf(MALAYSIA) }
    var chosenYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var measure by rememberSaveable { mutableStateOf(IncomeMeasure.MEDIAN) }

    val all = loader.data
    val places = remember(all) { placesInOrder(listOf(MALAYSIA) + all.orEmpty().map { it.place }) }
    val mine = remember(all, place) { all.orEmpty().filter { it.place == place } }
    val years = remember(mine) { mine.map { it.year }.sortedDescending() }
    val year = chosenYear?.takeIf { it in years } ?: years.firstOrNull()

    DataPage(
        title = stringResource(R.string.household_income_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Department of Statistics Malaysia, household income surveys. Gross income a month, not adjusted for inflation.",
        filters = {
            PlaceYearFilters(places, place, { place = it }, years, year, { chosenYear = it })
            PillTabs(IncomeMeasure.entries, measure, { measure = it }, Modifier.fillMaxWidth()) { it.label }
        },
    ) { rows ->
        val current = mine.find { it.year == year } ?: return@DataPage
        val amount = measure.value(current)
        val before = mine.lastOrNull { it.year < current.year && measure.value(it) != null }
        val states = rows.filter { it.year == current.year && it.place != MALAYSIA }
        val byState = states.mapNotNull { row -> measure.value(row)?.let { row.place to it } }.toMap()

        item(key = "hero") {
            HeroStat(
                label = when (measure) {
                    IncomeMeasure.MEDIAN -> "Half of households earn more than this a month"
                    IncomeMeasure.MEAN -> "Average income of a household a month"
                },
                value = income(amount),
                period = "${current.year}",
                change = percentChange(before?.let(measure.value), amount),
                changeNote = before?.let { "since ${it.year}" },
                rise = RiseIs.GOOD,
                history = mine.filter { it.year <= current.year }.mapNotNull { measure.value(it)?.toFloat() },
            )
        }
        item(key = "tiles") {
            val other = IncomeMeasure.entries.first { it != measure }
            val baseYear = surveyTenYearsBefore(mine.filter { measure.value(it) != null }.map { it.year }, current.year)
            val growth = mine.find { it.year == baseYear }?.let(measure.value)?.let { base ->
                if (amount == null || baseYear == null) null else growthPerYear(base, amount, current.year - baseYear)
            }
            StatGrid(
                buildList {
                    add(Stat("${other.label} income", income(other.value(current)), note = "a month"))
                    add(Stat("Average yearly growth", growth?.let(::signedPercent) ?: "–", note = baseYear?.let { "$it to ${current.year}" }))
                    if (place == MALAYSIA) {
                        byState.maxByOrNull { it.value }?.let { add(Stat("Highest state", income(it.value), note = placeName(it.key))) }
                        byState.minByOrNull { it.value }?.let { add(Stat("Lowest state", income(it.value), note = placeName(it.key))) }
                    } else {
                        val national = rows.find { it.place == MALAYSIA && it.year == current.year }?.let(measure.value)
                        add(Stat("Compared with Malaysia", percentChange(national, amount)?.let(::signedPercent) ?: "–", note = income(national)))
                        add(Stat("Rank among states", rankText(place, byState) ?: "–"))
                    }
                },
            )
        }
        item(key = "trend") {
            val colors = extendedColors.chart
            val shown = listOf(place, MALAYSIA).distinct()
            RangeChartCard(
                title = "${measure.label} income by survey",
                series = shown.mapIndexed { i, name ->
                    val points = rows.filter { it.place == name }.mapNotNull { row -> measure.value(row)?.let { Dated(yearDate(row.year), it) } }
                    RangeSeries(placeName(name), colors[i], points)
                },
                ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.THIRTY_YEARS, HistoryRange.ALL),
                unit = "RM a month",
                initial = HistoryRange.THIRTY_YEARS,
                dateLabel = ::yearLabel,
                valueFormat = ::income,
            )
        }
        if (place == MALAYSIA) {
            item(key = "ranking") {
                StateRankingCard("${measure.label} income by state, ${current.year}", byState, "RM a month") { wholeNumber(it) }
            }
            item(key = "states") {
                DataTable(
                    title = "States in ${current.year}, RM a month",
                    columns = listOf("State", "Median", "Mean"),
                    rows = states.sortedBy { placeName(it.place) }.map { row ->
                        DataRow(placeName(row.place), listOf(wholeNumber(row.median), wholeNumber(row.mean)))
                    },
                    initialRows = 16,
                )
            }
        }
        item(key = "surveys") {
            DataTable(
                title = "${placeName(place)} by survey, RM a month",
                columns = listOf("Year", "Median", "Mean"),
                rows = mine.asReversed().map { row -> DataRow("${row.year}", listOf(wholeNumber(row.median), wholeNumber(row.mean))) },
            )
        }
    }
}
