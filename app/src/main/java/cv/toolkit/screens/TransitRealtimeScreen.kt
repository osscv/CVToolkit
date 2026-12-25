package cv.toolkit.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.toColorInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.transit.BusRoute
import cv.toolkit.transit.GeoBox
import cv.toolkit.transit.StopTime
import cv.toolkit.transit.TrainTrip
import cv.toolkit.transit.TransitGroup
import cv.toolkit.transit.TransitNetwork
import cv.toolkit.transit.TransitTracker
import cv.toolkit.transit.TransitVehicle
import cv.toolkit.transit.TripProgress
import cv.toolkit.transit.clockTime
import cv.toolkit.transit.distanceKm
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

/** A vehicle together with what the timetable knows about it. */
internal class LiveVehicle(val vehicle: TransitVehicle, val trip: TrainTrip?, val route: BusRoute?) {
    val key get() = vehicle.key
    val code: String = trip?.line?.code?.removeSuffix(" Line") ?: route?.code ?: vehicle.routeCode.replace(Regex("CWLMY\\w\\w$"), "").ifEmpty { "Bus" }
    val color: String = trip?.line?.color ?: vehicle.network.group.color
    val textColor: String = trip?.line?.textColor ?: "#FFFFFF"
    val title: String = trip?.let { "To ${it.destination.name}" } ?: route?.title?.ifEmpty { null } ?: "Route $code"
    val name: String = if (vehicle.network.group == TransitGroup.TRAIN) "Train ${vehicle.tripId}" else vehicle.label

    fun matches(query: String): Boolean = query.isBlank() || listOf(code, title, name, vehicle.label, vehicle.network.label)
        .any { it.contains(query.trim(), ignoreCase = true) }
}

/** Buses and trains of all networks on one live map. */
@Composable
fun TransitRealtimeScreen(navController: NavController) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val tracker = remember { TransitTracker(context.applicationContext) }
    LaunchedEffect(lifecycle) {
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { tracker.loadStatic() }
            launch { tracker.run() }
        }
    }
    TransitPage(tracker, onBack = { navController.popBackStack() })
}

