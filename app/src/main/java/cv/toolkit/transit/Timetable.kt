package cv.toolkit.transit

import java.io.InputStream
import java.util.PriorityQueue
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val DAY = 24 * 60 * 60
private const val MALAYSIA_OFFSET = 8 * 60 * 60

class Station(val id: String, val name: String, val latitude: Double, val longitude: Double)

/** Times are seconds after midnight of the day the train set off, so they can pass 24 hours. */
class StopTime(val station: Station, val arrival: Int, val departure: Int)

class TrainLine(val code: String, val name: String, val color: String, val textColor: String)

class TrainTrip(val id: String, val line: TrainLine, val stops: List<StopTime>) {
    val origin: Station get() = stops.first().station
    val destination: Station get() = stops.last().station
}

/** Where a train is on its trip. [delayMinutes] is an estimate, null when the position doesn't fit the timetable. */
class TripProgress(val nextStop: Int?, val atStop: Int?, val delayMinutes: Int?)

/** The KTMB timetable, which adds to the live feed what it lacks: line, destination, stops and times. */
class Timetable private constructor(private val trips: Map<String, TrainTrip>) {

    fun trip(id: String): TrainTrip? = trips[id]

    val size: Int get() = trips.size

    private val neighbours: Map<Station, Set<Station>> by lazy {
        val map = HashMap<Station, MutableSet<Station>>()
        trips.values.forEach { trip ->
            trip.stops.zipWithNext { a, b ->
                map.getOrPut(a.station) { HashSet() }.add(b.station)
                map.getOrPut(b.station) { HashSet() }.add(a.station)
            }
        }
        map
    }

    private val tracks = HashMap<Pair<Station, Station>, List<Station>>()

    /**
     * Stations a train passes between two stops. Expresses skip most stations; following the
     * ones where local trains stop gives a line that stays close to the real track. Squaring
     * the distances makes many short hops cheaper than one long jump.
     */
    fun track(from: Station, to: Station): List<Station> = synchronized(tracks) {
        tracks.getOrPut(from to to) {
            val cost = hashMapOf(from to 0.0)
            val previous = HashMap<Station, Station>()
            val queue = PriorityQueue<Pair<Station, Double>>(compareBy { it.second })
            queue.add(from to 0.0)
            while (queue.isNotEmpty()) {
                val (station, soFar) = queue.poll() ?: break
                if (station === to) break
                if (soFar > (cost[station] ?: Double.MAX_VALUE)) continue
                neighbours[station].orEmpty().forEach { next ->
                    val hop = distanceKm(station.latitude, station.longitude, next.latitude, next.longitude)
                    val total = soFar + hop * hop
                    if (total < (cost[next] ?: Double.MAX_VALUE)) {
                        cost[next] = total
                        previous[next] = station
                        queue.add(next to total)
                    }
                }
            }
            if (to !in previous) listOf(from, to) else generateSequence(to) { previous[it] }.toList().asReversed()
        }
    }

    fun line(trip: TrainTrip): List<Station> =
        trip.stops.zipWithNext { a, b -> track(a.station, b.station) }.flatten().ifEmpty { trip.stops.map { it.station } }

    /** Finds the closest point of the trip and compares its scheduled time with [time]. */
    fun progress(trip: TrainTrip, latitude: Double, longitude: Double, time: Long): TripProgress {
        val stops = trip.stops
        val clock = ((time + MALAYSIA_OFFSET) % DAY).toInt()

        val nearest = stops.indices.minByOrNull { distanceKm(latitude, longitude, stops[it].station.latitude, stops[it].station.longitude) }
        if (nearest != null && distanceKm(latitude, longitude, stops[nearest].station.latitude, stops[nearest].station.longitude) < 0.4) {
            val stop = stops[nearest]
            val delay = listOf(clock, clock + DAY).map {
                when {
                    it < stop.arrival -> it - stop.arrival
                    it > stop.departure -> it - stop.departure
                    else -> 0
                }
            }.minBy { abs(it) }
            return TripProgress((nearest + 1).takeIf { it <= stops.lastIndex }, nearest, minutes(delay))
        }

        var bestDistance = Double.MAX_VALUE
        var bestIndex = 0
        var bestShare = 0.0
        for (i in 0 until stops.lastIndex) {
            val (distance, share) = project(track(stops[i].station, stops[i + 1].station), latitude, longitude)
            if (distance < bestDistance) {
                bestDistance = distance
                bestIndex = i
                bestShare = share
            }
        }
        if (bestDistance > MAX_OFF_LINE_KM) return TripProgress(null, null, null)
        val from = stops[bestIndex].departure
        val scheduled = from + ((stops[bestIndex + 1].arrival - from) * bestShare).roundToInt()
        val delay = listOf(clock - scheduled, clock + DAY - scheduled).minBy { abs(it) }
        return TripProgress(bestIndex + 1, null, minutes(delay))
    }

