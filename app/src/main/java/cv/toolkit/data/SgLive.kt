package cv.toolkit.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import cv.toolkit.transit.distanceKm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt

private const val SG_LIVE = "https://api-open.data.gov.sg/v2/real-time/api"

/**
 * Answer of one of data.gov.sg's real-time services. The app's key and the phone each have their
 * own allowance, so when the key's is used up the same request goes out once more without it.
 */
suspend fun singaporeLive(path: String, key: String?, refresh: Boolean): JsonObject {
    val url = if (path.startsWith("https://")) path else "$SG_LIVE/$path"
    val body = try {
        OpenData.text(url, refresh, maxAgeMinutes = 2, headers = if (key == null) emptyMap() else mapOf("x-api-key" to key))
    } catch (e: HttpStatusException) {
        if (e.code != 429 || key == null) throw e
        OpenData.text(url, refresh, maxAgeMinutes = 2)
    }
    return withContext(Dispatchers.Default) { JsonParser.parseString(body) as? JsonObject } ?: throw UnreadableTableException()
}

/** Runs several loads at once. A part that fails is null; only when all of them fail is it an error. */
suspend fun <T : Any> loadParts(vararg parts: suspend () -> T): List<T?> = coroutineScope {
    val results = parts.map { part ->
        async {
            try {
                Result.success(part())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure<T>(e)
            }
        }
    }.awaitAll()
    if (results.all { it.isFailure }) throw results.firstNotNullOf { it.exceptionOrNull() }
    results.map { it.getOrNull() }
}

private fun JsonObject.number(name: String): Double? = get(name).toNumber()

private fun JsonElement?.toNumber(): Double? =
    this?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

private fun JsonObject.latest(list: String): JsonObject? = child("data")?.children(list)?.firstOrNull()

/** "2026-12-25T14:45:49+08:00" → "25 Dec 2026, 14:45". */
fun dateAndTime(iso: String?): String? =
    if (iso == null || iso.length < 16) null else "${dayLabel(iso)}, ${iso.substring(11, 16)}"

/** The time alone today, with the date on other days. Singapore and Malaysia share a time zone. */
fun singaporeTime(iso: String?, now: String = malaysiaNow()): String? =
    if (iso != null && iso.length >= 16 && iso.take(10) == now.take(10)) iso.substring(11, 16) else dateAndTime(iso)

// ─── Bands ──────────────────────────────────────────────────────────────────

/** How worried to be, whatever the scale: decides the colour next to the words. */
enum class Concern { NONE, SOME, HIGH, SEVERE }

data class Band(val name: String, val concern: Concern, val advice: String = "")

/** Pollutant Standards Index, 24-hour, in the National Environment Agency's bands. */
fun psiBand(psi: Double): Band = when {
    psi <= 50 -> Band("Good", Concern.NONE, "Fine for normal activities outside.")
    psi <= 100 -> Band("Moderate", Concern.SOME, "Fine for normal activities outside.")
    psi <= 200 -> Band("Unhealthy", Concern.HIGH, "Cut down on long or strenuous activity outside.")
    psi <= 300 -> Band("Very unhealthy", Concern.SEVERE, "Avoid long or strenuous activity outside.")
    else -> Band("Hazardous", Concern.SEVERE, "Stay indoors as much as you can.")
}

/** One-hour PM2.5 in µg/m³, in the National Environment Agency's bands. */
fun pm25Band(value: Double): Band = when {
    value <= 55 -> Band("Normal", Concern.NONE, "Fine for normal activities outside.")
    value <= 150 -> Band("Elevated", Concern.SOME, "Take it easier outside if you feel unwell.")
    value <= 250 -> Band("High", Concern.HIGH, "Cut down on strenuous activity outside.")
    else -> Band("Very high", Concern.SEVERE, "Avoid strenuous activity outside.")
}

fun uvBand(index: Double): Band = when {
    index < 3 -> Band("Low", Concern.NONE, "No protection needed for most people.")
    index < 6 -> Band("Moderate", Concern.SOME, "Use sunscreen and look for shade around midday.")
    index < 8 -> Band("High", Concern.HIGH, "Wear a hat and sunscreen, and look for shade.")
    index < 11 -> Band("Very high", Concern.SEVERE, "Cover up and stay out of the midday sun.")
    else -> Band("Extreme", Concern.SEVERE, "Avoid being outside around midday.")
}

