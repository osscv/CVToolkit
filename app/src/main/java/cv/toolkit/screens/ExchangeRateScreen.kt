package cv.toolkit.screens

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import cv.toolkit.data.monthsBefore
import cv.toolkit.data.roundTo
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

private data class ForeignCurrency(val code: String, val name: String)

private val currencies = listOf(
    ForeignCurrency("USD", "US dollar"),
    ForeignCurrency("SGD", "Singapore dollar"),
    ForeignCurrency("GBP", "British pound"),
    ForeignCurrency("EUR", "Euro"),
    ForeignCurrency("JPY", "Japanese yen"),
    ForeignCurrency("AUD", "Australian dollar"),
    ForeignCurrency("CNY", "Chinese yuan"),
    ForeignCurrency("THB", "Thai baht"),
    ForeignCurrency("IDR", "Indonesian rupiah"),
    ForeignCurrency("KRW", "South Korean won"),
    ForeignCurrency("HKD", "Hong Kong dollar"),
    ForeignCurrency("TWD", "Taiwan dollar"),
    ForeignCurrency("INR", "Indian rupee"),
    ForeignCurrency("SAR", "Saudi riyal"),
    ForeignCurrency("CHF", "Swiss franc"),
    ForeignCurrency("AED", "UAE dirham"),
    ForeignCurrency("BND", "Brunei dollar"),
    ForeignCurrency("CAD", "Canadian dollar"),
    ForeignCurrency("EGP", "Egyptian pound"),
    ForeignCurrency("KHR", "Cambodian riel"),
    ForeignCurrency("MMK", "Myanmar kyat"),
    ForeignCurrency("NPR", "Nepalese rupee"),
    ForeignCurrency("NZD", "New Zealand dollar"),
    ForeignCurrency("PHP", "Philippine peso"),
    ForeignCurrency("PKR", "Pakistani rupee"),
    ForeignCurrency("VND", "Vietnamese dong"),
    ForeignCurrency("SDR", "IMF special drawing right"),
)

internal data class BankNegaraRate(
    val date: String?,
    @SerializedName("buying_rate") val buying: Double?,
    @SerializedName("selling_rate") val selling: Double?,
    @SerializedName("middle_rate") val middle: Double?,
)

/** Ringgit for [unit] of a currency. The unit is 100 where one of it is worth very little. */
private data class DailyRates(@SerializedName("currency_code") val code: String?, val unit: Int?, val rate: List<BankNegaraRate>?)

private data class BoardRate(@SerializedName("currency_code") val code: String?, val unit: Int?, val rate: BankNegaraRate?)

private data class BankNegaraReply<T>(val data: T?)

private class ExchangeData(
    /** How much of the currency [days] and [months] are priced in. */
    val unit: Int,
    val days: List<BankNegaraRate>,
    /** Null when they did not load; empty when they are too coarse to use. */
    val months: List<Dated>?,
    val board: List<BoardRate>,
)

/**
 * Monthly averages of one currency, oldest first, in ringgit for [unit] of it. The dataset keeps
 * four decimals of the price of a single unit, so for the rupiah or dong it only ever says 0.0002.
 * Such a series would show moves that never happened, and comes back empty.
 */
internal fun monthlyAverages(rows: List<Map<String, Any?>>, code: String, unit: Int): List<Dated> {
    val column = if (code == "SDR") "xdr" else code.lowercase()
    val single = rows.mapNotNull { row ->
        val date = row["date"] as? String ?: return@mapNotNull null
        (row[column] as? Number)?.let { Dated(date, it.toDouble()) }
    }.sortedBy { it.date }
    val latest = single.lastOrNull() ?: return emptyList()
    return if (latest.value < 0.01) emptyList() else single.map { Dated(it.date, it.value * unit) }
}

/** 1 for a price above one ringgit, else 100 or 10,000: "10,000 IDR = 2.26" says more than "100 IDR = 0.0226". */
internal fun readableScale(price: Double): Int {
    var scale = 1
    while (price > 0 && price * scale < 1 && scale < 1_000_000) scale *= 100
    return scale
}

/** 4.1565, but 12.24 and 113.16: more decimals than that are noise. */
internal fun exchangeRateText(value: Double?): String =
    if (value == null) "–" else fixedNumber(value, if (value >= 10) 2 else 4)

private fun BankNegaraRate.times(scale: Int) =
    BankNegaraRate(date, buying?.times(scale), selling?.times(scale), middle?.times(scale))

private fun percentText(change: Double): String = when {
    change > 0 -> "+${fixedNumber(change)}%"
    change < 0 -> "${fixedNumber(change)}%"
    else -> "No change"
}

private suspend fun loadDaily(code: String, date: String, refresh: Boolean): DailyRates? = loadOrNull {
    val (year, month) = date.split('-')
    OpenData.json<BankNegaraReply<DailyRates>>(
        bankNegaraUrl("exchange-rate/$code/year/$year/month/${month.toInt()}?session=1700&quote=rm"),
        object : TypeToken<BankNegaraReply<DailyRates>>() {}.type,
        refresh,
        headers = BankNegaraHeaders,
    ).data ?: throw IllegalStateException()
}

