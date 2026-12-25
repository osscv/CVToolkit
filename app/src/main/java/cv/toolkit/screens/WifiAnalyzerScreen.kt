package cv.toolkit.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.network.WifiBand
import cv.toolkit.network.WifiNetwork
import cv.toolkit.network.channelUse
import cv.toolkit.network.macVendor
import cv.toolkit.network.quietestChannel
import cv.toolkit.network.signalQuality
import cv.toolkit.network.signalShare
import cv.toolkit.network.signalWord
import cv.toolkit.network.wifiBand
import cv.toolkit.network.wifiChannel
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ChartPoint
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SimpleBarChart
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.findActivity
import kotlinx.coroutines.delay

private const val SEARCH_ABOVE = 15

/** The access point the phone is using. */
private data class WifiConnection(val ssid: String, val bssid: String?, val level: Int, val frequency: Int, val speed: Int)

/** What keeps a scan from working, in the order it has to be fixed. */
private enum class Obstacle { PERMISSION, WIFI_OFF, LOCATION_OFF }

/** Talks to the system's Wi-Fi service. */
@Stable
private class WifiScanner(private val context: Context) {
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    var obstacle by mutableStateOf(findObstacle())
        private set
    var connection by mutableStateOf<WifiConnection?>(null)
        private set
    var networks by mutableStateOf<List<WifiNetwork>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set

    /** True when Android refused a new scan and [networks] is an earlier answer. */
    var refused by mutableStateOf(false)
        private set
    var scannedAt by mutableLongStateOf(0L)
        private set

    private fun findObstacle(): Obstacle? {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val location = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        return when {
            allowed != PackageManager.PERMISSION_GRANTED -> Obstacle.PERMISSION
            !wifi.isWifiEnabled -> Obstacle.WIFI_OFF
            location == null || !LocationManagerCompat.isLocationEnabled(location) -> Obstacle.LOCATION_OFF
            else -> null
        }
    }

    /** Checks again, since the user may come back from the settings. Scans when everything is ready. */
    fun refresh() {
        obstacle = findObstacle()
        updateConnection()
        if (obstacle == null && !scanning && networks.isEmpty()) scan()
    }

    @Suppress("DEPRECATION") // Has no replacement for apps that only want to scan.
    fun scan() {
        obstacle = findObstacle()
        if (obstacle != null) return
        refused = !wifi.startScan()
        scanning = !refused
        if (refused) readResults()
    }

    fun onResults() {
        scanning = false
        refused = false
        readResults()
    }

    @Suppress("DEPRECATION") // The new names for these fields need Android 13.
    private fun readResults() {
        val found = try {
            wifi.scanResults.orEmpty()
        } catch (_: SecurityException) {
            obstacle = findObstacle()
            return
        }
        networks = found
            .map { WifiNetwork(it.SSID.orEmpty(), it.BSSID.orEmpty(), it.level, it.frequency, it.capabilities.orEmpty()) }
            .distinctBy { it.bssid to it.frequency }
            .sortedByDescending { it.level }
        scannedAt = System.currentTimeMillis()
    }

    @Suppress("DEPRECATION") // The replacement only reports changes and hides the name by default.
    fun updateConnection() {
        val info = wifi.connectionInfo
        connection = if (info == null || info.networkId == -1) null else {
            WifiConnection(
                ssid = info.ssid?.removeSurrounding("\"")?.takeIf { it != WifiManager.UNKNOWN_SSID } ?: "Connected network",
                bssid = info.bssid?.takeIf { it != "02:00:00:00:00:00" },
                level = info.rssi,
                frequency = info.frequency,
                speed = info.linkSpeed,
            )
        }
    }
}