/** Heat stress from the wet-bulb globe temperature, as the Meteorological Service Singapore grades it. */
fun heatBand(wbgt: Double): Band = when {
    wbgt < 31 -> Band("Low", Concern.NONE, "Fine for normal activities outside.")
    wbgt < 33 -> Band("Moderate", Concern.HIGH, "Take breaks in the shade and drink more often.")
    else -> Band("High", Concern.SEVERE, "Cut down on activity outside, rest in the shade and drink often.")
}

// ─── Regions ────────────────────────────────────────────────────────────────

/** The five regions Singapore's forecasts and air readings use, with the label points the agency gives them. */
enum class SgRegion(val label: String, val latitude: Double, val longitude: Double) {
    CENTRAL("Central", 1.35735, 103.82),
    NORTH("North", 1.41803, 103.82),
    SOUTH("South", 1.29587, 103.82),
    EAST("East", 1.35735, 103.94),
    WEST("West", 1.35735, 103.70),
    ;

    val key get() = name.lowercase(Locale.US)

    /** As in "in the north". */
    val place get() = if (this == CENTRAL) "centre" else key
}

data class SgPlace(val latitude: Double, val longitude: Double)

private fun placeOf(location: JsonObject?): SgPlace? {
    val latitude = location?.number("latitude") ?: return null
    return SgPlace(latitude, location.number("longitude") ?: return null)
}

/** Squared distance in degrees, good enough to rank places a few kilometres apart. */
private fun distance(latitude: Double, longitude: Double, place: SgPlace): Double {
    val north = latitude - place.latitude
    val east = (longitude - place.longitude) * cos(Math.toRadians(latitude))
    return north * north + east * east
}

fun regionOf(latitude: Double, longitude: Double): SgRegion =
    SgRegion.entries.minBy { distance(latitude, longitude, SgPlace(it.latitude, it.longitude)) }

/** Name of the closest of [areas], for things that only come with coordinates. */
fun nearestArea(place: SgPlace, areas: Map<String, SgPlace>): String? =
    areas.minByOrNull { distance(place.latitude, place.longitude, it.value) }?.key

// ─── Air quality ────────────────────────────────────────────────────────────

/** Readings by pollutant and region. A region without a reading is left out. */
data class AirReadings(val time: String?, val values: Map<String, Map<SgRegion, Double>>) {
    fun of(reading: String): Map<SgRegion, Double> = values[reading].orEmpty()
}

fun readAir(root: JsonObject): AirReadings {
    val item = root.latest("items")
    val readings = item?.child("readings")?.entrySet().orEmpty().mapNotNull { (name, regions) ->
        val values = SgRegion.entries.mapNotNull { region -> (regions as? JsonObject)?.number(region.key)?.let { region to it } }
        if (values.isEmpty()) null else name to values.toMap()
    }
    return AirReadings(item?.text("timestamp"), readings.toMap())
}

data class HourValue(val time: String, val value: Double)

/** Hourly UV index of the day, earliest first. The service lists the latest first. */
fun readUv(root: JsonObject): List<HourValue> =
    root.latest("records")?.children("index").orEmpty()
        .mapNotNull { hour -> hour.number("value")?.let { HourValue(hour.text("hour") ?: return@mapNotNull null, it) } }
        .sortedBy { it.time }

// ─── Weather stations ───────────────────────────────────────────────────────

data class StationValue(val id: String, val name: String, val value: Double)

data class StationReadings(val time: String?, val stations: List<StationValue>) {
    val average: Double? get() = if (stations.isEmpty()) null else stations.sumOf { it.value } / stations.size
}

