package cv.toolkit.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.device.ANDROID_ID_LABEL
import cv.toolkit.device.FactGroup
import cv.toolkit.device.deviceName
import cv.toolkit.device.readDeviceFacts
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.components.TintedIcon
import cv.toolkit.ui.theme.findActivity

@Composable
fun DeviceInfoScreen(navController: NavController) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { context.findActivity()?.let(AdMobManager::trackDeviceInfoUsage) }
    var reads by remember { mutableIntStateOf(0) }
    val groups by rememberReading(reads) { readDeviceFacts(it) }
    var query by rememberSaveable { mutableStateOf("") }

    ListPage(
        title = stringResource(R.string.device_info_title),
        onBack = { navController.popBackStack() },
        actions = {
            IconButton(onClick = { reads++ }) { Icon(Icons.Filled.Refresh, "Refresh") }
            ShareResultAction(groups != null) { factsReport(deviceName(), groups.orEmpty().map(FactGroup::withoutAndroidId)) }
        },
    ) {
        val all = groups
        if (all == null) {
            item(key = "loading") { LoadingState(message = "Reading device details") }
            return@ListPage
        }
        fun fact(group: String, label: String) = all.first { it.title == group }.facts.first { it.first == label }.second ?: "–"
        val shown = all.matching(query.trim())
        if (query.isBlank()) {
            section("device") { DeviceCard(deviceName(), fact("Device", "Type")) }
            section("figures") {
                StatGrid(
                    listOf(
                        Stat("Android", fact("System", "Android version"), note = "API ${fact("System", "API level")}"),
                        Stat("Battery", fact("Battery", "Level"), note = fact("Battery", "Status")),
                        Stat("RAM", fact("Memory", "Total RAM"), note = "${fact("Memory", "Available RAM")} available"),
                        Stat("Storage", fact("Memory", "Total storage"), note = "${fact("Memory", "Free storage")} free"),
                    ),
                )
            }
        }
        section("search") { SearchField(query, { query = it }, "Search details", Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.surface) }
        if (shown.isEmpty()) {
            section("nothing") { EmptyState(Icons.Filled.SearchOff, "Nothing found", Modifier.padding(top = 8.dp), "No detail matches “${query.trim()}”.") }
        }
        for (group in shown) section("group-${group.title}") { InfoRowsCard(group.title, group.facts) }
    }
}

@Composable
private fun DeviceCard(name: String, type: String) {
    val icon = when (type) {
        "TV" -> Icons.Filled.Tv
        "Car" -> Icons.Filled.DirectionsCar
        "Watch" -> Icons.Filled.Watch
        "Tablet" -> Icons.Filled.Tablet
        else -> Icons.Filled.Smartphone
    }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIcon(icon, MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(name, style = MaterialTheme.typography.titleLarge)
                HintText(type)
            }
        }
    }
}

private fun List<FactGroup>.matching(query: String): List<FactGroup> = map { group ->
    val isGroup = group.title.contains(query, ignoreCase = true)
    group.copy(facts = group.facts.filter { (label, value) -> !value.isNullOrBlank() && (isGroup || label.contains(query, true) || value.contains(query, true)) })
}.filter { it.facts.isNotEmpty() }

/** It identifies the phone, so it isn't something to pass on with the rest. */
private fun FactGroup.withoutAndroidId() = copy(facts = facts.filter { it.first != ANDROID_ID_LABEL })
