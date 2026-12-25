package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.BankNegaraHeaders
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.bankNegaraUrl
import cv.toolkit.data.dayLabel
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.loadOrNull
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.malaysiaNow
import cv.toolkit.data.monthLabel
import cv.toolkit.data.pointsText
import cv.toolkit.data.roundTo
import cv.toolkit.data.yearBefore
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.SimpleBarChart
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal data class BankRateRow(val bank: String?, val date: String?, val rate: String?, val value: Double?)

/** A Bank Negara decision on the overnight policy rate. */
internal data class PolicyDecision(
    val date: String?,
    @SerializedName("change_in_opr") val change: Double?,
    @SerializedName("new_opr_level") val level: Double?,
)

private data class PolicyReply(val data: List<PolicyDecision>?)

private class RateData(val decisions: List<PolicyDecision>, val banks: Map<String, List<Dated>>)

private enum class BankRate(val code: String, val label: String) {
    LENDING("alr", "Average lending rate"),
    BASE("br", "Base rate"),
    DEPOSIT("fdr_12mo", "12-month fixed deposit"),
    SAVINGS("sr", "Savings account"),
}

private val depositTerms = listOf(1, 3, 6, 9, 12)

/** Commercial bank rates by code, each oldest first. */
internal fun commercialRates(rows: List<BankRateRow>): Map<String, List<Dated>> =
    rows.filter { it.bank == "commercial" && it.rate != null && it.date != null && it.value != null }
        .sortedBy { it.date }
        .groupBy({ it.rate.orEmpty() }, { Dated(it.date.orEmpty(), it.value ?: 0.0) })

/** The decision that last moved the rate, given [decisions] oldest first. */
internal fun lastMove(decisions: List<PolicyDecision>): PolicyDecision? = decisions.lastOrNull { (it.change ?: 0.0) != 0.0 }

private fun percentRate(value: Double?): String = if (value == null) "–" else "${fixedNumber(value)}%"

private suspend fun loadRates(refresh: Boolean): RateData = coroutineScope {
    val year = malaysiaNow().take(4).toInt()
    val decisions = (year - 2..year).map {
        async {
            loadOrNull {
                OpenData.json<PolicyReply>(
                    bankNegaraUrl("opr/year/$it"), PolicyReply::class.java, refresh, headers = BankNegaraHeaders,
                ).data.orEmpty()
            }.orEmpty()
        }
    }
    val rows = OpenData.json<List<BankRateRow>>(
        malaysiaDataset("interestrates", limit = 6000, filter = "commercial@bank"),
        object : TypeToken<List<BankRateRow>>() {}.type,
        refresh,
    )
    RateData(
        decisions.awaitAll().flatten().filter { it.date != null && it.level != null }.sortedBy { it.date },
        commercialRates(rows),
    )
}

@Composable
fun InterestRateScreen(navController: NavController) {
    val loader = rememberLoader { refresh -> loadRates(refresh) }

    DataPage(
        title = stringResource(R.string.interest_rate_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Bank Negara Malaysia; commercial bank averages via data.gov.my",
    ) { data ->
        val month = data.banks.values.mapNotNull { it.lastOrNull()?.date }.maxOrNull().orEmpty()
        if (data.decisions.isNotEmpty()) item(key = "opr") { PolicyRateHero(data.decisions) }
        if (month.isNotEmpty()) {
            item(key = "heading") { SectionTitle("Commercial banks, ${monthLabel(month)}") }
        }
        item(key = "tiles") {
            val colors = extendedColors.chart
            StatGrid(BankRate.entries.mapIndexed { i, rate -> bankStat(rate.label, data.banks[rate.code].orEmpty(), colors[i]) })
        }
        item(key = "chart") {
            val colors = extendedColors.chart
            RangeChartCard(
                title = "Rates over time",
                series = BankRate.entries.mapIndexed { i, rate -> RangeSeries(rate.label, colors[i], data.banks[rate.code].orEmpty()) },
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.TEN_YEARS, HistoryRange.ALL),
                unit = "% a year",
                initial = HistoryRange.FIVE_YEARS,
                valueFormat = ::percentRate,
            )
        }
        val terms = depositTerms.mapNotNull { term ->
            val rate = data.banks["fdr_${term}mo"]?.lastOrNull()?.takeIf { it.date == month } ?: return@mapNotNull null
            ChartPoint("$term mo", rate.value.toFloat())
        }
        if (terms.size > 1) {
            item(key = "terms") {
                SectionCard(title = "Fixed deposit by term") {
                    SimpleBarChart(terms, yAxisLabel = "% a year, ${monthLabel(month)}", valueFormat = ::percentRate)
                }
            }
        }
        if (data.decisions.isNotEmpty()) {
            item(key = "decisions") {
                DataTable(
                    title = "Policy rate decisions",
                    columns = listOf("Date", "Rate", "Change"),
                    rows = data.decisions.asReversed().map {
                        DataRow(dayLabel(it.date.orEmpty()), listOf(percentRate(it.level), changeText(it.change ?: 0.0)))
                    },
                    initialRows = 4,
                )
            }
        }
        item(key = "table") {
            fun byMonth(rate: BankRate) = data.banks[rate.code].orEmpty().associate { it.date to it.value }
            val columns = listOf(BankRate.LENDING, BankRate.DEPOSIT, BankRate.SAVINGS).map(::byMonth)
            // Four columns of figures would not fit a narrow phone, so the base rate sits under the month.
            val base = byMonth(BankRate.BASE)
            DataTable(
                title = "Bank rates by month",
                columns = listOf("Month", "Lending", "12-mo FD", "Savings"),
                rows = columns.flatMap { it.keys }.distinct().sortedDescending().map { date ->
                    DataRow(
                        monthLabel(date),
                        columns.map { percentRate(it[date]) },
                        note = base[date]?.let { "Base ${percentRate(it)}" },
                    )
                },
            )
        }
    }
}

private fun changeText(change: Double): String = if (change == 0.0) "–" else (if (change > 0) "+" else "") + fixedNumber(change)

private fun bankStat(label: String, rates: List<Dated>, color: Color): Stat {
    val latest = rates.lastOrNull()
    val before = latest?.let { rates.yearBefore(it) }
    val change = if (latest == null || before == null) null else roundTo(latest.value - before.value, 2)
    return Stat(
        label = label,
        value = percentRate(latest?.value),
        note = change?.let { "in a year" },
        color = color,
        change = change,
        changeText = change?.let { pointsText(it) },
    )
}

@Composable
private fun PolicyRateHero(decisions: List<PolicyDecision>) {
    val latest = decisions.last()
    val change = latest.change ?: 0.0
    val move = lastMove(decisions)
    HeroStat(
        label = "Overnight policy rate (OPR)",
        value = percentRate(latest.level),
        period = dayLabel(latest.date.orEmpty()),
        change = change,
        changeText = pointsText(change),
        changeNote = when {
            change != 0.0 || move == null -> "at the latest meeting"
            else -> "since ${dayLabel(move.date.orEmpty())}"
        },
        history = decisions.map { (it.level ?: 0.0).toFloat() },
    )
}