/** Latest reading of each station. Stations that sent nothing are left out. */
fun readStations(root: JsonObject): StationReadings {
    val data = root.child("data")
    val names = data?.children("stations").orEmpty().mapNotNull { station -> station.text("id")?.let { it to (station.text("name") ?: it) } }.toMap()
    val reading = data?.children("readings")?.firstOrNull()
    val values = reading?.children("data").orEmpty().mapNotNull { item ->
        val id = item.text("stationId") ?: return@mapNotNull null
        StationValue(id, names[id] ?: id, item.number("value") ?: return@mapNotNull null)
    }
    return StationReadings(reading?.text("timestamp"), values)
}

private val CompassPoints = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")

fun compassPoint(degrees: Double): String = CompassPoints[(degrees / 22.5).roundToInt().mod(16)]

/** Wind speeds arrive in knots, which few people read. */
fun knotsToKmh(knots: Double): Double = knots * 1.852

// ─── Heat stress ────────────────────────────────────────────────────────────

data class HeatStation(val name: String, val town: String?, val wbgt: Double)

data class HeatReadings(val time: String?, val stations: List<HeatStation>)

fun readHeat(root: JsonObject): HeatReadings {
    val record = root.latest("records")
    val stations = record?.child("item")?.children("readings").orEmpty().mapNotNull { reading ->
        val station = reading.child("station")
        HeatStation(
            name = station?.text("name") ?: return@mapNotNull null,
            town = station.text("townCenter"),
            wbgt = reading.number("wbgt") ?: return@mapNotNull null,
        )
    }
    return HeatReadings(record?.text("datetime"), stations.sortedByDescending { it.wbgt })
}

// ─── Lightning ──────────────────────────────────────────────────────────────

data class Strike(val place: SgPlace, val toGround: Boolean, val time: String)

data class Strikes(val time: String?, val list: List<Strike>) {
    val toGround: Int get() = list.count { it.toGround }
}

/** Where a place lies seen from the middle of the island: "42 km east of central Singapore". */
fun placeFromCentre(place: SgPlace): String {
    val centre = SgRegion.CENTRAL
    val away = distanceKm(centre.latitude, centre.longitude, place.latitude, place.longitude)
    if (away < 1) return "Central Singapore"
    val north = place.latitude - centre.latitude
    val east = (place.longitude - centre.longitude) * cos(Math.toRadians(centre.latitude))
    val direction = CompassNames[(Math.toDegrees(atan2(east, north)) / 45).roundToInt().mod(8)]
    return "${away.roundToInt()} km $direction of central Singapore"
}

private val CompassNames = listOf("north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest")

fun readStrikes(root: JsonObject): Strikes {
    val records = root.child("data")?.children("records").orEmpty()
    val strikes = records.flatMap { it.child("item")?.children("readings").orEmpty() }.mapNotNull { reading ->
        val place = placeOf(reading.child("location")) ?: return@mapNotNull null
        Strike(place, reading.text("type") == "G", reading.text("datetime").orEmpty())
    }
    return Strikes(records.firstOrNull()?.text("datetime"), strikes.distinct().sortedByDescending { it.time })
}

// ─── Flood alerts ───────────────────────────────────────────────────────────

data class FloodAlert(
    val identifier: String,
    val issued: String?,
    val headline: String,
    val area: String?,
    val description: String?,
    val instruction: String?,
    val severity: String?,
    val urgency: String?,
    val certainty: String?,
    val sender: String?,
    val place: SgPlace?,
)

data class FloodAlerts(val time: String?, val active: List<FloodAlert>)

/**
 * Flood alerts still in force. The service sends its last 25 messages, newest first; an alert
 * stands until a later "Cancel" message names it, and the same alert can come more than once.
 */
fun readFloods(root: JsonObject): FloodAlerts {
    val records = root.child("data")?.children("records").orEmpty()
    val items = records.mapNotNull { record -> record.child("item")?.let { record to it } }
    val cancelled = items.filter { (_, item) -> item.text("msgType").equals("Cancel", ignoreCase = true) }
        .mapNotNull { (_, item) -> item.text("references") }
    val active = items.filterNot { (_, item) -> item.text("msgType").equals("Cancel", ignoreCase = true) }.flatMap { (record, item) ->
        val identifier = item.text("identifier").orEmpty()
        if (identifier.isNotEmpty() && cancelled.any { identifier in it }) return@flatMap emptyList<FloodAlert>()
        item.children("readings").mapNotNull { floodAlert(it, identifier, record.text("datetime")) }
    }
    return FloodAlerts(records.firstOrNull()?.text("datetime"), active.distinctBy { listOf(it.identifier, it.area, it.headline) })
}

