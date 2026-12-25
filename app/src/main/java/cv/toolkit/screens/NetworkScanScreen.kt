package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ads.AdMobManager
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.navigation.Screen
import cv.toolkit.network.DeviceType
import cv.toolkit.network.LanDevice
import cv.toolkit.network.LanInfo
import cv.toolkit.network.LanScanner
import cv.toolkit.network.ScanMethod
import cv.toolkit.network.Subnet
import cv.toolkit.network.formatCount
import cv.toolkit.network.formatLatency
import cv.toolkit.network.longToIpv4
import cv.toolkit.network.readLan
import cv.toolkit.network.scanAddresses
import cv.toolkit.network.scanMethods
import cv.toolkit.network.widerPrefix
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostActionsSheet
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.TintedIcon
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.findActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** From this many devices on, finding one by eye takes longer than typing its name. */
private const val SEARCH_FROM = 12

@Composable
fun NetworkScanScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val runner = rememberRunner()

    var method by rememberSaveable { mutableStateOf(ScanMethod.ALL) }
    var wide by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    var lan by remember { mutableStateOf<LanInfo?>(null) }
    var looked by remember { mutableStateOf(false) }
    var checked by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var devices by remember { mutableStateOf<List<LanDevice>>(emptyList()) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var problem by remember { mutableStateOf<String?>(null) }
    var sheetDevice by remember { mutableStateOf<LanDevice?>(null) }

    fun scan() = gate(null) { granted ->
        problem = if (granted) null else LOCAL_NETWORK_DENIED
        if (granted) {
            val activity = context.findActivity()
            var scanned = false
            runner.start(onEnd = { if (scanned) activity?.let { AdMobManager.trackDeviceDiscoveryUsage(it) } }) {
                // Read again every time: the phone may have moved to another network.
                val current = withContext(Dispatchers.IO) { readLan(context) }
                lan = current
                looked = true
                devices = emptyList()
                checked = 0
                total = 0
                if (current == null) return@start
                scanned = true
                startedAt = System.currentTimeMillis()
                val addresses = scanAddresses(current.subnet.address, scanPrefix(current, wide))
                total = addresses.size
                LanScanner(current, method).scan(addresses) { count, found ->
                    checked = count
                    devices = found
                }
            }
        }
    }

    LaunchedEffect(Unit) { scan() }

    val network = lan
    val shownDevices = devices
    val running = runner.running
    ListPage(
        title = stringResource(R.string.network_scan_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(enabled = shownDevices.isNotEmpty()) { report(network, shownDevices, startedAt) }
        },
    ) {
        problem?.let { message -> section("problem") { ErrorCard(message) } }
        if (network == null) {
            section("offline") {
                if (looked && !running) {
                    EmptyState(
                        icon = Icons.Filled.WifiOff,
                        title = "Not on a local network",
                        message = "Connect to Wi-Fi or Ethernet to see the devices around you.",
                        action = { ActionButton("Try again", { scan() }, tone = ActionTone.SECONDARY) },
                    )
                } else if (problem != null) {
                    ActionButton("Scan network", { scan() }, Modifier.fillMaxWidth(), icon = Icons.Filled.Radar)
                }
            }
            return@ListPage
        }
        section("input") {
            SectionCard {
                RunSummary(
                    title = when {
                        total == 0 -> "Looking around"
                        else -> countOf(shownDevices.size, "device") + if (running) " so far" else " found"
                    },
                    detail = when {
                        running && checked < total -> "${formatCount(checked)} of ${countOf(total, "address", "addresses")} tried"
                        running -> "Finding out what they are"
                        checked < total -> "Stopped after ${formatCount(checked)} of ${countOf(total, "address", "addresses")}"
                        else -> countOf(total, "address", "addresses") + " tried"
                    },
                    onEdit = null,
                )
                if (running) {
                    ProgressBar(if (total > 0) checked.toFloat() / total else 0f)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Method", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        PillTabs(scanMethods, method, { method = it }, Modifier.fillMaxWidth()) { it.label }
                        HintText(describe(method))
                    }
                    if (widerPrefix(network.subnet.address, network.prefix) != null) {
                        SwitchRow(
                            title = "Neighbouring networks too",
                            checked = wide,
                            onCheckedChange = { wide = it },
                            subtitle = "Tries ${Subnet(network.subnet.address, 16).cidr}, which can take a few minutes",
                        )
                    }
                }
                RunButton("Scan network", running, { scan() }, runner::stop, icon = Icons.Filled.Radar)
            }
        }
        if (shownDevices.size >= SEARCH_FROM || query.isNotEmpty()) {
            section("search") { SearchField(query, { query = it }, "Name, address or maker", Modifier.fillMaxWidth()) }
        }
        val matching = if (query.isBlank()) shownDevices else shownDevices.filter { it.matches(query.trim()) }
        if (matching.isNotEmpty()) {
            cardRows(
                key = "devices",
                rows = matching,
                rowKey = { it.ip },
                header = { Text("Devices", style = MaterialTheme.typography.titleMedium) },
            ) { device ->
                Column {
                    if (device != matching.first()) RowDivider(Modifier.padding(start = 72.dp, end = 16.dp))
                    DeviceRow(device, badgeFor(device, network)) { sheetDevice = device }
                }
            }
        } else if (query.isNotBlank()) {
            section("none") { HintText("No device matches “${query.trim()}”.", Modifier.padding(horizontal = 4.dp)) }
        }
        section("network") {
            InfoRowsCard(
                title = "Your network",
                rows = listOf(
                    "This phone" to network.ip,
                    "Router" to (network.router ?: "–"),
                    "Network" to network.subnet.cidr,
                    "Subnet mask" to longToIpv4(network.subnet.mask),
                    "DNS" to network.dns.joinToString("\n").ifEmpty { "–" },
                ),
                mono = true,
            )
        }
    }

    sheetDevice?.let { HostActionsSheet(it.ip, { sheetDevice = null }, name = it.title, current = Screen.NetworkScan) }
}

