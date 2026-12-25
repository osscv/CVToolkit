package cv.toolkit.screens

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.compassPoint
import cv.toolkit.device.LocationTracker
import cv.toolkit.device.Satellite
import cv.toolkit.device.coordinatesText
import cv.toolkit.device.degreesText
import cv.toolkit.device.fixedText
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val locationPermissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

private fun Context.mayUse(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
fun GpsLocationScreen(navController: NavController) {
    val context = LocalContext.current
    val tracker = remember { LocationTracker(context) }
    var isTracking by remember { mutableStateOf(false) }
    var isRefused by remember { mutableStateOf(false) }
    var isOff by remember { mutableStateOf(false) }
    var onlyUsed by rememberSaveable { mutableStateOf(false) }

    fun start() {
        isRefused = false
        isOff = !tracker.isLocationOn()
        isTracking = !isOff
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // The approximate position alone is enough to go on with.
        if (locationPermissions.any(context::mayUse)) start() else isRefused = true
    }
    WhileVisible {
        tracker.refreshSources()
        if (tracker.isLocationOn()) isOff = false
    }
    if (isTracking) WhileVisible { tracker.track() }

    val location = tracker.location
    ListPage(
        title = stringResource(R.string.gps_location_title),
        onBack = { navController.popBackStack() },
        actions = { ShareResultAction(location != null) { location?.let { locationReport(it, tracker) }.orEmpty() } },
    ) {
        if (!tracker.hasGps && !tracker.hasNetwork) {
            section("none") { EmptyState(Icons.Filled.LocationOff, "No location", message = "This device has no way to find its position.") }
            return@ListPage
        }
        section("start") {
            SectionCard {
                InfoRows(listOf("GPS" to sourceState(tracker, LocationManager.GPS_PROVIDER, tracker.hasGps), "Network location" to sourceState(tracker, LocationManager.NETWORK_PROVIDER, tracker.hasNetwork)))
                RunButton(
                    "Start tracking", isTracking,
                    onRun = { if (context.mayUse(Manifest.permission.ACCESS_FINE_LOCATION)) start() else askPermission.launch(locationPermissions) },
                    onStop = { isTracking = false },
                    icon = Icons.Filled.MyLocation,
                )
                if (isTracking && location == null) HintText("Looking for your position. Outdoors this takes up to a minute.")
            }
        }
        if (isRefused) section("refused") { SettingsCard("Permission needed", "Allow location for this app to see your position.", "Open app settings") { context.openAppSettings() } }
        if (isOff) section("off") { SettingsCard("Location is off", "Turn location on in the settings, then start again.", "Open location settings") { context.openSettingsPage(Settings.ACTION_LOCATION_SOURCE_SETTINGS) } }
        if (location != null) {
            section("position") { PositionCard(location, tracker.address) }
            section("figures") { LocationFigures(location) }
            if (!context.mayUse(Manifest.permission.ACCESS_FINE_LOCATION)) {
                section("rough") { SettingsCard("Approximate position only", "Allow the precise location to use GPS and see its satellites.", "Open app settings") { context.openAppSettings() } }
            }
            section("details") { InfoRowsCard("Details", locationRows(location)) }
        }
        if (tracker.satellites.isNotEmpty()) satelliteSections(tracker.satellites, onlyUsed) { onlyUsed = it }
    }
}

private fun sourceState(tracker: LocationTracker, provider: String, exists: Boolean) = if (!exists) "Not on this phone" else if (provider in tracker.activeSources) "On" else "Off"

@Composable
private fun SettingsCard(title: String, message: String, button: String, onOpen: () -> Unit) {
    SectionCard(title = title) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        ActionButton(button, onOpen, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
    }
}

@Composable
private fun PositionCard(location: Location, address: String?) {
    val context = LocalContext.current
    val coordinates = coordinatesText(location.latitude, location.longitude)
    SectionCard(
        title = "Position",
        trailing = {
            CopyButton(coordinates, description = "Copy coordinates")
            IconButton(onClick = { context.showOnMap(coordinates.replace(" ", "")) }) { Icon(Icons.Filled.Map, "Open map", Modifier.size(20.dp)) }
        },
    ) {
        Text(coordinates, style = NumberText.Medium)
        if (address != null) Text(address, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun Context.showOnMap(point: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$point?q=$point")))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "No map app installed", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun LocationFigures(location: Location) {
    val (word, color) = when {
        !location.hasAccuracy() -> null to null
        location.accuracy <= 10 -> "Precise" to extendedColors.success
        location.accuracy <= 50 -> "Fair" to extendedColors.warning
        else -> "Rough" to extendedColors.danger
    }
    StatGrid(
        listOf(
            Stat("Accuracy", if (location.hasAccuracy()) "${fixedText(location.accuracy.toDouble(), 0)} m" else "–", note = word, color = color),
            Stat("Altitude", if (location.hasAltitude()) "${fixedText(location.altitude, 0)} m" else "–"),
            Stat("Speed", if (location.hasSpeed()) "${fixedText(location.speed * 3.6, 0)} km/h" else "–"),
            Stat("Direction", if (location.hasBearing()) compassPoint(location.bearing.toDouble()) else "–", note = if (location.hasBearing()) "${fixedText(location.bearing.toDouble(), 0)}°" else null),
        ),
    )
}

@Suppress("DEPRECATION")
private fun locationRows(location: Location): List<Pair<String, String?>> {
    val isOreo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) location.isMock else location.isFromMockProvider
    return listOf(
        "Latitude" to degreesText(location.latitude, isLatitude = true),
        "Longitude" to degreesText(location.longitude, isLatitude = false),
        "Altitude" to if (location.hasAltitude()) "${fixedText(location.altitude)} m" else null,
        "Accuracy" to if (location.hasAccuracy()) "±${fixedText(location.accuracy.toDouble())} m" else null,
        "Vertical accuracy" to if (isOreo && location.hasVerticalAccuracy()) "±${fixedText(location.verticalAccuracyMeters.toDouble())} m" else null,
        "Speed" to if (location.hasSpeed()) "${fixedText(location.speed * 3.6)} km/h (${fixedText(location.speed.toDouble())} m/s)" else null,
        "Speed accuracy" to if (isOreo && location.hasSpeedAccuracy()) "±${fixedText(location.speedAccuracyMetersPerSecond.toDouble())} m/s" else null,
        "Direction" to if (location.hasBearing()) "${fixedText(location.bearing.toDouble())}° ${compassPoint(location.bearing.toDouble())}" else null,
        "Direction accuracy" to if (isOreo && location.hasBearingAccuracy()) "±${fixedText(location.bearingAccuracyDegrees.toDouble())}°" else null,
        "Source" to when (location.provider) {
            LocationManager.GPS_PROVIDER -> "GPS"
            LocationManager.NETWORK_PROVIDER -> "Network"
            "fused" -> "Combined"
            else -> location.provider
        },
        "Faked by an app" to if (isMock) "Yes" else null,
        "Time" to SimpleDateFormat("d MMM yyyy, HH:mm:ss", Locale.getDefault()).format(Date(location.time)),
    )
}

private fun LazyListScope.satelliteSections(satellites: List<Satellite>, onlyUsed: Boolean, onFilter: (Boolean) -> Unit) {
    section("systems") {
        InfoRowsCard("${satellites.count { it.isUsed }} of ${satellites.size} satellites used", systemRows(satellites))
    }
    cardRows(
        key = "satellites",
        rows = satellites.withIndex().filter { !onlyUsed || it.value.isUsed },
        // Not by number: the same satellite can be heard on two frequencies.
        rowKey = { it.index },
        header = {
            Text("Satellites", style = MaterialTheme.typography.titleMedium)
            ChipSelector(listOf(false, true), onlyUsed, onFilter) { if (it) "Used for the position" else "All in view" }
        },
    ) { SatelliteRow(it.value) }
}

private fun systemRows(satellites: List<Satellite>): List<Pair<String, String?>> =
    satellites.groupBy { it.system }.toSortedMap().map { (system, group) -> system to "${group.count { it.isUsed }} of ${group.size}" }

@Composable
private fun SatelliteRow(satellite: Satellite) {
    val (word, color) = when {
        satellite.strength >= 35 -> "Strong" to extendedColors.success
        satellite.strength >= 20 -> "Fair" to extendedColors.warning
        else -> "Weak" to extendedColors.danger
    }
    HostRow {
        Column(Modifier.weight(1f)) {
            Text("${satellite.system} ${satellite.number}", style = MaterialTheme.typography.titleSmall)
            val place = "${fixedText(satellite.elevation.toDouble(), 0)}° high, ${compassPoint(satellite.azimuth.toDouble())}"
            HintText(if (satellite.isUsed) "Used · $place" else place)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("${fixedText(satellite.strength.toDouble(), 0)}\u00A0dB-Hz", style = NumberText.Small)
            Text(word, style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
}

private fun locationReport(location: Location, tracker: LocationTracker): String = resultReport(
    "Location",
    listOf("Coordinates" to coordinatesText(location.latitude, location.longitude), "Address" to tracker.address) + locationRows(location) +
        ("Satellites used" to tracker.satellites.takeIf { it.isNotEmpty() }?.let { list -> "${list.count { it.isUsed }} of ${list.size}" }),
    time = location.time,
)
