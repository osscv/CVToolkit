package cv.toolkit.screens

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
import cv.toolkit.data.MALAYSIA
import cv.toolkit.data.OpenData
import cv.toolkit.data.loadCsv
import cv.toolkit.data.loadOrNull
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.placeName
import cv.toolkit.data.placesInOrder
import cv.toolkit.data.rankText
import cv.toolkit.data.shareText
import cv.toolkit.data.shortFigure
import cv.toolkit.data.signedCount
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearDate
import cv.toolkit.data.yearLabel
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.DonutChart
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleBarChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.signedPercent
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private const val ALL_AGES = "overall"
private const val ALL_GROUPS = "overall"
private const val BOTH_SEXES = "both"

private val ethnicGroups = listOf(
    "bumi_malay" to "Malay",
    "bumi_other" to "Other Bumiputera",
    "chinese" to "Chinese",
    "indian" to "Indian",
    "other_citizen" to "Other citizens",
    "other_noncitizen" to "Non-citizens",
)

/** The API gives thousands of people, in rows for one year or one state and year. */
internal data class PopulationRow(val date: String?, val state: String?, val population: Double?)

/** One group of people in one state, in the latest year. */
internal data class PopulationGroup(
    val state: String,
    val year: Int,
    val sex: String,
    val age: String,
    val ethnicity: String,
    val people: Double,
)

internal fun peopleFrom(thousands: Double): Double = Math.round(thousands * 1000).toDouble()

/** Who lives in one state, or in all of them for [MALAYSIA]. */
internal class PopulationProfile(groups: List<PopulationGroup>, place: String) {
    private val mine = groups.filter { place == MALAYSIA || it.state == place }

    private fun sum(sex: String = BOTH_SEXES, age: String = ALL_AGES, ethnicity: String = ALL_GROUPS): Double =
        mine.filter { it.sex == sex && it.age == age && it.ethnicity == ethnicity }.sumOf { it.people }

    val total = sum()
    val men = sum(sex = "male")
    val women = sum(sex = "female")
    val byEthnicity: List<Pair<String, Double>> = ethnicGroups.map { (code, name) -> name to sum(ethnicity = code) }

    /** Five-year age groups, youngest first: "0-4" … "85+". */
    val byAge: List<Pair<String, Double>> = mine.map { it.age }.distinct()
        .filter { it != ALL_AGES }
        .sortedBy { firstAge(it) }
        .map { it to sum(age = it) }

    fun aged(from: Int, to: Int = Int.MAX_VALUE): Double = byAge.filter { firstAge(it.first) in from..to }.sumOf { it.second }
}

private fun firstAge(group: String): Int = group.takeWhile { it.isDigit() }.toIntOrNull() ?: 0

private class PopulationData(
    /** Whole country, every year since 1970. */
    val national: List<Dated>,
    /** Year, then state. */
    val byState: Map<Int, Map<String, Double>>,
    val groups: List<PopulationGroup>,
) {
    val latestYear: Int = groups.maxOf { it.year }
}

/** Year → state → people. */
internal fun populationByState(older: List<PopulationRow>, latest: List<PopulationGroup>): Map<Int, Map<String, Double>> {
    val rows = older.mapNotNull { row ->
        val year = row.date?.let(::yearOf)
        if (year == null || row.state == null || row.state == MALAYSIA || row.population == null) null
        else Triple(year, row.state, peopleFrom(row.population))
    } + latest
        .filter { it.sex == BOTH_SEXES && it.age == ALL_AGES && it.ethnicity == ALL_GROUPS }
        .map { Triple(it.year, it.state, it.people) }
    return rows.groupBy({ it.first }, { it.second to it.third }).mapValues { it.value.toMap() }
}

private suspend fun loadPopulation(refresh: Boolean): PopulationData = coroutineScope {
    val rowType = object : TypeToken<List<PopulationRow>>() {}.type
    val national = async {
        OpenData.json<List<PopulationRow>>(
            malaysiaDataset("population_malaysia", limit = 200, filter = "both@sex,overall@age,overall@ethnicity"),
            rowType, refresh, maxAgeMinutes = 360,
        )
    }
    // The API has no state figures after 2023; the newest year is only in the published file.
    val older = async {
        loadOrNull {
            OpenData.json<List<PopulationRow>>(
                malaysiaDataset("population_state", limit = 500, filter = "overall_age@age,overall_sex@sex,overall_ethnicity@ethnicity"),
                rowType, refresh, maxAgeMinutes = 360,
            )
        }
    }
    val groups = loadCsv(
        statisticsFile("population/population_state_latest"),
        listOf("state", "date", "sex", "age", "ethnicity", "population"),
        refresh,
    ) { (state, date, sex, age, ethnicity, thousands) ->
        val year = yearOf(date)
        val people = thousands.toDoubleOrNull()?.let(::peopleFrom)
        if (year == null || people == null) null else PopulationGroup(state, year, sex, age, ethnicity, people)
    }
    PopulationData(
        national = national.await()
            .mapNotNull { row -> row.population?.let { Dated(row.date.orEmpty(), peopleFrom(it)) } }
            .sortedBy { it.date },
        byState = populationByState(older.await().orEmpty(), groups),
        groups = groups,
    )
}

private operator fun <T> List<T>.component6(): T = get(5)

