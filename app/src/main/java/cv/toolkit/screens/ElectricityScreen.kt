package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.monthLabel
import cv.toolkit.data.yearBefore
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.DonutChart
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

/** Monthly consumption in GWh (million kWh). */
internal data class ElectricityRow(val date: String?, val sector: String?, val consumption: Double?)

/** The parts that add up to the total. "local" is homes and business together, so it is not one of them. */
private enum class PowerUse(val sector: String, val label: String) {
    HOMES("local_domestic", "Homes"),
    BUSINESS("local_commercial", "Business and industry"),
    EXPORTS("exports", "Exports"),
    LOSSES("losses", "Lost in the grid"),
}

/** Consumption by sector in TWh, each oldest first. */
internal fun electricityBySector(rows: List<ElectricityRow>): Map<String, List<Dated>> =
    rows.filter { it.date != null && it.sector != null && it.consumption != null }
        .sortedBy { it.date }
        .groupBy({ it.sector.orEmpty() }, { Dated(it.date.orEmpty(), (it.consumption ?: 0.0) / 1000) })

private fun terawattHours(value: Double?): String =
    if (value == null) "–" else "${fixedNumber(value, if (value < 1) 2 else 1)} TWh"

@Composable
fun ElectricityScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        val rows = OpenData.json<List<ElectricityRow>>(
            malaysiaDataset("electricity_consumption", limit = 2000),
            object : TypeToken<List<ElectricityRow>>() {}.type,
            refresh,
        )
        electricityBySector(rows)
    }

    DataPage(
        title = stringResource(R.string.electricity_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "TNB, Sabah Electricity, Sarawak Energy, the Energy Commission and DOSM, via data.gov.my. " +
            "The latest six months may still be revised. 1 TWh is a billion kWh.",
    ) { sectors ->
        val total = sectors["total"].orEmpty()
        val latest = total.lastOrNull()
        if (latest != null) {
            item(key = "hero") {
                val before = total.yearBefore(latest)
                HeroStat(
                    label = "Total consumption",
                    value = fixedNumber(latest.value, 1),
                    unit = "TWh",
                    period = monthLabel(latest.date),
                    change = percentChange(before?.value, latest.value),
                    changeNote = before?.let { "vs ${monthLabel(it.date)}" },
                    history = total.takeLast(25).map { it.value.toFloat() },
                )
            }
        }
        item(key = "tiles") {
            val colors = extendedColors.chart
            StatGrid(
                PowerUse.entries.mapIndexed { i, use ->
                    val months = sectors[use.sector].orEmpty()
                    val now = months.lastOrNull()
                    val before = now?.let { months.yearBefore(it) }
                    Stat(
                        label = use.label,
                        value = terawattHours(now?.value),
                        color = colors[i],
                        change = percentChange(before?.value, now?.value),
                        note = before?.let { "vs ${monthLabel(it.date)}" },
                    )
                },
            )
        }
        if (latest != null) {
            item(key = "shares") {
                val shares = PowerUse.entries.map { use ->
                    ChartPoint(use.label, (sectors[use.sector]?.find { it.date == latest.date }?.value ?: 0.0).toFloat())
                }
                SectionCard(title = "Where it went, ${monthLabel(latest.date)}") {
                    DonutChart(shares, centerLabel = "in total", valueFormat = ::terawattHours)
                }
            }
        }
        item(key = "total") {
            RangeChartCard(
                title = "Total by month",
                series = listOf(RangeSeries("Total", extendedColors.chart[0], total)),
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.ALL),
                unit = "TWh",
                initial = HistoryRange.FIVE_YEARS,
                valueFormat = { "${fixedNumber(it)} TWh" },
            )
        }
        item(key = "sectors") {
            val colors = extendedColors.chart
            RangeChartCard(
                title = "Homes and business",
                series = listOf(PowerUse.HOMES, PowerUse.BUSINESS).mapIndexed { i, use ->
                    RangeSeries(use.label, colors[i], sectors[use.sector].orEmpty())
                },
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.ALL),
                unit = "TWh",
                initial = HistoryRange.FIVE_YEARS,
                valueFormat = { "${fixedNumber(it)} TWh" },
            )
        }
        item(key = "table") {
            val columns = listOf("total", PowerUse.HOMES.sector, PowerUse.BUSINESS.sector).map { sector ->
                sectors[sector].orEmpty().associate { it.date to it.value }
            }
            DataTable(
                title = "By month, TWh",
                columns = listOf("Month", "Total", "Homes", "Business"),
                rows = total.asReversed().map { month ->
                    DataRow(monthLabel(month.date), columns.map { column -> column[month.date]?.let { fixedNumber(it, 3) } ?: "–" })
                },
            )
        }
    }
}
