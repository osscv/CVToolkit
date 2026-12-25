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
import cv.toolkit.data.monthLabel
import cv.toolkit.data.monthsBefore
import cv.toolkit.data.pointsText
import cv.toolkit.data.roundTo
import cv.toolkit.data.shortFigure
import cv.toolkit.data.statisticsFile
import cv.toolkit.data.wholeNumber
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

/** One month of the labour force survey: people, and rates in percent. */
internal data class LabourMonth(
    val date: String,
    val labourForce: Double?,
    val employed: Double?,
    val unemployed: Double?,
    val outside: Double?,
    val participation: Double?,
    val employmentRatio: Double?,
    val unemployment: Double?,
)

private val columns = listOf("date", "lf", "lf_employed", "lf_unemployed", "lf_outside", "p_rate", "ep_ratio", "u_rate")

/** The file counts people in thousands. */
internal fun labourMonth(cells: List<String>): LabourMonth? {
    if (cells[0].length < 7) return null
    fun people(i: Int) = cells[i].toDoubleOrNull()?.let { Math.round(it * 1000).toDouble() }
    fun rate(i: Int) = cells[i].toDoubleOrNull()
    return LabourMonth(cells[0], people(1), people(2), people(3), people(4), rate(5), rate(6), rate(7))
}

private fun percent(value: Double?): String = value?.let { "${fixedNumber(it, 1)}%" } ?: "–"

private fun List<LabourMonth>.series(value: (LabourMonth) -> Double?): List<Dated> =
    mapNotNull { month -> value(month)?.let { Dated(month.date, it) } }

private val ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.ALL)

@Composable
fun LabourMarketScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        loadCsv(statisticsFile("labour/lfs_month"), columns, refresh, ::labourMonth)
            .sortedBy { it.date }
            .ifEmpty { throw IllegalStateException("No labour figures were published. Try again later.") }
    }
    var chosenMonth by rememberSaveable { mutableStateOf<String?>(null) }
    val dates = remember(loader.data) { loader.data.orEmpty().map { it.date }.asReversed() }
    val date = chosenMonth?.takeIf { it in dates } ?: dates.firstOrNull()

    DataPage(
        title = stringResource(R.string.labour_market_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Department of Statistics Malaysia, Labour Force Survey. " +
            "Months from January 2025 use the 2020 census, so they don't compare exactly with earlier ones.",
        filters = {
            SelectField("Month", dates, date, { chosenMonth = it }, placeholder = "–", optionLabel = { monthLabel(it) })
        },
    ) { rows ->
        val current = rows.find { it.date == date } ?: return@DataPage
        val yearAgo = rows.find { it.date == monthsBefore(current.date, 12) }
        val since = yearAgo?.let { "since ${monthLabel(it.date)}" }

        item(key = "hero") {
            val change = yearAgo?.unemployment?.let { old -> current.unemployment?.let { roundTo(it - old, 1) } }
            HeroStat(
                label = "Unemployment rate",
                value = percent(current.unemployment),
                period = monthLabel(current.date),
                change = change,
                changeText = change?.let { pointsText(it, 1) },
                changeNote = since,
                rise = RiseIs.BAD,
                history = rows.filter { it.date <= current.date }.takeLast(25).mapNotNull { it.unemployment?.toFloat() },
            )
        }
        item(key = "tiles") {
            fun people(label: String, rise: RiseIs, value: (LabourMonth) -> Double?) = Stat(
                label,
                value(current)?.let(::shortFigure) ?: "–",
                note = since,
                change = percentChange(yearAgo?.let(value), value(current)),
                rise = rise,
            )
            StatGrid(
                listOf(
                    people("Employed", RiseIs.GOOD) { it.employed },
                    people("Unemployed", RiseIs.BAD) { it.unemployed },
                    people("Labour force", RiseIs.NEUTRAL) { it.labourForce },
                    people("Outside the labour force", RiseIs.NEUTRAL) { it.outside },
                    Stat("Participation rate", percent(current.participation), note = "working or looking, ages 15 to 64"),
                    Stat("Employment ratio", percent(current.employmentRatio), note = "with a job, ages 15 to 64"),
                ),
            )
        }
        item(key = "unemployment") {
            RangeChartCard(
                title = "Unemployment rate over time",
                series = listOf(RangeSeries("Unemployment", extendedColors.chart[0], rows.series { it.unemployment })),
                ranges = ranges,
                unit = "% of the labour force",
                initial = HistoryRange.ALL,
                valueFormat = { percent(it) },
            )
        }
        // Employed and unemployed differ thirtyfold: on one axis the smaller would look flat.
        item(key = "employed") {
            RangeChartCard(
                title = "People employed",
                series = listOf(RangeSeries("Employed", extendedColors.chart[0], rows.series { it.employed })),
                ranges = ranges,
                initial = HistoryRange.ALL,
                valueFormat = { wholeNumber(it) },
            )
        }
        item(key = "unemployed") {
            RangeChartCard(
                title = "People unemployed",
                series = listOf(RangeSeries("Unemployed", extendedColors.chart[0], rows.series { it.unemployed })),
                ranges = ranges,
                initial = HistoryRange.ALL,
                valueFormat = { wholeNumber(it) },
            )
        }
        item(key = "table") {
            DataTable(
                title = "By month",
                columns = listOf("Month", "Rate", "Employed"),
                rows = rows.asReversed().map { row ->
                    DataRow(
                        monthLabel(row.date),
                        listOf(percent(row.unemployment), row.employed?.let(::shortFigure) ?: "–"),
                        note = "${wholeNumber(row.unemployed)} unemployed",
                    )
                },
            )
        }
    }
}
