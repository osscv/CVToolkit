package cv.toolkit.screens

import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.FactGroup
import cv.toolkit.device.InternalStorage
import cv.toolkit.device.SharedFolder
import cv.toolkit.device.Space
import cv.toolkit.device.StorageReading
import cv.toolkit.device.readStorage
import cv.toolkit.device.visibleBytes
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.DonutChart
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.LoadingState
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StorageAnalyzerScreen(navController: NavController) {
    val context = LocalContext.current
    var reading by remember { mutableStateOf<StorageReading?>(null) }
    val visible = remember { mutableStateMapOf<SharedFolder, Long>() }

    // Again on return from the settings, where people go to free space.
    WhileVisible { reading = withContext(Dispatchers.IO) { readStorage(context) } }
    LaunchedEffect(Unit) { for (folder in SharedFolder.entries) visible[folder] = visibleBytes(folder) }

    ToolPage(
        title = stringResource(R.string.storage_analyzer_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(reading != null) { factsReport("Storage and memory", reading?.let(::storageFacts).orEmpty()) } },
    ) {
        val storage = reading
        if (storage == null) {
            LoadingState()
            return@ToolPage
        }
        if (storage.internal == null) ErrorCard("The phone doesn't tell how full its storage is.") else InternalCard(storage.internal)
        SectionCard(title = "What takes the space?") {
            Text("Only Android itself may see how much each app, photo and video takes.", style = MaterialTheme.typography.bodyMedium)
            ActionButton("Open storage settings", { context.openSettingsPage(Settings.ACTION_INTERNAL_STORAGE_SETTINGS) }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
        for (volume in storage.volumes) SpaceCard(volume.name, volume.space, freeLabel = "Free")
        storage.memory?.let { SpaceCard("Memory (RAM)", it, freeLabel = "Available") }
        for (group in ownFacts(storage, visible)) InfoRowsCard(group.title, group.facts)
    }
}

@Composable
private fun InternalCard(storage: InternalStorage) {
    SectionCard(title = "Internal storage") {
        DonutChart(
            listOf(
                ChartPoint("Apps and files", storage.used.toFloat()),
                ChartPoint("System", storage.system.toFloat()),
                ChartPoint("Free", storage.free.toFloat()),
            ),
            centerLabel = "used",
            centerValue = "${storage.takenPercent}%",
            valueFormat = { formatByteSize(it.toLong()) },
        )
        Text(
            when {
                storage.takenPercent >= 95 -> "Almost full. Updates and photos may fail until you free some space."
                storage.takenPercent >= 85 -> "Getting full, ${formatByteSize(storage.free)} of ${formatByteSize(storage.total)} left."
                else -> "Plenty of room, ${formatByteSize(storage.free)} of ${formatByteSize(storage.total)} left."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SpaceCard(title: String, space: Space, freeLabel: String) {
    SectionCard(title = title) {
        val color = if (space.usedPercent >= 95) extendedColors.danger else if (space.usedPercent >= 85) extendedColors.warning else extendedColors.chart[0]
        ProgressBar(space.usedPercent / 100f, color = color)
        InfoRows(spaceRows(space, freeLabel))
    }
}

private fun spaceRows(space: Space, freeLabel: String): List<Pair<String, String?>> = listOf(
    "Used" to "${formatByteSize(space.used)} (${space.usedPercent}%)",
    freeLabel to formatByteSize(space.free),
    "Total" to formatByteSize(space.total),
    "Low below" to space.lowBelow?.let(::formatByteSize),
)

private fun ownFacts(storage: StorageReading, visible: Map<SharedFolder, Long>): List<FactGroup> = listOf(
    FactGroup("Shared files this app can see", SharedFolder.entries.map { folder -> folder.label to visible[folder]?.takeIf { it > 0 }?.let(::formatByteSize) }),
    FactGroup(
        "This app",
        listOf(
            "App" to storage.own?.app?.let(::formatByteSize),
            "Data" to storage.own?.data?.let(::formatByteSize),
            "Cache" to storage.own?.cache?.let(::formatByteSize),
        ),
    ),
)

private fun storageFacts(storage: StorageReading): List<FactGroup> = listOfNotNull(
    storage.internal?.let {
        FactGroup(
            "Internal storage",
            listOf(
                "Apps and files" to formatByteSize(it.used),
                "System" to formatByteSize(it.system),
                "Free" to formatByteSize(it.free),
                "Total" to formatByteSize(it.total),
            ),
        )
    },
) + storage.volumes.map { FactGroup(it.name, spaceRows(it.space, "Free")) } +
    listOfNotNull(storage.memory?.let { FactGroup("Memory (RAM)", spaceRows(it, "Available")) })