private fun scanPrefix(lan: LanInfo, wide: Boolean): Int =
    (if (wide) widerPrefix(lan.subnet.address, lan.prefix) else null) ?: lan.prefix

private fun describe(method: ScanMethod): String = when (method) {
    ScanMethod.ALL -> "Tries all of them in turn. Finds the most."
    ScanMethod.ICMP -> "Ping. Quick, but some devices ignore it."
    ScanMethod.TCP -> "Connects to common ports. Finds devices that ignore ping."
    ScanMethod.UDP -> "Sends a packet nobody expects and waits for the refusal."
    ScanMethod.ARP -> "Reads the addresses this phone has just talked to."
}

private fun badgeFor(device: LanDevice, lan: LanInfo): String? = when (device.ip) {
    lan.ip -> "This phone"
    lan.router -> "Router"
    else -> null
}

@Composable
private fun DeviceRow(device: LanDevice, badge: String?, onClick: () -> Unit) {
    HostRow(onClick) {
        TintedIcon(iconOf(device.type), MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(device.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            detailsOf(device)?.let { HintText(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(device.ip, Modifier.weight(1f), style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (device.latencyMs != null) HintText(formatLatency(device.latencyMs))
            }
            device.mac?.let { Text(it, style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (badge != null) {
            Spacer(Modifier.width(8.dp))
            StatusBadge(badge, MaterialTheme.colorScheme.primary, showDot = false)
        }
    }
}

/** What is known besides the title. */
private fun detailsOf(device: LanDevice): String? {
    val type = device.type.label.takeIf { device.type != DeviceType.DEVICE }
    return listOfNotNull(type, device.vendor, device.model, device.version)
        .filterNot { it == device.title }
        .joinToString(" · ")
        .ifEmpty { null }
}

private fun iconOf(type: DeviceType): ImageVector = when (type) {
    DeviceType.ROUTER -> Icons.Filled.Router
    DeviceType.SWITCH -> Icons.Filled.Hub
    DeviceType.ACCESS_POINT -> Icons.Filled.Wifi
    DeviceType.PHONE -> Icons.Filled.Smartphone
    DeviceType.TABLET -> Icons.Filled.Tablet
    DeviceType.LAPTOP -> Icons.Filled.Laptop
    DeviceType.DESKTOP -> Icons.Filled.Computer
    DeviceType.SMART_TV -> Icons.Filled.Tv
    DeviceType.GAME_CONSOLE -> Icons.Filled.SportsEsports
    DeviceType.PRINTER -> Icons.Filled.Print
    DeviceType.CAMERA -> Icons.Filled.CameraAlt
    DeviceType.IOT -> Icons.Filled.Sensors
    DeviceType.NAS -> Icons.Filled.Storage
    DeviceType.MEDIA_PLAYER -> Icons.Filled.PlayCircle
    DeviceType.SMART_SPEAKER -> Icons.Filled.Speaker
    DeviceType.WEARABLE -> Icons.Filled.Watch
    DeviceType.DEVICE -> Icons.Filled.Devices
}

private fun report(lan: LanInfo?, devices: List<LanDevice>, startedAt: Long): String {
    val rows = devices.map { device ->
        val badge = lan?.let { badgeFor(device, it) }
        device.ip to listOfNotNull(device.title, detailsOf(device), badge, device.mac).distinct().joinToString(", ")
    }
    return resultReport("${countOf(devices.size, "device")} on ${lan?.subnet?.cidr ?: "the local network"}", rows, startedAt)
}