    /** More than four hours off means the train runs under another day's number. */
    private fun minutes(seconds: Int): Int? = (seconds / 60.0).roundToInt().takeIf { abs(it) <= 240 }

    companion object {
        private const val MAX_OFF_LINE_KM = 6.0

        /** Distance in km from a point to a path, and how far along the path the closest point is (0 to 1). */
        internal fun project(path: List<Station>, latitude: Double, longitude: Double): Pair<Double, Double> {
            val kx = 111.32 * cos(Math.toRadians(latitude))
            val ky = 110.57
            val points = path.map { (it.longitude - longitude) * kx to (it.latitude - latitude) * ky }
            var best = Double.MAX_VALUE
            var bestAlong = 0.0
            var along = 0.0
            points.zipWithNext { (ax, ay), (bx, by) ->
                val dx = bx - ax
                val dy = by - ay
                val length = hypot(dx, dy)
                val share = if (length == 0.0) 0.0 else (-(ax * dx + ay * dy) / (length * length)).coerceIn(0.0, 1.0)
                val distance = hypot(ax + share * dx, ay + share * dy)
                if (distance < best) {
                    best = distance
                    bestAlong = along + share * length
                }
                along += length
            }
            return best to if (along == 0.0) 0.0 else bestAlong / along
        }

        fun read(zip: InputStream): Timetable {
            val files = HashMap<String, List<Map<String, String>>>()
            ZipInputStream(zip).use { archive ->
                generateSequence { archive.nextEntry }.forEach { entry ->
                    if (entry.name in setOf("routes.txt", "stops.txt", "stop_times.txt", "trips.txt")) {
                        files[entry.name] = parseCsv(archive.readBytes().decodeToString())
                    }
                }
            }
            val lines = files["routes.txt"].orEmpty().associate {
                it.getValue("route_id") to TrainLine(
                    code = it["route_short_name"].orEmpty().ifEmpty { it.getValue("route_id") },
                    name = it["route_long_name"].orEmpty(),
                    color = "#" + it["route_color"].orEmpty().ifEmpty { "0A3D7A" },
                    textColor = "#" + it["route_text_color"].orEmpty().ifEmpty { "FFFFFF" },
                )
            }
            val stations = files["stops.txt"].orEmpty().mapNotNull {
                val latitude = it["stop_lat"]?.toDoubleOrNull() ?: return@mapNotNull null
                val longitude = it["stop_lon"]?.toDoubleOrNull() ?: return@mapNotNull null
                Station(it.getValue("stop_id"), stationName(it["stop_name"].orEmpty()), latitude, longitude)
            }.associateBy { it.id }
            val stops = files["stop_times.txt"].orEmpty().groupBy { it.getValue("trip_id") }
            return Timetable(
                files["trips.txt"].orEmpty().mapNotNull { row ->
                    val id = row.getValue("trip_id")
                    val line = lines[row["route_id"]] ?: return@mapNotNull null
                    val times = stops[id].orEmpty().sortedBy { it["stop_sequence"]?.toIntOrNull() ?: 0 }.mapNotNull {
                        val station = stations[it["stop_id"]] ?: return@mapNotNull null
                        val arrival = seconds(it["arrival_time"]) ?: seconds(it["departure_time"]) ?: return@mapNotNull null
                        StopTime(station, arrival, seconds(it["departure_time"]) ?: arrival)
                    }
                    if (times.size < 2) null else TrainTrip(id, line, times)
                }.associateBy { it.id },
            )
        }

        private fun seconds(text: String?): Int? {
            val parts = text?.trim()?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
            return if (parts.size == 3) parts[0] * 3600 + parts[1] * 60 + parts[2] else null
        }
    }
}

/** Clock time of a timetable entry, such as 25:56 as "01:56". */
fun clockTime(seconds: Int): String {
    val minutes = seconds / 60
    return "%02d:%02d".format(java.util.Locale.ROOT, minutes / 60 % 24, minutes % 60)
}

/** "BATU CAVES" as "Batu Caves"; short forms such as KL and JB stay. */
internal fun stationName(text: String): String =
    text.trim().split(Regex("\\s+")).joinToString(" ") { word ->
        if (word in setOf("KL", "JB", "UKM", "UTM", "(KL)")) word
        else word.lowercase().replace(Regex("(^|[/(\\-])([a-z])")) { it.groupValues[1] + it.groupValues[2].uppercase() }
    }

/** Rows of a GTFS table by column name. Handles quoted fields. */
internal fun parseCsv(text: String): List<Map<String, String>> {
    val rows = text.removePrefix("\uFEFF").lineSequence().filter { it.isNotBlank() }.map { line ->
        val fields = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { fields.add(field.toString()); field.clear() }
                else -> field.append(c)
            }
            i++
        }
        fields.add(field.toString())
        fields
    }.toList()
    val header = rows.firstOrNull()?.map { it.trim() } ?: return emptyList()
    return rows.drop(1).map { row -> header.mapIndexed { index, name -> name to row.getOrElse(index) { "" } }.toMap() }
}
