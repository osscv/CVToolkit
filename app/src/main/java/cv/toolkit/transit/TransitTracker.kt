package cv.toolkit.transit

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cv.toolkit.data.HttpStatusException
import cv.toolkit.data.OpenData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Keeps to the limit of data.gov.my: four live-feed requests in any minute. */
class RequestBudget(private val limit: Int = 4, private val windowMs: Long = 60_000) {
    private val sent = ArrayDeque<Long>()
    private var blockedUntil = 0L

    @Synchronized
    fun left(now: Long): Int {
        while (sent.isNotEmpty() && now - sent.first() >= windowMs) sent.removeFirst()
        return if (now < blockedUntil) 0 else limit - sent.size
    }

    /** Milliseconds until a request may go out; 0 for right away. */
    @Synchronized
    fun waitMs(now: Long): Long {
        val free = if (left(now) > 0 || sent.isEmpty()) 0 else sent.first() + windowMs - now
        return max(free, blockedUntil - now).coerceAtLeast(0)
    }

    @Synchronized
    fun record(now: Long) { sent.addLast(now) }

    /** The service said "too many requests": pause everything for a full window. */
    @Synchronized
    fun block(now: Long) { blockedUntil = now + windowMs }
}

/**
 * How urgently a network needs new data; 1 or more means now. What the user is looking at is
 * refreshed every 30 seconds, as often as the operators publish; the rest every five minutes.
 */
internal fun urgency(ageMs: Long?, inView: Boolean): Double = when {
    ageMs == null -> if (inView) Double.MAX_VALUE else 2.5
    inView -> ageMs / 30_000.0
    else -> (ageMs / 300_000.0).coerceAtMost(2.5)
}

/** Next feed to ask for, or null when nothing is due. The last free request is kept for the visible area. */
internal fun nextNetwork(ages: Map<TransitNetwork, Long?>, inView: Set<TransitNetwork>, budgetLeft: Int): TransitNetwork? =
    ages.entries
        .filter { (network, _) -> budgetLeft > 0 && (network in inView || budgetLeft > 1) }
        .map { (network, age) -> network to urgency(age, network in inView) }
        .filter { it.second >= 1.0 }
        .maxByOrNull { it.second }?.first

data class NetworkState(
    val vehicles: List<TransitVehicle> = emptyList(),
    /** When the feed last answered, and when it was last asked. */
    val updatedAt: Long? = null,
    val askedAt: Long? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/** All live feeds as one. [run] keeps them fresh for as long as it is running. */
class TransitTracker(private val context: Context) {
    val networks = mutableStateMapOf<TransitNetwork, NetworkState>()

    var view by mutableStateOf<GeoBox?>(null)
        private set
    var timetable by mutableStateOf<Timetable?>(null)
        internal set
    var catalog by mutableStateOf<RouteCatalog?>(null)
        internal set

    private val trails = HashMap<String, ArrayDeque<Pair<Double, Double>>>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    val vehicles: List<TransitVehicle> get() = TransitNetwork.entries.flatMap { networks[it]?.vehicles.orEmpty() }

    fun trail(key: String): List<Pair<Double, Double>> = trails[key]?.toList().orEmpty()

    fun isInView(network: TransitNetwork): Boolean = view?.overlaps(network.box) ?: (network.group != TransitGroup.MYBAS)

    fun moveView(box: GeoBox) {
        view = box
        wake.trySend(Unit)
    }

    /** Marks what is on screen as due, within the request limit. */
    fun refresh() {
        TransitNetwork.entries.filter(::isInView).forEach { network ->
            networks[network]?.let { networks[network] = it.copy(askedAt = null) }
        }
        wake.trySend(Unit)
    }

    suspend fun loadStatic() {
        if (catalog == null) catalog = withContext(Dispatchers.IO) { runCatching { RouteCatalog.load(context) }.getOrNull() }
        if (timetable == null) timetable = loadTimetable()
    }

    suspend fun run() {
        while (true) {
            val now = System.currentTimeMillis()
            val inView = TransitNetwork.entries.filter(::isInView).toSet()
            val ages = TransitNetwork.entries.associateWith { network -> networks[network]?.askedAt?.let { now - it } }
            val next = nextNetwork(ages, inView, budget.left(now))
            if (next != null) {
                budget.record(now)
                load(next, now)
            } else {
                val wait = max(budget.waitMs(now), 1_000)
                withTimeoutOrNull(wait) { wake.receive() }
            }
        }
    }

    private suspend fun load(network: TransitNetwork, now: Long) {
        val before = networks[network] ?: NetworkState()
        networks[network] = before.copy(loading = true, askedAt = now)
        try {
            val found = OpenData.fetch(Request.Builder().url(FEEDS + network.path).build()) { parseVehicles(network, it.body.bytes()) }
            found.forEach { vehicle ->
                val trail = trails.getOrPut(vehicle.key) { ArrayDeque() }
                val point = vehicle.latitude to vehicle.longitude
                if (trail.lastOrNull() != point) trail.addLast(point)
                if (trail.size > MAX_TRAIL) trail.removeFirst()
            }
            networks[network] = NetworkState(found, System.currentTimeMillis(), now)
        } catch (e: CancellationException) {
            networks[network] = before
            throw e
        } catch (e: Exception) {
            if (e is HttpStatusException && e.code == 429) budget.block(System.currentTimeMillis())
            networks[network] = before.copy(loading = false, askedAt = now, error = OpenData.describe(e))
        }
    }

    /** The timetable changes at most once a day, so a day's copy is kept on the phone. */
    private suspend fun loadTimetable(): Timetable? {
        val folder = File(context.cacheDir, "transit").apply { mkdirs() }
        val today = File(folder, SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date()) + ".zip")
        val saved = withContext(Dispatchers.IO) { folder.listFiles()?.sortedByDescending { it.name }.orEmpty() }
        if (today !in saved) {
            try {
                val bytes = OpenData.fetch(Request.Builder().url(TIMETABLE).build()) { it.body.bytes() }
                return withContext(Dispatchers.IO) {
                    Timetable.read(bytes.inputStream()).takeIf { it.size > 0 }?.also {
                        today.writeBytes(bytes)
                        saved.forEach(File::delete)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An older copy is still better than none.
            }
        }
        return withContext(Dispatchers.IO) {
            saved.firstNotNullOfOrNull { file -> runCatching { Timetable.read(file.inputStream()) }.getOrNull()?.takeIf { it.size > 0 } }
        }
    }

    private companion object {
        const val FEEDS = "https://api.data.gov.my/gtfs-realtime/vehicle-position/"
        const val TIMETABLE = "https://api.data.gov.my/gtfs-static/ktmb/"
        const val MAX_TRAIL = 100

        /** Shared, so that leaving and reopening the map does not reset the count. */
        val budget = RequestBudget()
    }
}