/** The page without the loading, so that tests can show it with recorded data. */
@Composable
internal fun TransitPage(tracker: TransitTracker, onBack: () -> Unit, clock: () -> Long = System::currentTimeMillis) {
    val context = LocalContext.current
    val map = remember { TransitMapState() }

    var group by rememberSaveable { mutableStateOf<TransitGroup?>(null) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var following by rememberSaveable { mutableStateOf(false) }
    var showList by rememberSaveable { mutableStateOf(false) }
    var showStops by rememberSaveable { mutableStateOf(false) }
    var me by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var now by remember { mutableLongStateOf(clock()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = clock()
            delay(1_000)
        }
    }

    val vehicles = remember(tracker.networks.toMap(), tracker.timetable, tracker.catalog) {
        tracker.vehicles.map { vehicle ->
            LiveVehicle(vehicle, tracker.timetable?.trip(vehicle.tripId).takeIf { vehicle.network == TransitNetwork.KTMB }, tracker.catalog?.find(vehicle))
        }
    }
    val shown = remember(vehicles, group) { vehicles.filter { group == null || it.vehicle.network.group == group } }
    val selected = remember(vehicles, selectedKey) { vehicles.find { it.key == selectedKey } }
    val progress = remember(selected) {
        selected?.trip?.let { trip ->
            val v = selected.vehicle
            tracker.timetable?.progress(trip, v.latitude, v.longitude, if (v.time > 0) v.time else clock() / 1000)
        }
    }

    // Keep the map in step with what is selected and shown.
    LaunchedEffect(shown) {
        val time = clock() / 1000
        map.setVehicles(shown.map { it.toMarker(time) })
    }
    LaunchedEffect(selectedKey) {
        map.select(selectedKey)
        if (selectedKey == null) {
            following = false
            showStops = false
        }
    }
    LaunchedEffect(selected?.key, selected?.trip, selected?.route, progress?.nextStop) {
        map.showRoute(selected?.let { live -> routeOnMap(live, progress) { tracker.timetable?.line(it)?.map { s -> listOf(s.latitude, s.longitude) } } })
    }
    LaunchedEffect(selected) {
        map.showTrail(selected?.let { tracker.trail(it.key) }.orEmpty(), selected?.color ?: "#000000")
        if (following && selected != null) map.flyTo(selected.vehicle.latitude, selected.vehicle.longitude, 13)
    }

    fun locate(move: Boolean) {
        lastLocation(context)?.let { (latitude, longitude) ->
            me = latitude to longitude
            map.setMe(latitude, longitude)
            if (move) map.flyTo(latitude, longitude, 13)
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) locate(true) }
    LaunchedEffect(Unit) { if (hasLocation(context)) locate(false) }

    val open: (LiveVehicle) -> Unit = { live ->
        selectedKey = live.key
        showList = false
        map.flyTo(live.vehicle.latitude, live.vehicle.longitude, if (live.trip != null) 10 else 14)
    }

    BackHandler(enabled = selectedKey != null) { selectedKey = null }

    ToolScaffold(
        title = stringResource(R.string.transit_realtime_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = tracker::refresh) { Icon(Icons.Filled.Refresh, "Refresh") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ChipSelector(
                options = listOf<TransitGroup?>(null) + TransitGroup.entries,
                selected = group,
                onSelect = {
                    group = it
                    if (it != null && selected?.vehicle?.network?.group != it) selectedKey = null
                },
                modifier = Modifier.padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                // The dots double as the map's legend. Trains have the colour of their line.
                leading = { if (it != null && it != TransitGroup.TRAIN) Dot(Color(it.color.toColorInt())) },
                label = { it?.label ?: "All" },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                TransitMap(
                    state = map,
                    dark = extendedColors.isDark,
                    onSelect = { selectedKey = it },
                    onMove = tracker::moveView,
                    modifier = Modifier.fillMaxSize(),
                )
                MapButton(
                    onClick = { if (hasLocation(context)) locate(true) else askLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                )
            }
            Surface(color = MaterialTheme.colorScheme.surface) {
                if (selected != null) {
                    VehiclePanel(
                        live = selected,
                        progress = progress,
                        now = now,
                        me = me,
                        following = following,
                        onFollow = {
                            following = !following
                            if (following) map.flyTo(selected.vehicle.latitude, selected.vehicle.longitude, 13)
                        },
                        onStops = { showStops = true },
                        onClose = { selectedKey = null },
                    )
                } else {
                    OverviewPanel(tracker, shown, group, now) { showList = true }
                }
            }
        }
    }

    if (showList) {
        ListSheet(
            tracker = tracker,
            vehicles = shown,
            me = me,
            now = now,
            onOpen = open,
            onArea = { network ->
                showList = false
                selectedKey = null
                if (group != null && group != network.group) group = null
                map.showBox(network.box)
            },
            onDismiss = { showList = false },
        )
    }
    if (showStops && selected?.trip != null) StopsSheet(selected, progress) { showStops = false }
}

private fun LiveVehicle.toMarker(time: Long) = MapVehicle(
    k = key,
    y = vehicle.latitude,
    x = vehicle.longitude,
    c = color,
    t = textColor,
    l = code,
    b = vehicle.bearing,
    train = vehicle.network.group == TransitGroup.TRAIN,
    old = vehicle.time in 1..(time - 600),
)

private fun routeOnMap(live: LiveVehicle, progress: TripProgress?, line: (TrainTrip) -> List<List<Double>>?): MapRoute? {
    val trip = live.trip
    if (trip == null) return live.route?.lines?.takeIf { it.isNotEmpty() }?.let { MapRoute(live.color, it, emptyList(), emptyList()) }
    val stops = trip.stops.mapIndexed { index, stop ->
        MapStop(stop.station.latitude, stop.station.longitude, stop.station.name, index == progress?.nextStop, index < (progress?.nextStop ?: 0))
    }
    return MapRoute(live.color, emptyList(), line(trip) ?: stops.map { listOf(it.y, it.x) }, stops)
}

@Composable
private fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).clip(CircleShape).background(color))
}

@Composable
private fun MapButton(onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, modifier = modifier.size(48.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 3.dp) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.MyLocation, "Go to my location", Modifier.size(22.dp)) }
    }
}