private fun floodAlert(reading: JsonObject, identifier: String, issued: String?): FloodAlert? {
    val area = reading.child("area")
    val circle = (area?.get("circle") as? JsonArray)?.map { it.toNumber() }.orEmpty()
    val latitude = circle.getOrNull(0)
    val longitude = circle.getOrNull(1)
    val headline = reading.text("headline") ?: reading.text("event") ?: reading.text("description") ?: return null
    return FloodAlert(
        identifier = identifier,
        issued = issued,
        headline = headline,
        area = area?.text("areaDesc"),
        description = reading.text("description")?.takeIf { it != headline },
        instruction = reading.text("instruction"),
        severity = reading.text("severity"),
        urgency = reading.text("urgency"),
        certainty = reading.text("certainty"),
        sender = reading.text("senderName"),
        place = if (latitude != null && longitude != null) SgPlace(latitude, longitude) else null,
    )
}

fun severityConcern(severity: String?): Concern = when (severity?.lowercase(Locale.US)) {
    "extreme", "severe" -> Concern.SEVERE
    "moderate" -> Concern.HIGH
    else -> Concern.SOME
}

// ─── Forecasts ──────────────────────────────────────────────────────────────

data class ValueRange(val low: Double, val high: Double)

private fun rangeOf(range: JsonObject?): ValueRange? {
    val low = range?.number("low") ?: return null
    return ValueRange(low, range.number("high") ?: return null)
}

data class DayForecast(
    val summary: String,
    val temperature: ValueRange?,
    val humidity: ValueRange?,
    val wind: ValueRange?,
    val windDirection: String?,
    val period: String?,
    val time: String?,
)

data class PeriodForecast(val period: String, val regions: Map<SgRegion, String>)

data class OutlookDay(val day: String, val date: String?, val summary: String, val temperature: ValueRange?, val wind: ValueRange?, val windDirection: String?)

data class AreaForecasts(val period: String?, val time: String?, val areas: List<Pair<String, String>>, val places: Map<String, SgPlace>)

fun readDayForecast(root: JsonObject): DayForecast? {
    val record = root.latest("records") ?: return null
    val general = record.child("general") ?: return null
    return DayForecast(
        summary = general.child("forecast")?.text("text") ?: return null,
        temperature = rangeOf(general.child("temperature")),
        humidity = rangeOf(general.child("relativeHumidity")),
        wind = rangeOf(general.child("wind")?.child("speed")),
        windDirection = general.child("wind")?.text("direction"),
        period = general.child("validPeriod")?.text("text"),
        time = record.text("updatedTimestamp"),
    )
}

fun readPeriods(root: JsonObject): List<PeriodForecast> = root.latest("records")?.children("periods").orEmpty().mapNotNull { period ->
    val regions = SgRegion.entries.mapNotNull { region -> period.child("regions")?.child(region.key)?.text("text")?.let { region to it } }
    val name = period.child("timePeriod")?.text("text")
    if (name == null || regions.isEmpty()) null else PeriodForecast(name, regions.toMap())
}

fun readOutlook(root: JsonObject): List<OutlookDay> = root.latest("records")?.children("forecasts").orEmpty().mapNotNull { day ->
    val forecast = day.child("forecast")
    OutlookDay(
        day = day.text("day") ?: return@mapNotNull null,
        date = day.text("timestamp"),
        summary = forecast?.text("summary") ?: forecast?.text("text") ?: return@mapNotNull null,
        temperature = rangeOf(day.child("temperature")),
        wind = rangeOf(day.child("wind")?.child("speed")),
        windDirection = day.child("wind")?.text("direction"),
    )
}

