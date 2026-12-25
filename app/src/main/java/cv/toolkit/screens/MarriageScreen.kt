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
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.loadCsv
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearDate
import cv.toolkit.data.yearLabel
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

/** The file has one row a year for each sex. */
internal data class MarriageRow(val year: Int, val sex: String, val marriages: Double?, val rate: Double?)

/** One year's marriages. The rates are per 1,000 unmarried men or women. */
internal data class MarriageYear(val year: Int, val marriages: Double, val menRate: Double?, val womenRate: Double?)

/** Every marriage has a row under each sex, so the two counts are the same marriages: never add them. */
internal fun marriageYears(rows: List<MarriageRow>): List<MarriageYear> =
    rows.groupBy { it.year }.toSortedMap().mapNotNull { (year, both) ->
        val count = both.firstNotNullOfOrNull { it.marriages } ?: return@mapNotNull null
        MarriageYear(year, count, both.find { it.sex == "male" }?.rate, both.find { it.sex == "female" }?.rate)
    }

private fun rate(value: Double?): String = value?.let { fixedNumber(it, 1) } ?: "–"

@Composable
fun MarriageScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        val rows = loadCsv(statisticsFile("demography/marriages"), listOf("date", "sex", "abs", "rate"), refresh) { (date, sex, count, rate) ->
            yearOf(date)?.let { MarriageRow(it, sex, count.toDoubleOrNull(), rate.toDoubleOrNull()) }
        }
        marriageYears(rows).ifEmpty { throw IllegalStateException("No marriage figures were published. Try again later.") }
    }
    var chosenYear by rememberSaveable { mutableStateOf<Int?>(null) }
    val years = remember(loader.data) { loader.data.orEmpty().map { it.year }.sortedDescending() }
    val year = chosenYear?.takeIf { it in years } ?: years.firstOrNull()

    DataPage(
        title = stringResource(R.string.marriage_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Department of Statistics Malaysia. Counts marriages registered in Malaysia, Muslim and non-Muslim.",
        filters = if (year == null) null else {
            { ChipSelector(years, year, { chosenYear = it }) }
        },
    ) { rows ->
        val current = rows.find { it.year == year } ?: return@DataPage
        val before = rows.find { it.year == current.year - 1 }
        val span = "${rows.first().year} to ${rows.last().year}"

        item(key = "hero") {
            HeroStat(
                label = "Marriages registered",
                value = wholeNumber(current.marriages),
                period = "${current.year}",
                change = percentChange(before?.marriages, current.marriages),
                changeNote = "since ${current.year - 1}",
                history = rows.filter { it.year <= current.year }.map { it.marriages.toFloat() },
            )
        }
        item(key = "tiles") {
            val colors = extendedColors.chart
            val peak = rows.maxBy { it.marriages }
            StatGrid(
                listOf(
                    Stat("Women who married", rate(current.womenRate), note = "per 1,000 unmarried women", color = colors[0]),
                    Stat("Men who married", rate(current.menRate), note = "per 1,000 unmarried men", color = colors[1]),
                    Stat("Average a year", wholeNumber(rows.map { it.marriages }.average()), note = span),
                    Stat("Most in one year", wholeNumber(peak.marriages), note = "${peak.year}"),
                ),
            )
        }
        item(key = "trend") {
            RangeChartCard(
                title = "Marriages by year",
                series = listOf(
                    RangeSeries("Marriages", extendedColors.chart[0], rows.map { Dated(yearDate(it.year), it.marriages) }),
                ),
                ranges = listOf(HistoryRange.ALL),
                dateLabel = ::yearLabel,
                valueFormat = { wholeNumber(it) },
            )
        }
        item(key = "rates") {
            val colors = extendedColors.chart
            fun line(label: String, i: Int, value: (MarriageYear) -> Double?) =
                RangeSeries(label, colors[i], rows.mapNotNull { row -> value(row)?.let { Dated(yearDate(row.year), it) } })
            RangeChartCard(
                title = "Marriage rate",
                series = listOf(line("Women", 0) { it.womenRate }, line("Men", 1) { it.menRate }),
                ranges = listOf(HistoryRange.ALL),
                unit = "Per 1,000 unmarried people of the same sex",
                dateLabel = ::yearLabel,
                valueFormat = { fixedNumber(it, 1) },
            )
        }
        item(key = "table") {
            DataTable(
                title = "By year",
                columns = listOf("Year", "Marriages"),
                rows = rows.asReversed().map { row ->
                    DataRow(
                        "${row.year}",
                        listOf(wholeNumber(row.marriages)),
                        note = "Women ${rate(row.womenRate)}, men ${rate(row.menRate)} per 1,000",
                    )
                },
            )
        }
    }
}
