package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.SgRegion
import cv.toolkit.data.Taxis
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.readTaxis
import cv.toolkit.data.regionOf
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.theme.NumberText

private const val TAXI_URL = "https://api.data.gov.sg/v1/transport/taxi-availability"

private fun number(count: Int) = formatNumber(count.toDouble(), 0)

/** Taxis with their counts by region, most taxis first. */
private class TaxiPage(val taxis: Taxis) {
    val regions: List<Pair<SgRegion, Int>> = taxis.byRegion().toList().sortedByDescending { it.second }

    fun count(region: SgRegion?): Int = if (region == null) taxis.count else regions.find { it.first == region }?.second ?: 0

    fun verdict(): String? {
        val (most, highest) = regions.firstOrNull() ?: return null
        val (fewest, lowest) = regions.last()
        return "Most in the ${most.place} (${number(highest)}), fewest in the ${fewest.place} (${number(lowest)})."
    }
}

@Composable
fun SgTaxiScreen(navController: NavController) {
    val title = stringResource(R.string.sg_taxi_title)
    val loader = rememberLiveLoader { refresh -> TaxiPage(readTaxis(singaporeLive(TAXI_URL, key = null, refresh = refresh))) }
    val map = remember { SgMapState() }
    var region by rememberSaveable { mutableStateOf<SgRegion?>(null) }
    val page = loader.data
    LaunchedEffect(page, region) {
        val places = page?.taxis?.places.orEmpty().filter { region == null || regionOf(it.latitude, it.longitude) == region }
        map.setPoints(places.map { MapPoint(it.latitude, it.longitude) }, radius = 3.0)
    }
    LaunchedEffect(region) { region.let { if (it == null) map.showAll() else map.showRegion(it) } }

    LiveMapPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        map = map,
        colors = listOf(MaterialTheme.colorScheme.primary),
        source = "Land Transport Authority, via data.gov.sg",
        share = { shown ->
            ShareReport(title, dateAndTime(shown.taxis.time)) {
                listOf("Taxis for hire: ${number(shown.taxis.count)}") + shown.regions.map { (area, count) -> "${area.label}: ${number(count)}" }
            }
        },
        filters = { shown ->
            ChipSelector(
                options = listOf<SgRegion?>(null) + SgRegion.entries,
                selected = region,
                onSelect = { region = it },
                modifier = Modifier.padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                label = { "${it?.label ?: "All"} ${number(shown.count(it))}" },
            )
        },
    ) { shown ->
        Column {
            CardHeading(region?.let { "Taxis for hire in the ${it.place}" } ?: "Taxis for hire", singaporeTime(shown.taxis.time))
            Text(number(shown.count(region)), style = NumberText.Hero)
            shown.verdict()?.takeIf { region == null }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