@Composable
fun WifiAnalyzerScreen(navController: NavController) {
    val context = LocalContext.current
    val scanner = remember { WifiScanner(context) }
    var band by rememberSaveable { mutableStateOf<WifiBand?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    // Location only counts as asked for on Android 12 and newer when both kinds are requested.
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answer ->
        val activity = context.findActivity()
        val blocked = answer[Manifest.permission.ACCESS_FINE_LOCATION] == false && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)
        if (blocked) context.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, forApp = true)
        scanner.refresh()
    }

    DisposableEffect(scanner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = scanner.onResults()
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    LifecycleResumeEffect(scanner) {
        scanner.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(scanner) {
        while (true) {
            delay(2_000)
            scanner.updateConnection()
        }
    }
    LaunchedEffect(scanner.scanning) {
        if (!scanner.scanning) return@LaunchedEffect
        // Some phones never announce the end of a scan.
        delay(10_000)
        scanner.onResults()
    }

    val networks = scanner.networks
    ListPage(
        title = stringResource(R.string.wifi_analyzer_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(enabled = networks.isNotEmpty()) { report(networks, scanner.scannedAt) }
        },
    ) {
        val obstacle = scanner.obstacle
        if (obstacle != null) {
            section("obstacle") {
                ObstacleState(obstacle) {
                    when (obstacle) {
                        Obstacle.PERMISSION -> permissions.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        )
                        Obstacle.WIFI_OFF -> context.openSettings(Settings.ACTION_WIFI_SETTINGS)
                        Obstacle.LOCATION_OFF -> context.openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    }
                }
            }
            return@ListPage
        }
        scanner.connection?.let { connection -> section("connection") { ConnectionCard(connection) } }
        section("scan") {
            SectionCard {
                RunSummary(
                    title = if (networks.isEmpty()) "Networks around you" else countOf(networks.size, "network") + " in range",
                    detail = when {
                        scanner.scanning -> "Listening on every channel"
                        scanner.refused -> "Android allows four scans in two minutes, so these are from the last one"
                        networks.isEmpty() -> "Nothing found yet"
                        else -> "Strongest first"
                    },
                    onEdit = null,
                )
                ActionButton(
                    text = "Scan again",
                    onClick = scanner::scan,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Filled.Refresh,
                    loading = scanner.scanning,
                )
            }
        }
        if (networks.isEmpty()) {
            if (!scanner.scanning) {
                section("empty") {
                    EmptyState(Icons.Filled.WifiFind, "No networks found", message = "Move closer to a router and scan again.")
                }
            }
            return@ListPage
        }
        val shownBand = band
        section("band") {
            PillTabs(listOf<WifiBand?>(null) + WifiBand.entries, band, { band = it }, Modifier.fillMaxWidth()) { it?.label ?: "All" }
        }
        if (shownBand != null) {
            val use = channelUse(networks, shownBand)
            if (use.isNotEmpty()) section("channels") { ChannelCard(use, quietestChannel(networks, shownBand)) }
        }
        if (networks.size > SEARCH_ABOVE || query.isNotEmpty()) {
            section("search") { SearchField(query, { query = it }, "Name or address", Modifier.fillMaxWidth()) }
        }
        val text = query.trim()
        val matching = networks.filter { network ->
            (shownBand == null || network.band == shownBand) &&
                (network.name.contains(text, ignoreCase = true) || network.bssid.contains(text, ignoreCase = true))
        }
        if (matching.isEmpty()) {
            section("none") { HintText("No networks match.", Modifier.padding(horizontal = 4.dp)) }
        } else {
            cardRows(
                key = "networks",
                rows = matching,
                rowKey = { "${it.bssid}-${it.frequency}" },
                header = { Text("Networks", style = MaterialTheme.typography.titleMedium) },
            ) { network ->
                Column {
                    if (network != matching.first()) RowDivider(Modifier.padding(horizontal = 16.dp))
                    NetworkRow(network, connected = network.bssid == scanner.connection?.bssid)
                }
            }
        }
    }
}

@Composable
private fun ObstacleState(obstacle: Obstacle, onFix: () -> Unit) {
    val (icon, title, message) = when (obstacle) {
        Obstacle.PERMISSION -> Triple(
            Icons.Filled.LocationOff,
            "Location access needed",
            "Android only shows nearby networks to apps that may know your location, because the networks around you give it away.",
        )
        Obstacle.WIFI_OFF -> Triple(Icons.Filled.WifiOff, "Wi-Fi is off", "Turn it on to see the networks around you.")
        Obstacle.LOCATION_OFF -> Triple(
            Icons.Filled.LocationOff,
            "Location is off",
            "Android hides nearby networks while location is switched off for the whole phone.",
        )
    }
    val fix = if (obstacle == Obstacle.PERMISSION) "Allow location" else "Open settings"
    EmptyState(icon, title, message = message, action = { ActionButton(fix, onFix) })
}

@Composable
private fun ConnectionCard(connection: WifiConnection) {
    SectionCard(
        title = connection.ssid,
        trailing = { StatusBadge(signalWord(connection.level), qualityColor(signalQuality(connection.level))) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Metric("Signal", "${connection.level}", Modifier.weight(1f), unit = "dBm")
            val speed = connection.speed.takeIf { it > 0 }
            Metric("Link speed", speed?.toString() ?: "–", Modifier.weight(1f), unit = speed?.let { "Mbps" })
            Metric("Channel", "${wifiChannel(connection.frequency)}", Modifier.weight(1f))
        }
        InfoRows(
            listOf(
                "Frequency" to listOfNotNull(wifiBand(connection.frequency)?.label, "${connection.frequency} MHz").joinToString(" · "),
                "Router address" to connection.bssid,
            ),
        )
    }
}

@Composable
private fun ChannelCard(use: List<Pair<Int, Int>>, quietest: Int?) {
    SectionCard(title = "Networks per channel") {
        SimpleBarChart(use.map { (channel, count) -> ChartPoint("$channel", count.toFloat()) }, height = 140.dp, valueFormat = { "${it.toInt()}" })
        if (quietest != null) HintText("Channel $quietest has the least competition here. You can set it in your router.")
    }
}

@Composable
private fun NetworkRow(network: WifiNetwork, connected: Boolean) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(6.dp)) {
        Row {
            Text(
                network.name,
                Modifier.weight(1f).alignByBaseline(),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Text("${network.level} dBm", Modifier.alignByBaseline(), style = NumberText.Small)
        }
        ProgressBar(signalShare(network.level), color = qualityColor(signalQuality(network.level)), thickness = 6.dp)
        val place = listOfNotNull("Channel ${network.channel}", network.band?.label, "${network.frequency} MHz")
        HintText((listOf(signalWord(network.level)) + place).joinToString(" · "))
        HintText(listOfNotNull("Connected".takeIf { connected }, network.security, macVendor(network.bssid)).joinToString(" · "))
        Text(network.bssid, style = MonoText.Label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Context.openSettings(action: String, forApp: Boolean = false) {
    val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (forApp) intent.data = Uri.fromParts("package", packageName, null)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // A few devices, such as TVs, leave this page out. There is nowhere else to send the user.
    }
}

private fun report(networks: List<WifiNetwork>, time: Long): String = resultReport(
    heading = "Wi-Fi networks",
    rows = networks.map { network ->
        network.name to listOfNotNull(
            "${network.level} dBm",
            "channel ${network.channel}",
            network.band?.label,
            network.security,
            network.bssid,
        ).joinToString(", ")
    },
    time = time,
)