/** The next two hours, town by town. */
fun readAreas(root: JsonObject): AreaForecasts {
    val data = root.child("data")
    val places = data?.children("area_metadata").orEmpty().mapNotNull { area ->
        val place = placeOf(area.child("label_location")) ?: return@mapNotNull null
        area.text("name")?.let { it to place }
    }.toMap()
    val item = root.latest("items") ?: root.latest("records")
    val areas = item?.children("forecasts").orEmpty().mapNotNull { area ->
        area.text("area")?.let { it to (area.text("forecast") ?: return@mapNotNull null) }
    }
    return AreaForecasts(item?.child("valid_period")?.text("text"), item?.text("update_timestamp"), areas, places)
}

/** Kinds of weather, for the one icon that stands for a forecast. */
enum class Sky { THUNDER, RAIN, CLOUD, HAZE, WIND, SUN, NIGHT }

fun skyOf(forecast: String): Sky {
    val text = forecast.lowercase(Locale.US)
    return when {
        "thunder" in text -> Sky.THUNDER
        "rain" in text || "shower" in text || "drizzle" in text -> Sky.RAIN
        "haz" in text || "mist" in text || "fog" in text -> Sky.HAZE
        "cloud" in text || "overcast" in text -> Sky.CLOUD
        "wind" in text -> Sky.WIND
        "night" in text -> Sky.NIGHT
        else -> Sky.SUN
    }
}

// ─── Taxis ──────────────────────────────────────────────────────────────────

data class Taxis(val time: String?, val count: Int, val places: List<SgPlace>) {
    fun byRegion(): Map<SgRegion, Int> = places.groupingBy { regionOf(it.latitude, it.longitude) }.eachCount()
}

fun readTaxis(root: JsonObject): Taxis {
    val feature = root.children("features").firstOrNull()
    val places = (feature?.child("geometry")?.get("coordinates") as? JsonArray).items().mapNotNull { point ->
        val pair = point as? JsonArray
        if (pair == null || pair.size() < 2) return@mapNotNull null
        // Map data lists longitude first.
        SgPlace(pair[1].toNumber() ?: return@mapNotNull null, pair[0].toNumber() ?: return@mapNotNull null)
    }
    val properties = feature?.child("properties")
    return Taxis(properties?.text("timestamp"), properties?.number("taxi_count")?.toInt() ?: places.size, places)
}

private fun JsonArray?.items(): Iterable<JsonElement> = this ?: emptyList()

// ─── Car parks ──────────────────────────────────────────────────────────────

enum class LotType(val code: String, val label: String) {
    CAR("C", "Cars"),
    MOTORCYCLE("Y", "Motorcycles"),
    HEAVY("H", "Heavy vehicles"),
}

data class CarPark(val number: String, val type: LotType, val free: Int, val total: Int, val updated: String?) {
    /** Share of the lots that are taken, 0 to 1. */
    val taken: Float get() = 1f - free / total.toFloat()

    val band: Band
        get() = when {
            free == 0 -> Band("Full", Concern.SEVERE)
            taken >= 0.95f -> Band("Almost full", Concern.SEVERE)
            taken >= 0.8f -> Band("Filling up", Concern.HIGH)
            else -> Band("Lots free", Concern.NONE)
        }
}

data class CarParks(val time: String?, val list: List<CarPark>)

/**
 * Car parks with the lots each kind of vehicle has. Leaves out those that report no lots at all or
 * have been silent since before [oldest] ("2026-12-25T14:40:00"): their counts say nothing about now.
 */
fun readCarParks(root: JsonObject, oldest: String): CarParks {
    val item = root.children("items").firstOrNull()
    val list = item?.children("carpark_data").orEmpty().flatMap { park ->
        val number = park.text("carpark_number") ?: return@flatMap emptyList<CarPark>()
        val updated = park.text("update_datetime")
        if (updated != null && updated < oldest) return@flatMap emptyList<CarPark>()
        park.children("carpark_info").mapNotNull { lots ->
            val type = LotType.entries.find { it.code == lots.text("lot_type") } ?: return@mapNotNull null
            val total = lots.number("total_lots")?.toInt()?.takeIf { it > 0 } ?: return@mapNotNull null
            val free = lots.number("lots_available")?.toInt() ?: return@mapNotNull null
            CarPark(number, type, free.coerceIn(0, total), total, updated)
        }
    }
    return CarParks(item?.text("timestamp"), list.distinctBy { it.number to it.type })
}

