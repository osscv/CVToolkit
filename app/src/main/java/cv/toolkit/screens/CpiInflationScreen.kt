package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.monthLabel
import cv.toolkit.data.pointsText
import cv.toolkit.data.roundTo
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private const val OVERALL = "overall"

private val divisions = listOf(
    OVERALL to "All items",
    "01" to "Food and drinks",
    "02" to "Alcohol and tobacco",
    "03" to "Clothing and footwear",
    "04" to "Housing, water, electricity and gas",
    "05" to "Furniture and household upkeep",
    "06" to "Health",
    "07" to "Transport",
    "08" to "Information and communication",
    "09" to "Recreation, sport and culture",
    "10" to "Education",
    "11" to "Restaurants and accommodation",
    "12" to "Insurance and financial services",
    "13" to "Personal care and other services",
)

internal data class CpiIndexRow(val date: String?, val division: String?, val index: Double?)

internal data class InflationRow(
    val date: String?,
    val division: String?,
    @SerializedName("inflation_yoy") val yearly: Double?,
    @SerializedName("inflation_mom") val monthly: Double?,
)

private class CpiData(val index: List<CpiIndexRow>, val inflation: List<InflationRow>)

/** One month of one spending category. Rates are in percent, the index has 2010 at 100. */
internal data class CpiMonth(val date: String, val yearly: Double?, val monthly: Double?, val index: Double?)

/** Both datasets for one category, joined by month and oldest first. */
internal fun cpiMonths(index: List<CpiIndexRow>, inflation: List<InflationRow>, division: String): List<CpiMonth> {
    val levels = index.filter { it.division == division && it.date != null }.associateBy { it.date }
    val rates = inflation.filter { it.division == division && it.date != null }.associateBy { it.date }
    return (levels.keys + rates.keys).filterNotNull().sorted().map { date ->
        CpiMonth(date, rates[date]?.yearly, rates[date]?.monthly, levels[date]?.index)
    }
}

private fun percent(value: Double?): String = if (value == null) "–" else "${fixedNumber(value, 1)}%"

private fun signed(value: Double?): String = if (value != null && value > 0) "+${percent(value)}" else percent(value)

/** Categories by yearly inflation in [month], highest first. */
private fun yearlyRanking(rows: List<InflationRow>, month: String): List<ChartPoint> {
    val names = divisions.toMap() - OVERALL
    return rows
        .filter { it.date == month && it.division in names && it.yearly != null }
        .sortedByDescending { it.yearly }
        .map { ChartPoint(names.getValue(it.division.orEmpty()), (it.yearly ?: 0.0).toFloat()) }
}

// Ten years and a spare month of all 14 categories.
private const val ROWS = 14 * 122

@Composable
fun CpiInflationScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        coroutineScope {
            val index = async {
                OpenData.json<List<CpiIndexRow>>(
                    malaysiaDataset("cpi_headline", ROWS), object : TypeToken<List<CpiIndexRow>>() {}.type, refresh,
                )
            }
            val inflation = OpenData.json<List<InflationRow>>(
                malaysiaDataset("cpi_headline_inflation", ROWS), object : TypeToken<List<InflationRow>>() {}.type, refresh,
            )
            CpiData(index.await(), inflation)
        }
    }
    var code by rememberSaveable { mutableStateOf(OVERALL) }
    val name = divisions.first { it.first == code }.second
    val months = remember(loader.data, code) { loader.data?.let { cpiMonths(it.index, it.inflation, code) }.orEmpty() }

    DataPage(
        title = stringResource(R.string.cpi_inflation_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Department of Statistics Malaysia, via data.gov.my. Price index: 2010 = 100.",
        filters = {
            SelectField(
                label = "Spending category",
                options = divisions,
                selected = divisions.first { it.first == code },
                onSelect = { code = it.first },
                optionLabel = { it.second },
            )
        },
    ) { data ->
        val rates = months.mapNotNull { month -> month.yearly?.let { Dated(month.date, it) } }
        val levels = months.mapNotNull { month -> month.index?.let { Dated(month.date, it) } }
        val latest = rates.lastOrNull()
        if (latest != null) {
            item(key = "hero") {
                val before = rates.getOrNull(rates.size - 2)
                val change = before?.let { roundTo(latest.value - it.value, 1) }
                HeroStat(
                    label = "Prices compared with a year earlier",
                    value = signed(latest.value),
                    period = monthLabel(latest.date),
                    change = change,
                    changeText = change?.let { pointsText(it, 1) },
                    changeNote = before?.let { "since ${monthLabel(it.date)}" },
                    rise = RiseIs.BAD,
                    history = rates.takeLast(25).map { it.value.toFloat() },
                )
            }
        }
        item(key = "tiles") {
            val last = months.lastOrNull()
            StatGrid(
                listOf(
                    Stat("Change in one month", signed(last?.monthly), note = last?.let { monthLabel(it.date) }),
                    Stat(
                        "Price index",
                        levels.lastOrNull()?.let { fixedNumber(it.value, 1) } ?: "–",
                        note = "2010 = 100",
                    ),
                ),
            )
        }
        val month = data.inflation.mapNotNull { it.date }.maxOrNull().orEmpty()
        val ranking = if (code == OVERALL) yearlyRanking(data.inflation, month) else emptyList()
        if (ranking.isNotEmpty()) {
            item(key = "ranking") {
                SectionCard(title = "Rising fastest, ${monthLabel(month)}") {
                    RankedBars(ranking) { signed(roundTo(it, 1)) }
                }
            }
        }
        item(key = "inflation") {
            RangeChartCard(
                title = "Yearly inflation",
                series = listOf(RangeSeries(name, extendedColors.chart[0], rates)),
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.TEN_YEARS),
                unit = "% change from the same month a year earlier",
                initial = HistoryRange.FIVE_YEARS,
                valueFormat = { percent(roundTo(it, 1)) },
            )
        }
        item(key = "index") {
            RangeChartCard(
                title = "Price index",
                series = listOf(RangeSeries(name, extendedColors.chart[0], levels)),
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.TEN_YEARS),
                unit = "2010 = 100",
                initial = HistoryRange.FIVE_YEARS,
                valueFormat = { fixedNumber(it, 1) },
            )
        }
        item(key = "table") {
            DataTable(
                title = "By month",
                columns = listOf("Month", "Yearly", "Monthly", "Index"),
                rows = months.asReversed().map { month ->
                    DataRow(
                        monthLabel(month.date),
                        listOf(percent(month.yearly), percent(month.monthly), month.index?.let { fixedNumber(it, 1) } ?: "–"),
                    )
                },
            )
        }
    }
}
