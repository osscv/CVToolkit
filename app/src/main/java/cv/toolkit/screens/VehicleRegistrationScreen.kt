package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.google.gson.reflect.TypeToken
import cv.toolkit.R
import cv.toolkit.data.Dated
import cv.toolkit.data.OpenData
import cv.toolkit.data.malaysiaDataset
import cv.toolkit.data.monthLabel
import cv.toolkit.data.yearBefore
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.DataRow
import cv.toolkit.ui.components.DataTable
import cv.toolkit.ui.components.DonutChart
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.RankedBars
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.formatCompact
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.percentChange
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.components.signedPercent
import cv.toolkit.ui.theme.extendedColors

internal data class RegistrationRow(val date: String?, val fuel: String?, val type: String?, val registrations: Double?)

private const val ALL_TYPES = "all_types"
private const val ALL_FUELS = "all_fuels"

private val vehicleTypes = listOf(
    ALL_TYPES to "All vehicles",
    "car" to "Cars",
    "motorcycle" to "Motorcycles",
    "van" to "Vans",
    "lorry" to "Lorries",
    "bus" to "Buses",
    "other" to "Other vehicles",
)

private val vehicleFuels = listOf(
    ALL_FUELS to "All fuels",
    "petrol" to "Petrol",
    "electric" to "Electric",
    "hybrid" to "Hybrid",
    "greendiesel" to "Green diesel",
    "diesel" to "Diesel",
    "other" to "Other fuels",
)

// About six years of every type and fuel, some 36 rows a month.
private const val ROWS = 2600

/**
 * Monthly registrations of one type and fuel, oldest first. A combination nobody registered in a
 * month has no row, which means 0. The oldest month is left out: the row limit may have cut it.
 */
internal fun monthlyRegistrations(rows: List<RegistrationRow>, type: String, fuel: String): List<Dated> {
    val counts = rows.filter { it.type == type && it.fuel == fuel && it.registrations != null }
        .associate { it.date to (it.registrations ?: 0.0) }
    if (counts.isEmpty()) return emptyList()
    return rows.mapNotNull { it.date }.distinct().sorted().drop(1).map { Dated(it, counts[it] ?: 0.0) }
}

/** Registrations for each of [names], in that order so a fuel keeps its colour from month to month. */
private fun breakdown(rows: List<RegistrationRow>, names: List<Pair<String, String>>, key: (RegistrationRow) -> String?): List<ChartPoint> =
    names.drop(1).mapNotNull { (code, name) ->
        rows.find { key(it) == code }?.registrations?.takeIf { it > 0 }?.let { ChartPoint(name, it.toFloat()) }
    }

private fun count(value: Double): String = if (value >= 1e6) formatCompact(value) else formatNumber(value, 0)

