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
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.pointsText
import cv.toolkit.data.roundTo
import cv.toolkit.data.yearLabel
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

private data class EpfDividendYear(val date: String?, val conventional: Double?, val shariah: Double?)

private enum class EpfAccount(val label: String, val rate: (EpfDividendYear) -> Double?) {
    CONVENTIONAL("Conventional", EpfDividendYear::conventional),
    SHARIAH("Shariah", EpfDividendYear::shariah),
}

private fun EpfAccount.rates(years: List<EpfDividendYear>): List<Dated> =
    years.mapNotNull { year -> rate(year)?.let { Dated(year.date.orEmpty(), it) } }

/** When [value] was paid: "2017", or "1983 to 1987" when it was paid more than once. */
internal fun yearsWith(rates: List<Dated>, value: Double): String {
    val years = rates.filter { it.value == value }.map { yearLabel(it.date) }
    return when {
        years.size < 2 -> years.firstOrNull().orEmpty()
        years.last().toInt() - years.first().toInt() == years.size - 1 -> "${years.first()} to ${years.last()}"
        else -> "${years.size} times, last in ${years.last()}"
    }
}

private fun rateOf(value: Double?): String = if (value == null) "–" else "${fixedNumber(value)}%"

@Composable
fun EpfDividendScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        OpenData.json<List<EpfDividendYear>>(
            malaysiaDataset("epf_dividend", limit = 200),
            object : TypeToken<List<EpfDividendYear>>() {}.type,
            refresh,
        ).filter { it.date != null }.sortedBy { it.date }
    }
    var account by rememberSaveable { mutableStateOf(EpfAccount.CONVENTIONAL) }

    DataPage(
        title = stringResource(R.string.epf_dividend_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Employees Provident Fund, via data.gov.my",
        filters = { PillTabs(EpfAccount.entries, account, { account = it }, Modifier.fillMaxWidth()) { it.label } },
    ) { years ->
        val rates = account.rates(years)
        val latest = rates.lastOrNull()
        if (latest != null) {
            item(key = "hero") {
                val before = rates.getOrNull(rates.size - 2)
                val change = before?.let { roundTo(latest.value - it.value, 2) }
                HeroStat(
                    label = "${account.label} savings",
                    value = rateOf(latest.value),
                    period = yearLabel(latest.date),
                    change = change,
                    changeText = change?.let { pointsText(it) },
                    changeNote = before?.let { "since ${yearLabel(it.date)}" },
                    rise = RiseIs.GOOD,
                    history = rates.takeLast(20).map { it.value.toFloat() },
                )
            }
            item(key = "tiles") {
                val high = rates.maxOf { it.value }
                val low = rates.minOf { it.value }
                StatGrid(
                    listOf(
                        Stat("5-year average", rateOf(rates.takeLast(5).map { it.value }.average())),
                        Stat("Average since ${yearLabel(rates.first().date)}", rateOf(rates.map { it.value }.average())),
                        Stat("Highest", rateOf(high), note = yearsWith(rates, high)),
                        Stat("Lowest", rateOf(low), note = yearsWith(rates, low)),
                    ),
                )
            }
        }
        item(key = "chart") {
            val colors = extendedColors.chart
            RangeChartCard(
                title = "Dividend by year",
                series = EpfAccount.entries.mapIndexed { i, each -> RangeSeries(each.label, colors[i], each.rates(years)) },
                ranges = listOf(HistoryRange.TEN_YEARS, HistoryRange.THIRTY_YEARS, HistoryRange.ALL),
                unit = "% a year",
                initial = HistoryRange.TEN_YEARS,
                dateLabel = ::yearLabel,
                valueFormat = ::rateOf,
            )
        }
        item(key = "table") {
            DataTable(
                title = "Rate for each year",
                columns = listOf("Year") + EpfAccount.entries.map { it.label },
                rows = years.asReversed().map { year ->
                    DataRow(yearLabel(year.date.orEmpty()), EpfAccount.entries.map { rateOf(it.rate(year)) })
                },
            )
        }
    }
}
