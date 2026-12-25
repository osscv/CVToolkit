package cv.toolkit.device

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToLong

data class Satellite(val system: String, val number: Int, val strength: Float, val elevation: Float, val azimuth: Float, val isUsed: Boolean)

/** Follows the phone's position with every source it has. Use it on the main thread. */
@Stable
class LocationTracker(private val context: Context) {
    private val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val providers: List<String> = readOrNull { manager?.allProviders }.orEmpty()

    var location by mutableStateOf<Location?>(null)
        private set
    var address by mutableStateOf<String?>(null)
        private set
    var satellites by mutableStateOf<List<Satellite>>(emptyList())
        private set

    val hasGps: Boolean get() = LocationManager.GPS_PROVIDER in providers
    val hasNetwork: Boolean get() = LocationManager.NETWORK_PROVIDER in providers

    /** The sources that are turned on, as of the last [refreshSources]. */
    var activeSources by mutableStateOf<Set<String>>(emptySet())
        private set

    fun isLocationOn(): Boolean = manager != null && LocationManagerCompat.isLocationEnabled(manager)

    fun refreshSources() {
        activeSources = providers.filterTo(HashSet()) { provider -> readOrNull { manager?.isProviderEnabled(provider) } == true }
    }

    /** Runs until the caller is cancelled. Needs at least the approximate location permission. */
    @SuppressLint("MissingPermission")
    suspend fun track(): Nothing = coroutineScope {
        var lookup: Job? = null
        var lookedUp: Location? = null
        val listener = object : LocationListenerCompat {
            override fun onProviderEnabled(provider: String) = refreshSources()

            override fun onProviderDisabled(provider: String) = refreshSources()

            override fun onLocationChanged(location: Location) {
                val current = this@LocationTracker.location
                val isBetter = current == null || current.provider == location.provider ||
                    isBetterFix(current.accuracy, current.elapsedRealtimeNanos, location.accuracy, location.elapsedRealtimeNanos)
                if (!isBetter) return
                this@LocationTracker.location = location
                // The address only changes after some distance, and each lookup is a request.
                if (lookedUp?.let { it.distanceTo(location) < 50 } == true) return
                lookedUp = location
                lookup?.cancel()
                lookup = launch { address = addressAt(context, location.latitude, location.longitude) }
            }
        }
        val status = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                satellites = readSatellites(status)
            }
        }
        try {
            for (provider in providers.filter { it != LocationManager.PASSIVE_PROVIDER }) {
                // Without the precise permission the GPS source refuses, and the others go on.
                readOrNull { manager?.requestLocationUpdates(provider, 1_000L, 0f, listener, Looper.getMainLooper()) }
            }
            readOrNull { manager?.registerGnssStatusCallback(status, Handler(Looper.getMainLooper())) }
            awaitCancellation()
        } finally {
            readOrNull { manager?.removeUpdates(listener) }
            readOrNull { manager?.unregisterGnssStatusCallback(status) }
        }
    }
}

/** Between two sources the more exact one counts, unless it has been silent for ten seconds. */
internal fun isBetterFix(oldAccuracy: Float, oldNanos: Long, newAccuracy: Float, newNanos: Long): Boolean =
    newAccuracy <= oldAccuracy || newNanos - oldNanos > 10_000_000_000L

private fun readSatellites(status: GnssStatus): List<Satellite> = List(status.satelliteCount) { index ->
    Satellite(
        system = when (status.getConstellationType(index)) {
            GnssStatus.CONSTELLATION_GPS -> "GPS"
            GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
            GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
            GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
            GnssStatus.CONSTELLATION_QZSS -> "QZSS"
            GnssStatus.CONSTELLATION_SBAS -> "SBAS"
            GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
            else -> "Other"
        },
        number = status.getSvid(index),
        strength = status.getCn0DbHz(index),
        elevation = status.getElevationDegrees(index),
        azimuth = status.getAzimuthDegrees(index),
        isUsed = status.usedInFix(index),
    )
}.sortedByDescending { it.strength }

private suspend fun addressAt(context: Context, latitude: Double, longitude: Double): String? {
    if (!Geocoder.isPresent()) return null
    val geocoder = Geocoder(context, Locale.getDefault())
    val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        suspendCancellableCoroutine { waiting ->
            val listener = object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    if (waiting.isActive) waiting.resume(addresses.firstOrNull())
                }

                override fun onError(errorMessage: String?) {
                    if (waiting.isActive) waiting.resume(null)
                }
            }
            try {
                geocoder.getFromLocation(latitude, longitude, 1, listener)
            } catch (_: IllegalArgumentException) {
                waiting.resume(null)
            }
        }
    } else {
        @Suppress("DEPRECATION")
        withContext(Dispatchers.IO) { readOrNull { geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull() } }
    }
    return address?.let { found -> (0..found.maxAddressLineIndex).mapNotNull(found::getAddressLine).joinToString(", ") }?.ifBlank { null }
}

/** Always with a point, so maps and spreadsheets understand it in every language. */
fun coordinatesText(latitude: Double, longitude: Double): String = String.format(Locale.US, "%.6f, %.6f", latitude, longitude)

/** 3.139003 as "3° 08′ 20.4″ N". */
fun degreesText(value: Double, isLatitude: Boolean): String {
    val tenths = (abs(value) * 36_000).roundToLong()
    val side = if (isLatitude) (if (value < 0) "S" else "N") else (if (value < 0) "W" else "E")
    return String.format(Locale.US, "%d° %02d′ %04.1f″ %s", tenths / 36_000, tenths / 600 % 60, tenths % 600 / 10.0, side)
}
