package cv.toolkit.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.HeatReadings
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.heatBand
import cv.toolkit.data.readHeat
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"

private fun degrees(value: Double) = "${fixedNumber(value, 1)} °C"

private fun HeatReadings.average() = stations.sumOf { it.wbgt } / stations.size

@Composable
fun SgWbgtScreen(navController: NavController) {
    val title = stringResource(R.string.sg_wbgt_title)
    val loader = rememberLiveLoader { refresh -> readHeat(singaporeLive("weather?api=wbgt", API_KEY, refresh)) }
    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Meteorological Service Singapore, via data.gov.sg",
        actions = {
            loader.data?.takeIf { it.stations.isNotEmpty() }?.let { heat ->
                ShareReport(title, dateAndTime(heat.time)) {
                    heat.stations.map { "${it.town ?: it.name}: ${degrees(it.wbgt)} (${heatBand(it.wbgt).name})" }
                }
            }
        },
    ) { heat ->
        val hottest = heat.stations.firstOrNull()
        if (hottest == null) {
            item(key = "empty") { EmptyState(Icons.Filled.Thermostat, "No readings right now", message = "The stations report every 15 minutes.") }
            return@DataPage
        }
        item(key = "hero") {
            BandHero(
                label = "Hottest: ${hottest.town ?: hottest.name}",
                value = fixedNumber(hottest.wbgt, 1),
                unit = "°C WBGT",
                band = heatBand(hottest.wbgt),
                time = singaporeTime(heat.time),
            )
        }
        item(key = "figures") {
            val above = heat.stations.count { it.wbgt >= 31 }
            StatGrid(
                listOf(
                    Stat("Average of ${heat.stations.size} stations", degrees(heat.average()), note = "${heatBand(heat.average()).name} heat stress"),
                    Stat("Moderate or high", if (above == 0) "None" else "$above of ${heat.stations.size}", note = "Stations at 31 °C or more"),
                ),
            )
        }
        item(key = "stations") {
            StationList(
                "Stations, hottest first",
                heat.stations.map { station ->
                    // The place is what people know; the street the station stands on goes under it.
                    StationRow(
                        name = station.town ?: station.name,
                        value = degrees(station.wbgt),
                        detail = if (station.town == null) null else station.name,
                        band = heatBand(station.wbgt),
                    )
                },
            )
        }
        item(key = "note") {
            InfoNote(
                "WBGT combines temperature, humidity, wind and sunlight, so it says more about heat stress than the air temperature. " +
                    "Low is below 31 °C, moderate 31 to 33 °C, high 33 °C and above.",
            )
        }
    }
}