/** Line or route code in its colour, like the sign on the vehicle. */
@Composable
private fun RouteBadge(live: LiveVehicle) {
    Surface(shape = MaterialTheme.shapes.small, color = Color(live.color.toColorInt()), contentColor = Color(live.textColor.toColorInt())) {
        Text(
            live.code,
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            // Bus codes are short; a line name such as "Padang Besar" takes two rows.
            style = if (live.code.length > 6) MaterialTheme.typography.labelSmall else NumberText.Small,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OverviewPanel(tracker: TransitTracker, shown: List<LiveVehicle>, group: TransitGroup?, now: Long, onList: () -> Unit) {
    val view = tracker.view
    val visible = shown.count { view == null || view.contains(it.vehicle.latitude, it.vehicle.longitude) }
    val networks = TransitNetwork.entries.filter { tracker.isInView(it) && (group == null || it.group == group) }
    val states = networks.mapNotNull { tracker.networks[it] }
    val waiting = networks.any { tracker.networks[it]?.updatedAt == null && tracker.networks[it]?.error == null }
    val newest = states.mapNotNull { it.updatedAt }.maxOrNull()
    val error = states.firstNotNullOfOrNull { it.error }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                when {
                    visible > 0 -> "$visible ${if (visible == 1) "vehicle" else "vehicles"} on this map"
                    waiting -> "Finding vehicles…"
                    networks.isEmpty() -> "No live networks here"
                    else -> "No vehicles here right now"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                when {
                    visible == 0 && error != null -> error
                    visible > 0 && newest != null -> "Updated ${age(now, newest)} · tap one for details"
                    networks.isEmpty() -> "Open the list to jump to an area"
                    waiting -> "data.gov.my allows four requests a minute"
                    else -> "Services may have ended for today"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ActionButton("List", onList, tone = ActionTone.SECONDARY, icon = Icons.AutoMirrored.Filled.List)
    }
}

@Composable
private fun VehiclePanel(
    live: LiveVehicle,
    progress: TripProgress?,
    now: Long,
    me: Pair<Double, Double>?,
    following: Boolean,
    onFollow: () -> Unit,
    onStops: () -> Unit,
    onClose: () -> Unit,
) {
    val vehicle = live.vehicle
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.widthIn(max = 96.dp)) { RouteBadge(live) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(live.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(vehicle.network.label, live.name, vehicle.label.takeIf { live.trip != null && it.isNotEmpty() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close details") }
        }
        if (live.trip != null && progress != null) NextStop(live.trip, progress)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Metric("Speed", vehicle.speedKmh?.toString() ?: "–", Modifier.weight(1f), unit = if (vehicle.speedKmh != null) "km/h" else null)
            Metric("Position", if (vehicle.time > 0) age(now, vehicle.time * 1000) else "–", Modifier.weight(1f))
            if (me != null) {
                val km = distanceKm(me.first, me.second, vehicle.latitude, vehicle.longitude)
                Metric("From you", String.format(Locale.ROOT, if (km < 10) "%.1f" else "%.0f", km), Modifier.weight(1f), unit = "km")
            }
        }
        ActionRow {
            if (live.trip != null) ActionButton("All stops", onStops, Modifier.weight(1f), ActionTone.SECONDARY)
            ActionButton(
                if (following) "Following" else "Follow",
                onFollow,
                Modifier.weight(1f),
                if (following) ActionTone.PRIMARY else ActionTone.SECONDARY,
            )
        }
    }
}

@Composable
private fun NextStop(trip: TrainTrip, progress: TripProgress) {
    val next = progress.nextStop?.let { trip.stops[it] }
    val at = progress.atStop?.let { trip.stops[it] }
    if (next == null && at == null) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                when {
                    at != null && next != null -> "At ${at.station.name}, then"
                    next != null -> "Next stop"
                    else -> "Arrived at"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val stop = next ?: at!!
            Text("${stop.station.name}, due ${clockTime(stop.arrival)}", style = MaterialTheme.typography.titleSmall)
        }
        DelayBadge(progress.delayMinutes)
    }
}

/** The delay is worked out from position and timetable, so it is worded as an estimate. */
@Composable
private fun DelayBadge(minutes: Int?) {
    if (minutes == null) return
    val colors = extendedColors
    when {
        minutes > 15 -> StatusBadge("About ${duration(minutes)} late", colors.danger)
        minutes > 5 -> StatusBadge("About $minutes min late", colors.warning)
        minutes < -5 -> StatusBadge("About ${duration(abs(minutes))} early", colors.info)
        else -> StatusBadge("On time", colors.success)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopsSheet(live: LiveVehicle, progress: TripProgress?, onDismiss: () -> Unit) {
    val trip = live.trip ?: return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp)) {
            Text("${trip.origin.name} to ${trip.destination.name}", style = MaterialTheme.typography.titleLarge)
            Text(
                "Timetable of train ${trip.id}. Delays are not included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)) {
            items(trip.stops.size) { index ->
                val passed = index < (progress?.nextStop ?: 0) && index != progress?.atStop
                StopRow(trip.stops[index], Color(live.color.toColorInt()), passed, index == progress?.nextStop, index == progress?.atStop)
                if (index < trip.stops.lastIndex) RowDivider(Modifier.padding(start = 24.dp))
            }
        }
    }
}

@Composable
private fun StopRow(stop: StopTime, color: Color, passed: Boolean, next: Boolean, here: Boolean) {
    val ink = if (passed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(if (passed) MaterialTheme.colorScheme.outlineVariant else color)
        Spacer(Modifier.width(14.dp))
        Text(stop.station.name, Modifier.weight(1f), style = if (next || here) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, color = ink)
        if (next || here) {
            StatusBadge(if (here) "Here" else "Next", extendedColors.info, showDot = false)
            Spacer(Modifier.width(10.dp))
        }
        Text(clockTime(stop.arrival), style = NumberText.Small, color = ink)
    }
}

private enum class ListTab(val label: String) { VEHICLES("Vehicles"), AREAS("Areas") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListSheet(
    tracker: TransitTracker,
    vehicles: List<LiveVehicle>,
    me: Pair<Double, Double>?,
    now: Long,
    onOpen: (LiveVehicle) -> Unit,
    onArea: (TransitNetwork) -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(ListTab.VEHICLES) }
    var query by rememberSaveable { mutableStateOf("") }
    val center = me ?: tracker.view?.let { (it.south + it.north) / 2 to (it.west + it.east) / 2 }
    val found = remember(vehicles, query, center) {
        vehicles.filter { it.matches(query) }
            .map { it to center?.let { (lat, lon) -> distanceKm(lat, lon, it.vehicle.latitude, it.vehicle.longitude) } }
            .sortedBy { it.second ?: 0.0 }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            PillTabs(ListTab.entries, tab, { tab = it }, Modifier.fillMaxWidth(), label = { it.label })
            if (tab == ListTab.VEHICLES) SearchField(query, { query = it }, "Route, destination or number plate")
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 24.dp)) {
            if (tab == ListTab.AREAS) {
                items(TransitNetwork.entries, key = { it.id }) { network ->
                    val state = tracker.networks[network]
                    ListRow(
                        title = network.label,
                        subtitle = network.area,
                        onClick = { onArea(network) },
                        leading = { Dot(Color(network.group.color.toColorInt()), Modifier.padding(start = 4.dp)) },
                        trailing = {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(if (state?.updatedAt == null) "–" else state.vehicles.size.toString(), style = NumberText.Small)
                                Text(
                                    when {
                                        state?.error != null -> "Not available"
                                        state?.updatedAt == null -> "Not loaded yet"
                                        else -> age(now, state.updatedAt)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
            } else if (found.isEmpty()) {
                item { EmptyState(Icons.Filled.SearchOff, if (query.isBlank()) "No vehicles yet" else "Nothing matches “${query.trim()}”") }
            } else {
                items(found, key = { it.first.key }) { (live, km) ->
                    ListRow(
                        title = live.title,
                        subtitle = listOfNotNull(live.vehicle.network.label, live.name, live.vehicle.speedKmh?.let { "$it km/h" }).joinToString(" · "),
                        onClick = { onOpen(live) },
                        leading = { Box(Modifier.width(72.dp)) { RouteBadge(live) } },
                        trailing = km?.let {
                            { Text(String.format(Locale.ROOT, if (it < 10) "%.1f km" else "%.0f km", it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        },
                    )
                }
            }
        }
    }
}

private fun duration(minutes: Int): String = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"

private fun age(now: Long, then: Long): String {
    val seconds = ((now - then) / 1000).coerceAtLeast(0)
    return when {
        seconds < 60 -> "$seconds s ago"
        seconds < 3_600 -> "${seconds / 60} min ago"
        seconds < 86_400 -> "${seconds / 3_600} h ago"
        else -> "${seconds / 86_400} d ago"
    }
}

private fun hasLocation(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
private fun lastLocation(context: Context): Pair<Double, Double>? {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    return manager.getProviders(true)
        .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
        ?.let { it.latitude to it.longitude }
}
