package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.dayLabel
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.monthsBefore
import cv.toolkit.data.roundTo
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.RiseIs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.extendedColors

/** One week's prices in ringgit a litre. Subsidised prices are absent before each scheme began. */
internal data class FuelWeek(
    val date: String?,
    val ron95: Double?,
    val ron97: Double?,
    val diesel: Double?,
    @SerializedName("series_type") val seriesType: String?,
    @SerializedName("diesel_eastmsia") val dieselEast: Double? = null,
    @SerializedName("ron95_budi95") val budi95: Double? = null,
    @SerializedName("ron95_skps") val ron95Fleet: Double? = null,
    @SerializedName("diesel_budi") val budiDiesel: Double? = null,
    @SerializedName("diesel_skds") val dieselFleet: Double? = null,
)

private enum class Fuel(val label: String, val price: (FuelWeek) -> Double?) {
    RON95("RON95", FuelWeek::ron95),
    RON97("RON97", FuelWeek::ron97),
    DIESEL("Diesel", FuelWeek::diesel),
}

/** Prices only, oldest first. The dataset mixes them with rows that hold the weekly change. */
internal fun fuelPrices(rows: List<FuelWeek>): List<FuelWeek> =
    rows.filter { it.seriesType == "level" && it.date != null }.sortedBy { it.date }

internal fun priceSeries(weeks: List<FuelWeek>, price: (FuelWeek) -> Double?): List<Dated> =
    weeks.mapNotNull { week -> price(week)?.let { Dated(week.date.orEmpty(), it) } }

internal fun ringgit(value: Double?): String = if (value == null) "–" else "RM ${fixedNumber(value)}"

internal fun ringgitChange(change: Double): String = when {
    change > 0 -> "+RM ${fixedNumber(change)}"
    change < 0 -> "-RM ${fixedNumber(-change)}"
    else -> "No change"
}

private fun List<Dated>.lastChange(): Double? =
    if (size < 2) null else roundTo(last().value - this[size - 2].value, 2)

@Composable
fun FuelPriceScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        val rows: List<FuelWeek> = OpenData.json(
            malaysiaDataset("fuelprice", limit = 3000, filter = "level@series_type"),
            object : TypeToken<List<FuelWeek>>() {}.type,
            refresh,
        )
        fuelPrices(rows).ifEmpty { throw IllegalStateException("No fuel prices were published. Try again later.") }
    }
    var fuel by rememberSaveable { mutableStateOf(Fuel.RON95) }

    DataPage(
        title = stringResource(R.string.fuel_price_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Ministry of Finance, via data.gov.my",
        filters = { ChipSelector(Fuel.entries, fuel, { fuel = it }) { it.label } },
    ) { weeks ->
        val latest = weeks.last()
        item(key = "hero") { FuelHero(fuel, weeks) }
        item(key = "fuels") {
            val colors = extendedColors.chart
            val east = priceSeries(weeks, FuelWeek::dieselEast)
            StatGrid(
                Fuel.entries.mapIndexed { i, each ->
                    val prices = priceSeries(weeks, each.price)
                    fuelStat(each.label, prices, colors[i])
                } + fuelStat("Diesel, Sabah and Sarawak", east, null),
            )
        }
        val subsidised = listOf(
            "RON95 with BUDI95" to latest.budi95,
            "RON95 fleet card (SKPS)" to latest.ron95Fleet,
            "Diesel with BUDI Diesel" to latest.budiDiesel,
            "Diesel fleet card (SKDS)" to latest.dieselFleet,
        ).filter { it.second != null }
        if (subsidised.isNotEmpty()) {
            item(key = "subsidised") {
                SectionCard(title = "Subsidised prices") {
                    Column {
                        subsidised.forEachIndexed { i, (label, price) ->
                            if (i > 0) RowDivider()
                            InfoRow(label, ringgit(price))
                        }
                    }
                }
            }
        }
        item(key = "chart") {
            val colors = extendedColors.chart
            RangeChartCard(
                title = "Price history",
                series = Fuel.entries.mapIndexed { i, each -> RangeSeries(each.label, colors[i], priceSeries(weeks, each.price)) },
                ranges = listOf(HistoryRange.THREE_MONTHS, HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.ALL),
                unit = "RM per litre",
                dateLabel = ::dayLabel,
                valueFormat = ::ringgit,
            )
        }
        item(key = "table") {
            DataTable(
                title = "Weekly prices, RM",
                columns = listOf("From") + Fuel.entries.map { it.label },
                rows = weeks.asReversed().map { week ->
                    DataRow(dayLabel(week.date.orEmpty()), Fuel.entries.map { each -> each.price(week)?.let { fixedNumber(it) } ?: "–" })
                },
            )
        }
    }
}

private fun fuelStat(label: String, prices: List<Dated>, color: Color?): Stat {
    val change = prices.lastChange()
    return Stat(
        label = label,
        value = ringgit(prices.lastOrNull()?.value),
        color = color,
        change = change,
        changeText = change?.let(::ringgitChange),
        rise = RiseIs.BAD,
    )
}

@Composable
private fun FuelHero(fuel: Fuel, weeks: List<FuelWeek>) {
    val prices = priceSeries(weeks, fuel.price)
    val latest = prices.lastOrNull() ?: return
    val change = prices.lastChange()
    val yearStart = monthsBefore(latest.date, 12)
    val year = prices.filter { it.date >= yearStart }
    HeroStat(
        label = "${fuel.label}, per litre",
        value = ringgit(latest.value),
        period = "From ${dayLabel(latest.date)}",
        change = change,
        changeText = change?.let(::ringgitChange),
        changeNote = if (prices.size > 1) "since ${dayLabel(prices[prices.size - 2].date)}" else null,
        rise = RiseIs.BAD,
        history = year.map { it.value.toFloat() },
        extra = if (year.size < 3) null else {
            {
                MetricRow(
                    listOf(
                        "Year ago" to ringgit(year.first().value),
                        "Year low" to ringgit(year.minOf { it.value }),
                        "Year high" to ringgit(year.maxOf { it.value }),
                    ),
                )
            }
        },
    )
}