@Composable
fun VehicleRegistrationScreen(navController: NavController) {
    val loader = rememberLoader { refresh ->
        OpenData.json<List<RegistrationRow>>(
            malaysiaDataset("registrations_type_fuel", ROWS),
            object : TypeToken<List<RegistrationRow>>() {}.type,
            refresh,
        )
    }
    var type by rememberSaveable { mutableStateOf(ALL_TYPES) }
    var fuel by rememberSaveable { mutableStateOf(ALL_FUELS) }
    val typeName = vehicleTypes.first { it.first == type }.second
    val fuelName = vehicleFuels.first { it.first == fuel }.second
    val months = remember(loader.data, type, fuel) { loader.data?.let { monthlyRegistrations(it, type, fuel) }.orEmpty() }

    DataPage(
        title = stringResource(R.string.vehicle_registration_title),
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Road Transport Department (JPJ) and Ministry of Transport, via data.gov.my",
        filters = {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectField(
                    label = "Vehicle",
                    options = vehicleTypes,
                    selected = vehicleTypes.first { it.first == type },
                    onSelect = { type = it.first },
                    modifier = Modifier.weight(1f),
                    optionLabel = { it.second },
                )
                SelectField(
                    label = "Fuel",
                    options = vehicleFuels,
                    selected = vehicleFuels.first { it.first == fuel },
                    onSelect = { fuel = it.first },
                    modifier = Modifier.weight(1f),
                    optionLabel = { it.second },
                )
            }
        },
    ) { rows ->
        val latest = months.lastOrNull()
        if (latest == null) {
            item(key = "empty") {
                EmptyState(Icons.Filled.DirectionsCar, "None registered", message = "No match for this vehicle and fuel. Try another pair.")
            }
            return@DataPage
        }
        val ofMonth = rows.filter { it.date == latest.date }
        item(key = "hero") {
            val before = months.yearBefore(latest)
            HeroStat(
                label = "Newly registered",
                value = formatNumber(latest.value, 0),
                period = monthLabel(latest.date),
                change = percentChange(before?.value, latest.value),
                changeNote = before?.let { "vs ${monthLabel(it.date)}" },
                history = months.takeLast(25).map { it.value.toFloat() },
            )
        }
        item(key = "tiles") {
            val year = months.takeLast(12)
            val total = year.sumOf { it.value }
            val totalBefore = months.dropLast(12).takeLast(12).takeIf { it.size == 12 }?.sumOf { it.value }
            val busiest = months.maxBy { it.value }
            StatGrid(
                listOfNotNull(
                    Stat(
                        "Last 12 months",
                        count(total),
                        change = percentChange(totalBefore, total),
                        note = "vs the 12 months before".takeIf { totalBefore != null },
                    ),
                    Stat("Monthly average", count(total / year.size), note = "Last 12 months"),
                    Stat("Busiest month", count(busiest.value), note = monthLabel(busiest.date)),
                    shareOfElectric(rows, type).takeIf { fuel == ALL_FUELS },
                ),
            )
        }
        item(key = "chart") {
            RangeChartCard(
                title = "Registrations by month",
                series = listOf(RangeSeries(typeName, extendedColors.chart[0], months)),
                ranges = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.ALL),
                valueFormat = { formatNumber(it, 0) },
            )
        }
        val types = breakdown(ofMonth.filter { it.fuel == fuel }, vehicleTypes) { it.type }
        if (type == ALL_TYPES && types.isNotEmpty()) {
            item(key = "types") {
                val title = if (fuel == ALL_FUELS) "By vehicle" else "$fuelName by vehicle"
                SectionCard(title = "$title, ${monthLabel(latest.date)}") {
                    RankedBars(types.sortedByDescending { it.value }) { formatNumber(it, 0) }
                }
            }
        }
        val fuels = breakdown(ofMonth.filter { it.type == type }, vehicleFuels) { it.fuel }
        if (fuel == ALL_FUELS && fuels.isNotEmpty()) {
            item(key = "fuels") {
                val title = if (type == ALL_TYPES) "By fuel" else "$typeName by fuel"
                SectionCard(title = "$title, ${monthLabel(latest.date)}") {
                    DonutChart(fuels, centerLabel = "in total") { formatNumber(it, 0) }
                }
            }
        }
        item(key = "table") {
            DataTable(
                title = "By month",
                columns = listOf("Month", "Registered", "In a year"),
                rows = months.asReversed().map { month ->
                    val change = percentChange(months.yearBefore(month)?.value, month.value)
                    DataRow(monthLabel(month.date), listOf(formatNumber(month.value, 0), change?.let(::signedPercent) ?: "–"))
                },
            )
        }
    }
}

/** How much of the latest month was electric, against the same month a year earlier. */
private fun shareOfElectric(rows: List<RegistrationRow>, type: String): Stat? {
    val all = monthlyRegistrations(rows, type, ALL_FUELS)
    val electric = monthlyRegistrations(rows, type, "electric").associate { it.date to it.value }
    val latest = all.lastOrNull() ?: return null
    fun share(month: Dated): Double? = electric[month.date]?.let { if (month.value > 0) it / month.value * 100 else null }
    val now = share(latest) ?: return null
    val before = all.yearBefore(latest)?.let { share(it) }
    return Stat(
        "Electric share",
        "${formatNumber(now, 1)}%",
        note = if (before == null) monthLabel(latest.date) else "${formatNumber(before, 1)}% a year earlier",
    )
}
