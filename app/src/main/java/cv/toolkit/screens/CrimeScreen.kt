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
import cv.toolkit.data.MALAYSIA
import cv.toolkit.data.OpenData
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.placeName
import cv.toolkit.data.placesInOrder
import cv.toolkit.data.rankText
import cv.toolkit.data.shareText
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleBarChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.signedPercent

/** A yearly count. "all" rows hold the total of their category, and Malaysia rows the total of the states. */
internal data class CrimeRow(val date: String?, val state: String?, val category: String?, val type: String?, val crimes: Double?)

/** What can be picked, and which rows to add up for it. A null [category] takes both. */
internal enum class CrimeType(val label: String, private val category: String?, private val types: Set<String>) {
    ALL("All crimes", null, setOf("all")),
    VIOLENT("Violent crimes", "assault", setOf("all")),
    MURDER("Murder", "assault", setOf("murder")),
    RAPE("Rape", "assault", setOf("rape")),
    ROBBERY(
        "Robbery", "assault",
        setOf("robbery_solo_armed", "robbery_solo_unarmed", "robbery_gang_armed", "robbery_gang_unarmed"),
    ),
    INJURY("Causing injury", "assault", setOf("causing_injury")),
    PROPERTY("Property crimes", "property", setOf("all")),
    BREAK_IN("Burglary", "property", setOf("break_in")),
    VEHICLE("Vehicle theft", "property", setOf("theft_vehicle_motorcar", "theft_vehicle_motorcycle", "theft_vehicle_lorry")),
    THEFT("Other theft", "property", setOf("theft_other"));

    fun matches(row: CrimeRow): Boolean = row.type in types && (category == null || row.category == category)

    /** The single types this one is made of, or none if it is a single type itself. */
    val parts: List<CrimeType>
        get() = if ("all" !in types) emptyList()
        else entries.filter { "all" !in it.types && (category == null || it.category == category) }
}

/** Crimes of one [type] by place and year. */
internal fun crimesByPlace(rows: List<CrimeRow>, type: CrimeType): Map<String, Map<Int, Double>> = rows
    .filter { type.matches(it) && it.state != null && it.crimes != null }
    .groupBy { it.state.orEmpty() }
    .mapValues { (_, mine) ->
        mine.filter { it.date != null }
            .groupBy { yearOf(it.date.orEmpty()) ?: 0 }
            .mapValues { (_, same) -> same.sumOf { it.crimes ?: 0.0 } }
            .toSortedMap()
    }

@Composable
fun CrimeScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        val rows: List<CrimeRow> = OpenData.json(
            malaysiaDataset("crime_district", limit = 5000, filter = "All@district"),
            object : TypeToken<List<CrimeRow>>() {}.type,
            refresh,
            maxAgeMinutes = 360,
        )
        rows.ifEmpty { throw IllegalStateException("No crime figures were published. Try again later.") }
    }
    var type by rememberSaveable { mutableStateOf(CrimeType.ALL) }
    var place by rememberSaveable { mutableStateOf(MALAYSIA) }
    var chosenYear by rememberSaveable { mutableStateOf<Int?>(null) }

    val all = loader.data
    val counts = remember(all, type) { crimesByPlace(all.orEmpty(), type) }
    val places = remember(all) { placesInOrder(listOf(MALAYSIA) + all.orEmpty().mapNotNull { it.state }) }
    val mine = counts[place].orEmpty()
    val years = mine.keys.sortedDescending()
    val year = chosenYear?.takeIf { it in years } ?: years.firstOrNull()

    DataPage(
        title = stringResource(R.string.crime_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Royal Malaysia Police and Department of Statistics Malaysia, via data.gov.my. " +
            "Confirmed crimes, not every report. Putrajaya is counted in Kuala Lumpur, and Labuan in Sabah.",
        filters = {
            PlaceYearFilters(places, place, { place = it }, years, year, { chosenYear = it })
            ChipSelector(CrimeType.entries, type, { type = it }) { it.label }
        },
    ) { rows ->
        if (year == null) return@DataPage
        val current = mine[year]
        val byState = counts.filterKeys { it != MALAYSIA }.mapNotNull { (state, crimes) -> crimes[year]?.let { state to it } }.toMap()
        val first = mine.keys.min()
        val last = mine.keys.max()

        item(key = "hero") {
            HeroStat(
                label = "${type.label} in ${placeName(place)}",
                value = wholeNumber(current),
                period = "$year",
                change = percentChange(mine[year - 1], current),
                changeNote = "since ${year - 1}",
                rise = RiseIs.BAD,
                history = mine.filterKeys { it <= year }.values.map { it.toFloat() },
            )
        }
        item(key = "tiles") {
            val peak = mine.maxBy { it.value }
            StatGrid(
                buildList {
                    add(Stat("Average a year", wholeNumber(mine.values.average()), note = "$first to $last"))
                    add(Stat("All years together", wholeNumber(mine.values.sum()), note = "$first to $last"))
                    if (place == MALAYSIA) {
                        add(Stat("Most in one year", wholeNumber(peak.value), note = "${peak.key}"))
                        val change = percentChange(mine[first], current).takeIf { year != first }
                        add(Stat("Change since $first", change?.let(::signedPercent) ?: "–"))
                    } else {
                        add(Stat("Share of Malaysia", shareText(current, counts[MALAYSIA]?.get(year))))
                        add(Stat("Rank among states", rankText(place, byState) ?: "–", note = "1 has the most"))
                    }
                },
            )
        }
        item(key = "years") {
            SectionCard(title = "${type.label} by year") {
                SimpleBarChart(mine.map { (each, count) -> ChartPoint("$each", count.toFloat()) }, valueFormat = { wholeNumber(it) })
            }
        }
        if (type.parts.isNotEmpty()) {
            item(key = "types") {
                val byType = type.parts.mapNotNull { part ->
                    crimesByPlace(rows, part)[place]?.get(year)?.let { part.label to it }
                }
                RankingCard("By type of crime, $year", byType.toMap()) { wholeNumber(it) }
            }
        }
        if (place == MALAYSIA) {
            item(key = "ranking") {
                StateRankingCard("By state, $year", byState) { wholeNumber(it) }
            }
        }
        item(key = "table") {
            DataTable(
                title = "By year",
                columns = listOf("Year", "Crimes", "Change"),
                rows = years.map { each ->
                    val change = percentChange(mine[each - 1], mine[each])
                    DataRow("$each", listOf(wholeNumber(mine[each]), change?.let(::signedPercent) ?: "–"))
                },
            )
        }
    }
}