/** Addresses of the housing board's car parks, by their number. */
fun readCarParkAddresses(root: JsonObject): Map<String, String> =
    root.child("result")?.children("records").orEmpty().mapNotNull { park ->
        val address = park.text("address") ?: return@mapNotNull null
        park.text("car_park_no")?.let { it to titleCase(address) }
    }.toMap()

private val Word = Regex("[A-Za-z][A-Za-z']*")

/** "BLK 98A ALJUNIED CRESCENT" → "Blk 98A Aljunied Crescent". */
fun titleCase(text: String): String = Word.replace(text) { match ->
    val afterDigit = match.range.first > 0 && text[match.range.first - 1].isDigit()
    if (afterDigit) match.value else match.value.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
}

// ─── Traffic cameras ────────────────────────────────────────────────────────

data class TrafficCamera(val id: String, val image: String, val time: String?, val place: SgPlace?)

fun readCameras(root: JsonObject): List<TrafficCamera> =
    root.children("items").firstOrNull()?.children("cameras").orEmpty().mapNotNull { camera ->
        TrafficCamera(
            id = camera.text("camera_id") ?: return@mapNotNull null,
            image = camera.text("image") ?: return@mapNotNull null,
            time = camera.text("timestamp"),
            place = placeOf(camera.child("location")),
        )
    }.sortedBy { it.id }

// ─── Intellectual property ──────────────────────────────────────────────────

data class IpApplication(
    val number: String,
    val title: String?,
    val applicants: List<String>,
    val status: String?,
    val filed: String?,
    val classes: String?,
    val approved: String?,
    val expires: String?,
    val novelty: String?,
    val image: String?,
)

data class IpApplications(val count: Int, val list: List<IpApplication>)

/**
 * Designs and patents come in the same frame but name their title and status differently.
 * Designs registered abroad under the Hague system use a third set of names, partly outside "summary".
 */
fun readIpApplications(root: JsonObject): IpApplications {
    val list = root.children("items").mapNotNull { item ->
        val summary = item.child("summary") ?: JsonObject()
        val local = item.children("applicant")
        val applicants = local.mapNotNull { it.readable("name") } + listOfNotNull(summary.child("applicant")?.readable("name"))
        IpApplication(
            number = summary.text("applicationNum") ?: item.text("applicationNum") ?: return@mapNotNull null,
            title = summary.readable("titleOfInvention")
                ?: local.flatMap { it.children("articles") }.firstNotNullOfOrNull { it.readable("articleName") }
                ?: summary.readable("designationofArticle")?.let(::articleNames),
            applicants = applicants.distinct(),
            status = summary.text("status") ?: summary.text("applicationStatus"),
            filed = readableDate(summary.text("filingDate") ?: summary.text("internationalFilingDate")),
            classes = summary.text("classSubClass") ?: summary.text("locarnoClassSubClass"),
            approved = readableDate(summary.text("approvedDate")),
            expires = readableDate(summary.text("expiryDate") ?: summary.text("expectedExpiryRenewalDate")),
            novelty = item.text("statementOfNovelty")?.let(::plainText)?.trim()?.ifEmpty { null },
            image = item.children("documents").firstOrNull { it.child("docType")?.text("code") == "RDIMG" }?.text("url"),
        )
    }
    return IpApplications(root.number("count")?.toInt() ?: list.size, list)
}

/** The source lost some accented letters and sends the "unknown character" sign in the wrong encoding. */
private fun JsonObject.readable(name: String) = text(name)?.replace("\u00EF\u00BF\u00BD", "\uFFFD")

private val ArticleNumber = Regex("(?:^|;\\s*)\\d+\\.(?:\\s*-\\s*\\d+\\.)?\\s*")

/** "1.-12. Floor lamp; 13. Floor lamps; 14. Wall lamp" → "Floor lamp, Wall lamp" */
internal fun articleNames(text: String): String =
    text.split(ArticleNumber).map { it.trim() }.filter { it.isNotEmpty() }
        .distinctBy { it.lowercase(Locale.US).removeSuffix("s") }.joinToString(", ")
