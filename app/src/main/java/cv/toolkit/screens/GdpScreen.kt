package cv.toolkit.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.growthPerYear
import cv.toolkit.data.loadCsv
import cv.toolkit.data.shortFigure
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.wholeNumber
import cv.toolkit.data.yearDate
import cv.toolkit.data.yearLabel
import cv.toolkit.data.yearOf
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleBarChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.signedPercent
import cv.toolkit.ui.theme.extendedColors

/** One year in ringgit at 2015 prices, so that growth is real growth. */
internal data class GdpYear(val year: Int, val gdp: Double?, val gni: Double?, val gdpPerPerson: Double?, val gniPerPerson: Double?)

private val columns = listOf("series", "date", "gdp", "gni", "gdp_capita", "gni_capita")

/**
 * One row of the file, or null when it holds growth rates instead of amounts. The file states the
 * totals in millions of ringgit but the figures per person in single ringgit.
 */
internal fun gdpYear(cells: List<String>): GdpYear? {
    val year = yearOf(cells[1])
    if (cells[0] != "abs" || year == null) return null
    val (gdp, gni, gdpPerPerson, gniPerPerson) = cells.drop(2).map { it.toDoubleOrNull() }
    return GdpYear(year, gdp?.times(1e6), gni?.times(1e6), gdpPerPerson, gniPerPerson)
}

private enum class GdpMeasure(
    val label: String,
    val longName: String,
    val total: (GdpYear) -> Double?,
    val perPerson: (GdpYear) -> Double?,
) {
    GDP("GDP", "Gross domestic product", { it.gdp }, { it.gdpPerPerson }),
    GNI("GNI", "Gross national income", { it.gni }, { it.gniPerPerson }),
}

private fun ringgitFigure(value: Double?): String = value?.let { "RM ${shortFigure(it)}" } ?: "–"

private fun yearly(rows: List<GdpYear>, value: (GdpYear) -> Double?): List<Dated> =
    rows.mapNotNull { row -> value(row)?.let { Dated(yearDate(row.year), it) } }

@Composable
fun GdpScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        loadCsv(statisticsFile("gdp/gdp_gni_annual_real"), columns, refresh, ::gdpYear)
            .sortedBy { it.year }
            .ifEmpty { throw IllegalStateException("No GDP figures were published. Try again later.") }
    }
    var measure by rememberSaveable { mutableStateOf(GdpMeasure.GDP) }

    DataPage(
        title = stringResource(R.string.gdp_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Department of Statistics Malaysia. All amounts are at 2015 prices, so inflation is left out. " +
            "GDP is what is produced in Malaysia; GNI is what Malaysians earn, at home and abroad.",
        filters = { PillTabs(GdpMeasure.entries, measure, { measure = it }, Modifier.fillMaxWidth()) { it.label } },
    ) { rows ->
        val totals = yearly(rows, measure.total)
        val current = totals.lastOrNull() ?: return@DataPage
        val year = yearOf(current.date) ?: return@DataPage
        fun valueIn(wanted: Int, value: (GdpYear) -> Double?): Double? = rows.find { it.year == wanted }?.let(value)
        val growth = percentChange(valueIn(year - 1, measure.total), current.value)

        item(key = "hero") {
            HeroStat(
                label = measure.longName,
                value = ringgitFigure(current.value),
                period = "$year",
                change = growth,
                changeNote = "since ${year - 1}",
                rise = RiseIs.GOOD,
                history = totals.map { it.value.toFloat() },
            )
        }
        item(key = "tiles") {
            val perPerson = valueIn(year, measure.perPerson)
            val other = GdpMeasure.entries.first { it != measure }
            val tenYearGrowth = valueIn(year - 10, measure.total)?.let { growthPerYear(it, current.value, 10) }
            StatGrid(
                listOf(
                    Stat(
                        "${measure.label} per person", ringgitFigure(perPerson), note = "since ${year - 1}",
                        change = percentChange(valueIn(year - 1, measure.perPerson), perPerson), rise = RiseIs.GOOD,
                    ),
                    Stat(
                        other.label, ringgitFigure(valueIn(year, other.total)), note = "since ${year - 1}",
                        change = percentChange(valueIn(year - 1, other.total), valueIn(year, other.total)), rise = RiseIs.GOOD,
                    ),
                    Stat("Average yearly growth", tenYearGrowth?.let(::signedPercent) ?: "–", note = "${year - 10} to $year"),
                    Stat("Growth since 2000", percentChange(valueIn(2000, measure.total), current.value)?.let(::signedPercent) ?: "–"),
                ),
            )
        }
        item(key = "totals") {
            RangeChartCard(
                title = "Size of the economy",
                series = GdpMeasure.entries.mapIndexed { i, each -> RangeSeries(each.label, extendedColors.chart[i], yearly(rows, each.total)) },
                ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.THIRTY_YEARS, HistoryRange.ALL),
                unit = "RM a year at 2015 prices",
                initial = HistoryRange.ALL,
                dateLabel = ::yearLabel,
                valueFormat = { ringgitFigure(it) },
            )
        }
        item(key = "growth") {
            val growthByYear = totals.zipWithNext().mapNotNull { (from, to) ->
                percentChange(from.value, to.value)?.let { ChartPoint(yearLabel(to.date), it.toFloat()) }
            }
            SectionCard(title = "${measure.label} growth, last 20 years") {
                SimpleBarChart(growthByYear.takeLast(20), yAxisLabel = "% a year", valueFormat = ::signedPercent)
            }
        }
        item(key = "per-person") {
            RangeChartCard(
                title = "Per person",
                series = GdpMeasure.entries.mapIndexed { i, each -> RangeSeries(each.label, extendedColors.chart[i], yearly(rows, each.perPerson)) },
                ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.THIRTY_YEARS, HistoryRange.ALL),
                unit = "RM a year at 2015 prices",
                initial = HistoryRange.ALL,
                dateLabel = ::yearLabel,
                valueFormat = { "RM ${wholeNumber(it)}" },
            )
        }
        item(key = "table") {
            DataTable(
                title = "${measure.label} by year, RM",
                columns = listOf("Year", "Total", "Per person"),
                rows = totals.indices.reversed().map { i ->
                    val row = totals[i]
                    val change = percentChange(totals.getOrNull(i - 1)?.value, row.value)
                    DataRow(
                        yearLabel(row.date),
                        listOf(shortFigure(row.value), wholeNumber(yearOf(row.date)?.let { valueIn(it, measure.perPerson) })),
                        note = change?.let(::signedPercent),
                    )
                },
            )
        }
    }
}
