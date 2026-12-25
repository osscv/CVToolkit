package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.Strike
import cv.toolkit.data.Strikes
import cv.toolkit.data.dateAndTime
import cv.toolkit.data.fixedNumber
import cv.toolkit.data.placeFromCentre
import cv.toolkit.data.readStrikes
import cv.toolkit.data.singaporeLive
import cv.toolkit.data.singaporeTime
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors

private const val API_KEY = "v2:3628e11212324251b93eccb69f46844aa70b7877ab736bf17f2f75deb7c19c0b:bmc3TaMdW9V-4pdcz5quf7qP-4VCHR2B"

private val Strike.kindName get() = if (toGround) "Cloud to ground" else "Cloud to cloud"

/** "14:46:38", or null when the strike came without a time. */
private val Strike.clock get() = time.takeIf { it.length >= 19 }?.substring(11, 19)

private val Strike.position get() = "${fixedNumber(place.latitude, 4)}, ${fixedNumber(place.longitude, 4)}"

@Composable
fun SgLightningScreen(navController: NavController) {
    val title = stringResource(R.string.sg_lightning_title)
    val loader = rememberLiveLoader { refresh -> readStrikes(singaporeLive("weather?api=lightning", API_KEY, refresh)) }
    val map = remember { SgMapState() }
    var listed by remember { mutableStateOf(false) }
    val strikes = loader.data?.list.orEmpty()
    LaunchedEffect(strikes) {
        map.setPoints(
            strikes.map { MapPoint(it.place.latitude, it.place.longitude, if (it.toGround) 0 else 1, listOfNotNull(it.kindName, it.clock).joinToString("\n")) },
            radius = 7.0,
        )
    }
    // Moves the map only when lightning starts, not under the user's fingers at every update.
    LaunchedEffect(strikes.isEmpty()) { map.showAll() }

    LiveMapPage(
        title = title,
        onBack = { navController.popBackStack() },
        loader = loader,
        map = map,
        colors = listOf(extendedColors.danger, extendedColors.warning),
        source = "Meteorological Service Singapore, via data.gov.sg",
        share = { page ->
            ShareReport(title, dateAndTime(page.time)) {
                listOf(headline(page)) + page.list.map { listOfNotNull(it.clock, it.kindName, placeFromCentre(it.place), it.position).joinToString(" · ") }
            }
        },
    ) { page ->
        Column {
            CardHeading(if (page.list.isEmpty()) "Now" else "Lightning strikes", singaporeTime(page.time))
            if (page.list.isEmpty()) {
                Text(headline(page), style = MaterialTheme.typography.titleMedium)
            } else {
                Text("${page.list.size}", style = NumberText.Hero)
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge("${page.toGround} to ground", extendedColors.danger)
                    StatusBadge("${page.list.size - page.toGround} in the clouds", extendedColors.warning)
                }
            }
        }
        if (page.list.isNotEmpty()) {
            ActionButton("List strikes", { listed = true }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
    }

    if (listed) {
        StrikeSheet(strikes, onDismiss = { listed = false }) { strike ->
            listed = false
            map.open(strike.place.latitude, strike.place.longitude)
        }
    }
}

private fun headline(page: Strikes): String = when (page.list.size) {
    0 -> "No lightning around Singapore"
    1 -> "1 lightning strike, ${if (page.toGround == 1) "to the ground" else "in the clouds"}"
    else -> "${page.list.size} lightning strikes, ${page.toGround} of them to the ground"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StrikeSheet(strikes: List<Strike>, onDismiss: () -> Unit, onOpen: (Strike) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Strikes, latest first", Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp)) {
            itemsIndexed(strikes) { i, strike ->
                if (i > 0) RowDivider(Modifier.padding(horizontal = 14.dp))
                ListRow(
                    title = strike.kindName,
                    onClick = { onOpen(strike) },
                    subtitle = "${placeFromCentre(strike.place)}\n${strike.position}",
                    trailing = { strike.clock?.let { Text(it, style = NumberText.Small) } },
                )
            }
        }
    }
}
