package cv.toolkit.transit

import com.google.transit.realtime.GtfsRealtime
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Kinds of service, as offered in the map's filter. Colours are for map markers with white text. */
enum class TransitGroup(val label: String, val color: String) {
    TRAIN("Trains", "#3A6DB3"),
    RAPID("Rapid bus", "#1D64D8"),
    FEEDER("MRT feeder", "#0B7A60"),
    MYBAS("myBAS", "#C2510C"),
}

/** Area on the map, in degrees. */
data class GeoBox(val south: Double, val west: Double, val north: Double, val east: Double) {
    fun overlaps(other: GeoBox) = south <= other.north && north >= other.south && west <= other.east && east >= other.west
    fun contains(latitude: Double, longitude: Double) = latitude in south..north && longitude in west..east
}

/**
 * Live vehicle feeds published on data.gov.my. [id] is also the key in transit_routes.json.
 * Kuantan is announced there too, but its feed does not exist (HTTP 404).
 */
enum class TransitNetwork(val id: String, val label: String, val area: String, val path: String, val group: TransitGroup, val box: GeoBox) {
    KTMB("ktmb", "KTMB", "Peninsular Malaysia", "ktmb/", TransitGroup.TRAIN, GeoBox(1.45, 100.24, 6.67, 103.78)),
    RAPID_KL("rapid-kl", "Rapid KL", "Klang Valley", "prasarana/?category=rapid-bus-kl", TransitGroup.RAPID, GeoBox(2.837, 101.428, 3.263, 101.843)),
    MRT_FEEDER("mrt-feeder", "MRT feeder", "Klang Valley", "prasarana/?category=rapid-bus-mrtfeeder", TransitGroup.FEEDER, GeoBox(2.917, 101.492, 3.261, 101.811)),
    RAPID_PENANG("rapid-penang", "Rapid Penang", "Penang", "prasarana/?category=rapid-bus-penang", TransitGroup.RAPID, GeoBox(5.22, 100.205, 5.568, 100.51)),
    JOHOR("mybas-johor", "myBAS Johor Bahru", "Johor", "mybas-johor/", TransitGroup.MYBAS, GeoBox(1.37, 103.423, 1.691, 103.946)),
    MELAKA("mybas-melaka", "myBAS Melaka", "Melaka", "mybas-melaka/", TransitGroup.MYBAS, GeoBox(2.195, 102.133, 2.463, 102.51)),
    SEREMBAN_A("mybas-seremban-a", "myBAS Seremban A", "Negeri Sembilan", "mybas-seremban-a/", TransitGroup.MYBAS, GeoBox(2.479, 101.757, 2.845, 102.213)),
    SEREMBAN_B("mybas-seremban-b", "myBAS Seremban B", "Negeri Sembilan", "mybas-seremban-b/", TransitGroup.MYBAS, GeoBox(2.425, 101.765, 3.003, 102.373)),
    IPOH("mybas-ipoh", "myBAS Ipoh", "Perak", "mybas-ipoh/", TransitGroup.MYBAS, GeoBox(4.097, 100.948, 4.834, 101.251)),
    ALOR_SETAR("mybas-alor-setar", "myBAS Alor Setar", "Kedah", "mybas-alor-setar/", TransitGroup.MYBAS, GeoBox(5.582, 100.301, 6.262, 100.597)),
    KANGAR("mybas-kangar", "myBAS Kangar", "Perlis", "mybas-kangar/", TransitGroup.MYBAS, GeoBox(6.134, 100.135, 6.657, 100.429)),
    KOTA_BHARU("mybas-kota-bharu", "myBAS Kota Bharu", "Kelantan", "mybas-kota-bharu/", TransitGroup.MYBAS, GeoBox(5.295, 101.868, 6.199, 102.563)),
    KUALA_TERENGGANU("mybas-kuala-terengganu", "myBAS Kuala Terengganu", "Terengganu", "mybas-kuala-terengganu/", TransitGroup.MYBAS, GeoBox(5.073, 102.981, 5.513, 103.196)),
    KUCHING("mybas-kuching", "myBAS Kuching", "Sarawak", "mybas-kuching/", TransitGroup.MYBAS, GeoBox(1.188, 110.196, 1.645, 110.562)),
}

data class TransitVehicle(
    val network: TransitNetwork,
    val id: String,
    val label: String,
    val routeCode: String,
    val tripId: String,
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Int?,
    val bearing: Float?,
    /** When the vehicle reported this position, in seconds since 1970. */
    val time: Long,
) {
    val key: String = "${network.id}/${id.ifEmpty { tripId }}"
}

/** Reads a GTFS Realtime feed. The operators send speed in km/h, although the standard says m/s. */
fun parseVehicles(network: TransitNetwork, bytes: ByteArray): List<TransitVehicle> {
    val entities = GtfsRealtime.FeedMessage.parseFrom(bytes).entityList.filter { it.hasVehicle() && it.vehicle.hasPosition() }
    // Some operators fill in 0 for every vehicle: that means "not measured".
    val hasSpeed = entities.any { it.vehicle.position.speed > 0f }
    return entities.mapNotNull { entity ->
        val vehicle = entity.vehicle
        val position = vehicle.position
        if (position.latitude == 0f && position.longitude == 0f) return@mapNotNull null
        TransitVehicle(
            network = network,
            id = vehicle.vehicle.id.trim().ifEmpty { vehicle.vehicle.licensePlate.trim() },
            label = vehicle.vehicle.label.trim().ifEmpty { vehicle.vehicle.licensePlate.trim() }.ifEmpty { vehicle.vehicle.id.trim() },
            routeCode = vehicle.trip.routeId.trim(),
            tripId = vehicle.trip.tripId.trim(),
            latitude = position.latitude.toDouble(),
            longitude = position.longitude.toDouble(),
            speedKmh = if (hasSpeed && position.hasSpeed()) position.speed.roundToInt().takeIf { it in 0..200 } else null,
            bearing = position.bearing.takeIf { it > 0f && it <= 360f },
            time = vehicle.timestamp,
        )
    }.filter { it.id.isNotEmpty() || it.tripId.isNotEmpty() }.distinctBy { it.key }
}

fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    return 2 * 6371.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
}
