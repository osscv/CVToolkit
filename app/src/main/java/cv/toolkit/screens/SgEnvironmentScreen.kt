package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.StationReadings
import cv.toolkit.data.StationValue
import cv.toolkit.data.compassPoint
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.knotsToKmh
import cv.toolkit.data.loadParts
import cv.toolkit.data.readStations
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.rememberLoader

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"

private enum class Reading(val label: String, val heading: String) {
    TEMPERATURE("Temperature", "Warmest first"),
    RAIN("Rain", "Wettest first, last 5 minutes"),
    HUMIDITY("Humidity", "Most humid first"),
    WIND("Wind", "Windiest first"),
}

private class Surroundings(
    val temperature: StationReadings?,
    val rain: StationReadings?,
    val humidity: StationReadings?,
    val wind: StationReadings?,
    windDirection: StationReadings?,
) {
    private val directions = windDirection?.stations.orEmpty().associate { it.id to it.value }

    val time: String? = listOfNotNull(temperature, rain, humidity, wind).firstNotNullOfOrNull { it.time }

    fun of(reading: Reading): List<StationValue> = when (reading) {
        Reading.TEMPERATURE -> temperature
        Reading.RAIN -> rain
        Reading.HUMIDITY -> humidity
        Reading.WIND -> wind
    }?.stations.orEmpty().sortedByDescending { it.value }

    /** Wind blows from a direction, so 45° reads "from NE". */
    fun windDetail(station: StationValue): String {
        val from = directions[station.id]?.let { " from ${compassPoint(it)} (${formatNumber(it, 0)}°)" }.orEmpty()
        return "${fixedNumber(station.value, 1)} knots$from"
    }
}

private fun valueText(reading: Reading, value: Double): String = when (reading) {
    Reading.TEMPERATURE -> "${fixedNumber(value, 1)} °C"
    Reading.RAIN -> "${fixedNumber(value, 1)} mm"
    Reading.HUMIDITY -> "${fixedNumber(value, 0)}%"
    Reading.WIND -> "${fixedNumber(knotsToKmh(value), 0)} km/h"
}

private fun rainText(rain: List<StationValue>): String {
    val wet = rain.count { it.value > 0 }
    return when {
        rain.isEmpty() -> "No rain readings right now"
        wet == 0 -> "No rain at any of ${rain.size} stations in the last 5 minutes"
        else -> "Rain at $wet of ${rain.size} stations in the last 5 minutes"
    }
}

@Composable
fun SgEnvironmentScreen(navController: NavController) {
    val title = stringResource(R.string.sg_environment_title)
    val loader = rememberLoader { refresh ->
        val parts = loadParts(
            { readStations(singaporeLive("air-temperature", API_KEY, refresh)) },
            { readStations(singaporeLive("rainfall", API_KEY, refresh)) },
            { readStations(singaporeLive("relative-humidity", API_KEY, refresh)) },
            { readStations(singaporeLive("wind-speed", API_KEY, refresh)) },
            { readStations(singaporeLive("wind-direction", API_KEY, refresh)) },
        )
        Surroundings(parts[0], parts[1], parts[2], parts[3], parts[4])
    }
    var reading by rememberSaveable { mutableStateOf(Reading.TEMPERATURE) }
    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Meteorological Service Singapore, via data.gov.sg",
        actions = { loader.data?.let { page -> ShareReport(title, dateAndTime(page.time)) { page.report() } } },
    ) { page ->
        if (Reading.entries.all { page.of(it).isEmpty() }) {
            item(key = "empty") { EmptyState(Icons.Filled.CloudOff, "No readings right now", message = "The stations report every few minutes.") }
            return@DataPage
        }
        item(key = "hero") {
            HeroStat(
                "Average temperature",
                page.temperature?.average?.let { fixedNumber(it, 1) } ?: "–",
                unit = "°C",
                period = singaporeTime(page.time),
            ) { Text(rainText(page.of(Reading.RAIN)), style = MaterialTheme.typography.bodyMedium) }
        }
        item(key = "figures") { StatGrid(page.figures()) }
        item(key = "stations") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChipSelector(Reading.entries, reading, { reading = it }) { it.label }
                StationList(
                    reading.heading,
                    page.of(reading).map { StationRow(it.name, valueText(reading, it.value), if (reading == Reading.WIND) page.windDetail(it) else null) },
                )
            }
        }
    }
}

private fun Surroundings.figures(): List<Stat> {
    val warm = of(Reading.TEMPERATURE)
    val wet = of(Reading.RAIN).firstOrNull { it.value > 0 }
    val windiest = of(Reading.WIND).firstOrNull()
    return listOf(
        Stat("Warmest", warm.firstOrNull()?.let { valueText(Reading.TEMPERATURE, it.value) } ?: "–", note = warm.firstOrNull()?.name),
        Stat("Coolest", warm.lastOrNull()?.let { valueText(Reading.TEMPERATURE, it.value) } ?: "–", note = warm.lastOrNull()?.name),
        Stat("Heaviest rain", wet?.let { valueText(Reading.RAIN, it.value) } ?: if (rain == null) "–" else "None", note = wet?.name),
        Stat("Average humidity", humidity?.average?.let { valueText(Reading.HUMIDITY, it) } ?: "–"),
        Stat("Average wind", wind?.average?.let { valueText(Reading.WIND, it) } ?: "–"),
        Stat("Strongest wind", windiest?.let { valueText(Reading.WIND, it.value) } ?: "–", note = windiest?.name),
    )
}

private fun Surroundings.report(): List<String> = buildList {
    temperature?.average?.let { add("Average temperature: ${valueText(Reading.TEMPERATURE, it)}") }
    add(rainText(of(Reading.RAIN)))
    figures().filter { it.value != "–" }.forEach { add("${it.label}: ${it.value}${it.note?.let { place -> " ($place)" }.orEmpty()}") }
}
