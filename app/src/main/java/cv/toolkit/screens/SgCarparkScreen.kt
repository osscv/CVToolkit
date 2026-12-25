package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CarPark
import cv.toolkit.data.LotType
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.loadOrNull
import cv.toolkit.data.malaysiaNow
import cv.toolkit.data.readCarParkAddresses
import cv.toolkit.data.readCarParks
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.DataPage
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.HeroStat
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.formatNumber
import cv.toolkit.ui.theme.NumberText

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"
private const val LOTS_URL = "https://api.data.gov.sg/v1/transport/carpark-availability"
private const val ADDRESSES_URL = "https://data.gov.sg/api/action/datastore_search" +
    "?resource_id=d_23f946fa557947f93a8043bbef41dd09&limit=5000&fields=car_park_no,address"
private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

private enum class LotOrder(val label: String) { MOST_FREE("Most free lots"), FULLEST("Fullest first"), ADDRESS("By address") }

private class NamedCarPark(val park: CarPark, val address: String?) {
    val name: String get() = address ?: "Car park ${park.number}"
}

private fun number(count: Int) = formatNumber(count.toDouble(), 0)

private fun percent(share: Float) = "${formatNumber(share * 100.0, 0)}%"

@Composable
fun SgCarparkScreen(navController: NavController) {
    val title = stringResource(R.string.sg_carpark_title)
    val loader = rememberLiveLoader { refresh ->
        readCarParks(singaporeLive(LOTS_URL, API_KEY, refresh), oldest = malaysiaNow(System.currentTimeMillis() - DAY_MILLIS))
    }
    // The live feed only knows car park numbers. Without the addresses the page still works.
    val addresses by produceState(emptyMap<String, String>()) {
        value = loadOrNull { readCarParkAddresses(singaporeLive(ADDRESSES_URL, key = null, refresh = false)) }.orEmpty()
    }
    var type by rememberSaveable { mutableStateOf(LotType.CAR) }
    var order by rememberSaveable { mutableStateOf(LotOrder.MOST_FREE) }
    val parks = remember(loader.data, addresses, type) {
        loader.data?.list.orEmpty().filter { it.type == type }.map { NamedCarPark(it, addresses[it.number]) }
    }
    val sorted = remember(parks, order) {
        when (order) {
            LotOrder.MOST_FREE -> parks.sortedByDescending { it.park.free }
            LotOrder.FULLEST -> parks.sortedByDescending { it.park.taken }
            LotOrder.ADDRESS -> parks.sortedBy { it.name }
        }
    }
    val free = parks.sumOf { it.park.free }
    val total = parks.sumOf { it.park.total }

    DataPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        source = "Housing & Development Board, via data.gov.sg",
        actions = {
            if (parks.isNotEmpty()) {
                ShareReport(title, dateAndTime(loader.data?.time)) {
                    listOf("${type.label}: ${number(free)} of ${number(total)} lots free in ${number(parks.size)} car parks")
                }
            }
        },
        filters = { ChipSelector(LotType.entries, type, { type = it }) { it.label } },
    ) { page ->
        if (parks.isEmpty()) {
            item(key = "empty") { EmptyState(Icons.Filled.LocalParking, "No car parks to show", message = "None has reported lots for ${type.label.lowercase()} today.") }
            return@DataPage
        }
        val taken = 1f - free / total.toFloat()
        item(key = "hero") {
            HeroStat("Free lots", number(free), period = singaporeTime(page.time)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProgressBar(taken)
                    Text("${percent(taken)} of ${number(total)} lots are taken", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item(key = "figures") {
            StatGrid(
                listOf(
                    Stat("Car parks", number(parks.size)),
                    Stat("Full right now", number(parks.count { it.park.free == 0 })),
                ),
            )
        }
        item(key = "parks") {
            LongList(
                title = "Car parks",
                items = sorted,
                hint = if (addresses.isEmpty()) "Search by car park number" else "Search by address or number",
                matches = { item, words -> item.name.contains(words, ignoreCase = true) || item.park.number.contains(words, ignoreCase = true) },
                controls = { ChipSelector(LotOrder.entries, order, { order = it }) { it.label } },
            ) { CarParkRow(it) }
        }
    }
}

@Composable
private fun CarParkRow(item: NamedCarPark) {
    val park = item.park
    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.width(12.dp))
            Text("${number(park.free)} of ${number(park.total)}", style = NumberText.Small, maxLines = 1)
        }
        ProgressBar(park.taken, color = park.band.concern.tone, thickness = 6.dp)
        Text(
            listOfNotNull(park.band.name, "${percent(park.taken)} taken", park.number.takeIf { item.address != null }, singaporeTime(park.updated)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
