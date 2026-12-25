package cv.toolkit.screens

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.BluetoothSearching
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.SearchOff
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
import androidx.core.location.LocationManagerCompat
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.device.BluetoothAccess
import cv.toolkit.device.BluetoothScan
import cv.toolkit.device.NearbyDevice
import cv.toolkit.device.Signal
import cv.toolkit.device.readOrNull
import cv.toolkit.device.signalOf
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors

private const val SCAN_SECONDS = 15

private enum class DeviceFilter(val label: String) { ALL("All"), NAMED("With a name"), PAIRED("Paired") }

private enum class ScanBlock { PERMISSION, BLUETOOTH_OFF, LOCATION_OFF }

@Composable
fun BluetoothScannerScreen(navController: NavController) {
    val context = LocalContext.current
    val adapter = remember { readOrNull { (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter } }
    if (adapter == null) {
        ToolPage(stringResource(R.string.bluetooth_scanner_title), { navController.popBackStack() }) {
            EmptyState(Icons.Filled.BluetoothDisabled, "No Bluetooth", message = "This device has no Bluetooth radio.")
        }
    } else {
        ScannerPage(adapter) { navController.popBackStack() }
    }
}

@Composable
private fun ScannerPage(adapter: BluetoothAdapter, onBack: () -> Unit) {
    val context = LocalContext.current
    val access = remember { BluetoothAccess(context) }
    val scan = remember { BluetoothScan(context, adapter) }
    val run = rememberToolRun()
    var block by remember { mutableStateOf<ScanBlock?>(null) }
    var filter by rememberSaveable { mutableStateOf(DeviceFilter.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var answers by remember { mutableIntStateOf(0) }

    val askAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (access.isGranted) answers++ else block = ScanBlock.PERMISSION
    }
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) answers++ else block = ScanBlock.BLUETOOTH_OFF
    }

    fun start() {
        block = null
        when {
            !access.isGranted -> askAccess.launch(access.toRequest)
            !adapter.isEnabled -> try {
                askBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (_: ActivityNotFoundException) {
                context.openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS)
            }
            access.asksForLocation && !isLocationOn(context) -> block = ScanBlock.LOCATION_OFF
            else -> run.start { scan.run(SCAN_SECONDS) }
        }
    }
    // Goes on with the start once the system question has been answered.
    LaunchedEffect(answers) { if (answers > 0) start() }

    val found = scan.devices.values.sortedWith(compareByDescending<NearbyDevice> { it.rssi ?: Int.MIN_VALUE }.thenBy { it.name ?: "~" })
    val shown = found.filter { device ->
        val fits = when (filter) {
            DeviceFilter.ALL -> true
            DeviceFilter.NAMED -> device.name != null
            DeviceFilter.PAIRED -> device.isPaired
        }
        fits && (query.isBlank() || device.name.orEmpty().contains(query.trim(), true) || device.address.contains(query.trim(), true))
    }

    ListPage(
        title = stringResource(R.string.bluetooth_scanner_title),
        onBack = onBack,
        actions = { ShareResultAction(found.isNotEmpty()) { bluetoothReport(found) } },
    ) {
        section("scan") {
            SectionCard {
                Text("Finds Bluetooth devices around you and shows how strong their signal is.", style = MaterialTheme.typography.bodyMedium)
                RunButton("Start scan", run.isRunning, ::start, run::stop, icon = Icons.AutoMirrored.Filled.BluetoothSearching)
                if (run.isRunning) {
                    ProgressBar(1f - scan.secondsLeft / SCAN_SECONDS.toFloat())
                    HintText("${countOf(found.size, "device")} so far, ${scan.secondsLeft} s left")
                }
            }
        }
        block?.let { reason -> section("block") { BlockCard(reason, access.asksForLocation) } }
        scan.problem?.let { section("problem") { ErrorCard(it) } }
        if (found.isNotEmpty()) {
            cardRows(
                key = "devices",
                rows = shown,
                rowKey = { it.address },
                header = {
                    Text(if (shown.size == found.size) countOf(found.size, "device") else "${shown.size} of ${countOf(found.size, "device")}", style = MaterialTheme.typography.titleMedium)
                    ChipSelector(DeviceFilter.entries, filter, { filter = it }) { it.label }
                    if (found.size > 15) SearchField(query, { query = it }, "Search by name or address", Modifier.fillMaxWidth())
                    if (shown.isEmpty()) HintText("No device fits.")
                },
            ) { device -> DeviceRow(device) { context.copyText(device.address) } }
        } else if (run.hasFinished && !run.isRunning && scan.problem == null && block == null) {
            section("nothing") { EmptyState(Icons.Filled.SearchOff, "Nothing found", message = "Bring the device closer and make sure it is on and visible.") }
        }
    }
}

private fun isLocationOn(context: Context): Boolean =
    (context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager)?.let(LocationManagerCompat::isLocationEnabled) ?: true

@Composable
private fun BlockCard(reason: ScanBlock, asksForLocation: Boolean) {
    val context = LocalContext.current
    when (reason) {
        ScanBlock.PERMISSION -> SectionCard(title = "Permission needed") {
            Text(
                if (asksForLocation) "Android only shows nearby Bluetooth devices to apps that may use Bluetooth and your precise location. Your location isn't read or sent."
                else "Android only shows nearby Bluetooth devices to apps that may use Bluetooth.",
                style = MaterialTheme.typography.bodyMedium,
            )
            ActionButton("Open app settings", { context.openAppSettings() }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
        ScanBlock.BLUETOOTH_OFF -> SectionCard(title = "Bluetooth is off") {
            Text("Turn it on to look for devices.", style = MaterialTheme.typography.bodyMedium)
            ActionButton("Open Bluetooth settings", { context.openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS) }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
        ScanBlock.LOCATION_OFF -> SectionCard(title = "Location is off") {
            Text("Android hides nearby Bluetooth devices while location is turned off.", style = MaterialTheme.typography.bodyMedium)
            ActionButton("Open location settings", { context.openSettingsPage(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
    }
}

@Composable
private fun DeviceRow(device: NearbyDevice, onClick: () -> Unit) {
    HostRow(onClick) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(device.name ?: "Unnamed device", style = MaterialTheme.typography.titleSmall)
            Text(device.address, style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val details = listOfNotNull("Paired".takeIf { device.isPaired }, device.type, device.kind?.label)
            if (details.isNotEmpty()) HintText(details.joinToString(" · "))
        }
        Spacer(Modifier.width(8.dp))
        if (device.rssi == null) {
            HintText("Not in range")
        } else {
            val signal = signalOf(device.rssi)
            Column(horizontalAlignment = Alignment.End) {
                Text("${device.rssi}\u00A0dBm", style = NumberText.Small)
                Text(signal.label, style = MaterialTheme.typography.labelMedium, color = signalColor(signal))
            }
        }
    }
}

@Composable
private fun signalColor(signal: Signal) = when (signal) {
    Signal.EXCELLENT, Signal.GOOD -> extendedColors.success
    Signal.FAIR -> extendedColors.warning
    Signal.WEAK -> extendedColors.danger
}

private fun bluetoothReport(devices: List<NearbyDevice>): String = resultReport(
    "Bluetooth devices nearby",
    devices.map { device ->
        (device.name ?: "Unnamed device") to listOfNotNull(device.address, device.rssi?.let { "$it dBm" }, device.kind?.label, "paired".takeIf { device.isPaired }).joinToString(", ")
    },
)