private suspend fun loadExchangeData(code: String, refresh: Boolean): ExchangeData = coroutineScope {
    val today = malaysiaNow().take(10)
    val board = async {
        loadOrNull {
            OpenData.json<BankNegaraReply<List<BoardRate>>>(
                bankNegaraUrl("exchange-rate?session=1700&quote=rm"),
                object : TypeToken<BankNegaraReply<List<BoardRate>>>() {}.type,
                refresh,
                headers = BankNegaraHeaders,
            ).data.orEmpty()
        }.orEmpty()
    }
    val daily = listOf(monthsBefore(today, 1), today).map { async { loadDaily(code, it, refresh) } }.awaitAll().filterNotNull()
    val days = daily.flatMap { it.rate.orEmpty() }.filter { it.date != null && it.middle != null }.sortedBy { it.date }

    suspend fun averages(): List<Map<String, Any?>> = OpenData.json(
        malaysiaDataset("exchangerates", limit = 1000, filter = "avg@indicator"),
        object : TypeToken<List<Map<String, Any?>>>() {}.type,
        refresh,
    )
    // Either source alone still makes a useful page.
    val rows = if (days.isEmpty()) averages() else loadOrNull { averages() }
    val unit = daily.firstOrNull()?.unit ?: 1
    val months = rows?.let { monthlyAverages(it, code, unit) }
    val scale = readableScale(days.lastOrNull()?.middle ?: months?.lastOrNull()?.value ?: 1.0)
    ExchangeData(
        unit * scale,
        days.map { it.times(scale) },
        months?.map { Dated(it.date, it.value * scale) },
        board.await(),
    )
}

@Composable
fun ExchangeRateScreen(navController: NavController) {
    var code by rememberSaveable { mutableStateOf(currencies.first().code) }
    val currency = currencies.first { it.code == code }
    val loader = rememberLoader(code) { refresh -> loadExchangeData(code, refresh) }

    DataPage(
        title = stringResource(R.string.exchange_rate_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Bank Negara Malaysia (5 pm rates); monthly averages via data.gov.my",
        filters = {
            SelectField(
                label = "Currency",
                options = currencies,
                selected = currency,
                onSelect = { code = it.code },
                optionSupporting = { it.code },
                optionLabel = { it.name },
            )
        },
    ) { data ->
        val amount = "${formatNumber(data.unit.toDouble())} $code"
        val months = data.months.orEmpty()
        item(key = "hero") { RateHero(amount, data) }
        if (data.days.size > 1) {
            item(key = "daily") {
                SectionCard(title = "Last two months") {
                    val points = data.days.map { ChartPoint(dayLabel(it.date.orEmpty()), (it.middle ?: 0.0).toFloat()) }
                    SimpleLineChart(
                        listOf(ChartLine(code, points, extendedColors.chart[0])),
                        yAxisLabel = "MYR for $amount, daily",
                        valueFormat = ::exchangeRateText,
                    )
                }
            }
        }
        if (months.isNotEmpty()) {
            item(key = "monthly") {
                RangeChartCard(
                    title = "Monthly average",
                    series = listOf(RangeSeries(code, extendedColors.chart[0], months)),
                    ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.TEN_YEARS, HistoryRange.ALL),
                    unit = "MYR for $amount",
                    initial = HistoryRange.FIVE_YEARS,
                    valueFormat = ::exchangeRateText,
                )
            }
        } else {
            item(key = "coarse") {
                SectionCard(title = "Monthly average") {
                    Text(
                        if (data.months == null) {
                            "The monthly history didn't load. Pull down to try again."
                        } else {
                            "No monthly history for $code. The published averages have too few decimals to show how it moved."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val boardDate = data.board.mapNotNull { it.rate?.date }.maxOrNull()
        if (boardDate != null) {
            item(key = "board") {
                DataTable(
                    title = "All currencies, ${dayLabel(boardDate)}",
                    columns = listOf("MYR for", "Buying", "Selling", "Middle"),
                    rows = data.board.map { each ->
                        DataRow(
                            "${each.unit ?: 1} ${each.code.orEmpty()}",
                            listOf(exchangeRateText(each.rate?.buying), exchangeRateText(each.rate?.selling), exchangeRateText(each.rate?.middle)),
                        )
                    },
                )
            }
        }
        if (months.isNotEmpty()) {
            item(key = "history") {
                DataTable(
                    title = "Monthly history",
                    columns = listOf("Month", "MYR for $amount", "Change"),
                    rows = months.indices.reversed().map { i ->
                        val change = percentChange(months.getOrNull(i - 1)?.value, months[i].value)
                        DataRow(
                            monthLabel(months[i].date),
                            listOf(exchangeRateText(months[i].value), change?.let { percentText(roundTo(it, 2)) } ?: "–"),
                        )
                    },
                )
            }
        }
    }
}

/** The latest daily rate, or the latest monthly average when Bank Negara's service is out of reach. */
@Composable
private fun RateHero(amount: String, data: ExchangeData) {
    val daily = data.days.isNotEmpty()
    val series = if (daily) data.days.map { Dated(it.date.orEmpty(), it.middle ?: 0.0) } else data.months.orEmpty()
    val latest = series.lastOrNull() ?: return
    val before = series.getOrNull(series.size - 2)
    val change = percentChange(before?.value, latest.value)?.let { roundTo(it, 2) }
    val today = data.days.lastOrNull()
    HeroStat(
        label = "$amount in ringgit",
        value = exchangeRateText(latest.value),
        unit = "MYR",
        period = if (daily) dayLabel(latest.date) else "${monthLabel(latest.date)} average",
        change = change,
        changeText = change?.let(::percentText),
        changeNote = before?.let { "since " + if (daily) dayLabel(it.date) else monthLabel(it.date) },
        history = series.takeLast(60).map { it.value.toFloat() },
        extra = if (today?.buying == null || today.selling == null) null else {
            { MetricRow(listOf("Buying" to exchangeRateText(today.buying), "Selling" to exchangeRateText(today.selling))) }
        },
    )
}