@Composable
fun PopulationScreen(navController: NavController) {
    val loader = rememberLoader { refresh -> loadPopulation(refresh) }
    var place by rememberSaveable { mutableStateOf(MALAYSIA) }
    var chosenYear by rememberSaveable { mutableStateOf<Int?>(null) }

    val loaded = loader.data
    val years = remember(loaded) { loaded?.byState?.keys.orEmpty().sortedDescending() }
    val year = chosenYear?.takeIf { it in years } ?: years.firstOrNull()
    val places = remember(loaded) {
        placesInOrder(listOf(MALAYSIA) + loaded?.byState?.values.orEmpty().flatMap { it.keys })
    }
    val profile = remember(loaded, place, year) {
        loaded?.takeIf { it.latestYear == year }?.let { PopulationProfile(it.groups, place) }
    }

    DataPage(
        title = stringResource(R.string.population_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Department of Statistics Malaysia, mid-year estimates. State figures cover 2020 to 2023 and the latest year.",
        filters = { PlaceYearFilters(places, place, { place = it }, years, year, { chosenYear = it }) },
    ) { data ->
        if (year == null) return@DataPage
        val states = data.byState[year].orEmpty()
        val national = data.national.find { it.date == yearDate(year) }?.value ?: states.values.sum()
        val people = if (place == MALAYSIA) national else states[place]
        val beforeYear = if (place == MALAYSIA) year - 1 else data.byState.keys.filter { it < year }.maxOrNull()
        val before = if (place == MALAYSIA) {
            data.national.find { it.date == yearDate(year - 1) }?.value
        } else {
            data.byState[beforeYear]?.get(place)
        }

        item(key = "hero") {
            HeroStat(
                label = "People living in ${placeName(place)}",
                value = wholeNumber(people),
                period = "$year",
                change = percentChange(before, people),
                changeNote = "since $beforeYear",
                history = if (place == MALAYSIA) {
                    data.national.filter { it.date <= yearDate(year) }.map { it.value.toFloat() }
                } else {
                    emptyList()
                },
            )
        }
        item(key = "tiles") {
            StatGrid(
                buildList {
                    if (place == MALAYSIA) {
                        val largest = states.maxByOrNull { it.value }
                        add(Stat("Added in a year", if (before == null) "–" else signedCount(national - before)))
                        if (largest != null) {
                            add(Stat("Live in ${placeName(largest.key)}", shareText(largest.value, national), note = "the largest state"))
                        }
                    } else {
                        add(Stat("Share of Malaysia", shareText(people, national)))
                        add(Stat("Rank by population", rankText(place, states) ?: "–"))
                    }
                    if (profile != null) {
                        add(Stat("Men", shareText(profile.men, profile.total), note = shortFigure(profile.men)))
                        add(Stat("Women", shareText(profile.women, profile.total), note = shortFigure(profile.women)))
                        val young = profile.aged(0, 14)
                        val old = profile.aged(65)
                        add(Stat("Aged under 15", shareText(young, profile.total), note = shortFigure(young)))
                        add(Stat("Aged 65 and over", shareText(old, profile.total), note = shortFigure(old)))
                    }
                },
            )
        }
        if (place == MALAYSIA) {
            item(key = "trend") {
                RangeChartCard(
                    title = "Population over time",
                    series = listOf(RangeSeries(MALAYSIA, extendedColors.chart[0], data.national)),
                    ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.THIRTY_YEARS, HistoryRange.ALL),
                    unit = "People",
                    initial = HistoryRange.ALL,
                    dateLabel = ::yearLabel,
                    valueFormat = { wholeNumber(it) },
                )
            }
            item(key = "ranking") {
                StateRankingCard("People by state, $year", states) { wholeNumber(it) }
            }
        }
        if (profile != null) {
            item(key = "ethnicity") {
                SectionCard(title = "Ethnic groups, $year") {
                    DonutChart(
                        profile.byEthnicity.map { (name, count) -> ChartPoint(name, count.toFloat()) },
                        centerLabel = "people",
                    )
                }
            }
            item(key = "ages") {
                SectionCard(title = "Age groups, $year") {
                    SimpleBarChart(
                        profile.byAge.map { (ages, count) -> ChartPoint(ages, count.toFloat()) },
                        yAxisLabel = "People by age in years",
                        valueFormat = { wholeNumber(it) },
                    )
                }
            }
        }
        if (place == MALAYSIA) {
            item(key = "states") {
                DataTable(
                    title = "States, A to Z",
                    columns = listOf("State", "People"),
                    rows = states.entries.sortedBy { placeName(it.key) }.map { (state, count) ->
                        DataRow(placeName(state), listOf(wholeNumber(count)), note = "${shareText(count, national)} of Malaysia")
                    },
                    initialRows = 16,
                )
            }
            item(key = "years") {
                DataTable(
                    title = "By year",
                    columns = listOf("Year", "People"),
                    rows = data.national.indices.reversed().map { i ->
                        val row = data.national[i]
                        val change = percentChange(data.national.getOrNull(i - 1)?.value, row.value)
                        DataRow(yearLabel(row.date), listOf(wholeNumber(row.value)), note = change?.let(::signedPercent))
                    },
                )
            }
        } else {
            item(key = "years") {
                DataTable(
                    title = "By year",
                    columns = listOf("Year", "People"),
                    rows = years.mapNotNull { each ->
                        data.byState[each]?.get(place)?.let { DataRow("$each", listOf(wholeNumber(it))) }
                    },
                )
            }
        }
    }
}
