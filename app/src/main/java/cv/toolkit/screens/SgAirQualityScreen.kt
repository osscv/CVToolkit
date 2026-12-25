package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.AirReadings
import cv.toolkit.data.HourValue
import cv.toolkit.data.SgRegion
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.loadParts
import cv.toolkit.data.pm25Band
import cv.toolkit.data.psiBand
import cv.toolkit.data.readAir
import cv.toolkit.data.readUv
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.data.uvBand
import cv.toolkit.ui.components.ChartLine
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.InfoRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.SimpleLineChart
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.components.rememberLoader
import cv.toolkit.ui.theme.NumberText

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"
private const val PSI = "psi_twenty_four_hourly"
private const val PM25 = "pm25_one_hourly"
private const val PER_CUBIC_METRE = "µg/m³"

private class Pollutant(val reading: String, val name: String, val unit: String = PER_CUBIC_METRE)

private val Pollutants = listOf(
    Pollutant("pm25_twenty_four_hourly", "PM2.5, 24-hour"),
    Pollutant("pm10_twenty_four_hourly", "PM10, 24-hour"),
    Pollutant("so2_twenty_four_hourly", "Sulphur dioxide, 24-hour"),
    Pollutant("o3_eight_hour_max", "Ozone, 8-hour highest"),
    Pollutant("no2_one_hour_max", "Nitrogen dioxide, 1-hour highest"),
    Pollutant("co_eight_hour_max", "Carbon monoxide, 8-hour highest", "mg/m³"),
)

private class AirPage(val air: AirReadings?, val hourly: AirReadings?, val uv: List<HourValue>)

private fun whole(value: Double) = formatNumber(value, 0)

/** "33–47", or a single figure where all regions agree. */
private fun rangeText(values: Collection<Double>): String {
    val low = values.minOrNull() ?: return "–"
    val high = values.max()
    return if (low == high) whole(low) else "${whole(low)}–${whole(high)}"
}

@Composable
fun SgAirQualityScreen(navController: NavController) {
    val title = stringResource(R.string.sg_air_quality_title)
    val loader = rememberLoader { refresh ->
        val (air, hourly, uv) = loadParts(
            { singaporeLive("psi", API_KEY, refresh) },
            { singaporeLive("pm25", API_KEY, refresh) },
            { singaporeLive("uv", API_KEY, refresh) },
        )
        AirPage(air?.let(::readAir), hourly?.let(::readAir), uv?.let(::readUv).orEmpty())
    }
    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "National Environment Agency, via data.gov.sg",
        actions = { loader.data?.let { page -> ShareReport(title, dateAndTime((page.air ?: page.hourly)?.time)) { page.report() } } },
    ) { page ->
        val psi = page.air?.of(PSI).orEmpty()
        val hourly = page.hourly?.of(PM25).orEmpty()
        if (psi.isEmpty() && hourly.isEmpty() && page.uv.isEmpty()) {
            item(key = "empty") { EmptyState(Icons.Filled.CloudOff, "No readings right now", message = "The agency publishes new ones every hour.") }
            return@DataPage
        }
        if (psi.isNotEmpty()) {
            item(key = "psi") {
                BandHero("PSI across Singapore, 24-hour", rangeText(psi.values), psiBand(psi.values.max()), time = singaporeTime(page.air?.time))
            }
            item(key = "psi-regions") { RegionTiles(psi, ::psiBand, ::whole) }
        }
        if (hourly.isNotEmpty()) {
            item(key = "pm25") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle("PM2.5 in the last hour, $PER_CUBIC_METRE")
                    RegionTiles(hourly, ::pm25Band, ::whole)
                }
            }
        }
        if (page.uv.isNotEmpty()) item(key = "uv") { UvCard(page.uv) }
        val air = page.air
        if (air != null && Pollutants.any { air.of(it.reading).isNotEmpty() }) item(key = "pollutants") { PollutantList(air) }
    }
}

private fun AirPage.report(): List<String> = buildList {
    val psi = air?.of(PSI).orEmpty()
    if (psi.isNotEmpty()) {
        add("PSI, 24-hour: ${rangeText(psi.values)} (${psiBand(psi.values.max()).name})")
        psi.forEach { (region, value) -> add("${region.label}: ${whole(value)}") }
    }
    val pm25 = hourly?.of(PM25).orEmpty()
    if (pm25.isNotEmpty()) add("PM2.5, 1-hour: ${rangeText(pm25.values)} $PER_CUBIC_METRE (${pm25Band(pm25.values.max()).name})")
    uv.lastOrNull()?.let { add("UV index: ${whole(it.value)} (${uvBand(it.value).name})") }
}

@Composable
private fun UvCard(hours: List<HourValue>) {
    val now = hours.last()
    val band = uvBand(now.value)
    SectionCard(title = "UV index") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(whole(now.value), style = NumberText.Large)
            Spacer(Modifier.width(12.dp))
            StatusBadge(band.name, band.concern.tone)
            Spacer(Modifier.weight(1f))
            singaporeTime(now.time)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(band.advice, style = MaterialTheme.typography.bodyMedium)
        if (hours.size > 1) {
            SimpleLineChart(
                listOf(ChartLine("UV index", hours.map { ChartPoint(it.time.substring(11, 16), it.value.toFloat()) }, MaterialTheme.colorScheme.primary)),
                valueFormat = ::whole,
            )
        }
    }
}

@Composable
private fun PollutantList(air: AirReadings) {
    var region by rememberSaveable { mutableStateOf<SgRegion?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle("Pollutants")
        ChipSelector(listOf<SgRegion?>(null) + SgRegion.entries, region, { region = it }) { it?.label ?: "All regions" }
        SectionCard {
            Column {
                Pollutants.filter { air.of(it.reading).isNotEmpty() }.forEachIndexed { i, pollutant ->
                    if (i > 0) RowDivider()
                    val values = air.of(pollutant.reading)
                    val shown = region?.let { listOfNotNull(values[it]) } ?: values.values
                    InfoRow(pollutant.name, if (shown.isEmpty()) "–" else "${rangeText(shown)} ${pollutant.unit}", Modifier.padding(vertical = 4.dp))
                }
            }
        }
    }
}
