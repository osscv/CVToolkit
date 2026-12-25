package cv.toolkit.data

import com.google.gson.annotations.SerializedName
import kotlin.math.abs

// ─── Forecast ───────────────────────────────────────────────────────────────

data class ForecastPlace(
    @SerializedName("location_id") val id: String?,
    @SerializedName("location_name") val name: String?,
)

/** One day at one place. The texts are in Malay; see [weatherText]. */
data class ForecastDay(
    val location: ForecastPlace?,
    val date: String?,
    @SerializedName("morning_forecast") val morning: String?,
    @SerializedName("afternoon_forecast") val afternoon: String?,
    @SerializedName("night_forecast") val night: String?,
    @SerializedName("summary_forecast") val summary: String?,
    @SerializedName("summary_when") val summaryWhen: String?,
    @SerializedName("min_temp") val minTemp: Int?,
    @SerializedName("max_temp") val maxTemp: Int?,
)

/** What kind of area a location code stands for; the same name is often used for several. */
fun placeKind(id: String?): String = when (id?.take(2)) {
    "St" -> "State"
    "Dv" -> "Division"
    "Ds" -> "District"
    "Tn" -> "Town"
    "Rc" -> "Recreation area"
    else -> "Area"
}

enum class MalaysiaSky { CLEAR, RAIN, STORM, WIND, HAZE, UNKNOWN }

fun malaysiaSkyOf(malay: String?): MalaysiaSky {
    val text = malay?.lowercase().orEmpty()
    return when {
        "ribut petir" in text -> MalaysiaSky.STORM
        "tiada hujan" in text -> MalaysiaSky.CLEAR
        "hujan" in text -> MalaysiaSky.RAIN
        "berangin" in text -> MalaysiaSky.WIND
        "jerebu" in text -> MalaysiaSky.HAZE
        else -> MalaysiaSky.UNKNOWN
    }
}

/**
 * MET Malaysia writes its forecasts from a small set of phrases: what, how widespread, and
 * sometimes over which area. "Ribut petir di beberapa tempat di kawasan pedalaman" becomes
 * "Scattered thunderstorms inland". An unknown phrase is shown as it came.
 */
fun weatherText(malay: String?): String {
    val text = malay?.trim()?.lowercase().orEmpty()
    val what = when (malaysiaSkyOf(malay)) {
        MalaysiaSky.CLEAR -> return "No rain"
        MalaysiaSky.WIND -> return "Windy"
        MalaysiaSky.HAZE -> return "Hazy"
        MalaysiaSky.UNKNOWN -> return malay?.trim().orEmpty().ifEmpty { "–" }
        MalaysiaSky.RAIN -> "rain"
        MalaysiaSky.STORM -> "thunderstorms"
    }
    val phrase = when {
        "satu dua tempat" in text -> "isolated $what"
        "beberapa tempat" in text -> "scattered $what"
        "kebanyakan tempat" in text -> "$what in most places"
        "menyeluruh" in text -> "widespread $what"
        else -> what
    }
    val area = when {
        "pantai" in text -> " on the coast"
        "pedalaman" in text -> " inland"
        else -> ""
    }
    return phrase.replaceFirstChar { it.uppercase() } + area
}

fun weatherWhen(malay: String?): String? = when (malay?.trim()?.lowercase()) {
    null, "" -> null
    "sepanjang hari" -> "All day"
    "pagi" -> "Morning"
    "petang" -> "Afternoon"
    "malam" -> "Night"
    "pagi dan petang" -> "Morning and afternoon"
    "pagi dan malam" -> "Morning and night"
    "petang dan malam" -> "Afternoon and night"
    else -> malay?.trim()
}

/** Every place in the forecast, by name. */
fun forecastPlaces(days: List<ForecastDay>): List<ForecastPlace> =
    days.mapNotNull { it.location }.filter { it.id != null && it.name != null }.distinctBy { it.id }
        .sortedWith(compareBy<ForecastPlace> { it.name }.thenBy { it.id })

/** The forecast for one place from [today] on, soonest first. The service lists the last day first. */
fun forecastFor(days: List<ForecastDay>, placeId: String, today: String): List<ForecastDay> =
    days.filter { it.location?.id == placeId && it.date != null && it.date >= today }.sortedBy { it.date }

// ─── Warnings ───────────────────────────────────────────────────────────────

data class WarningIssue(val issued: String?, @SerializedName("title_en") val title: String?)

data class WeatherWarning(
    @SerializedName("warning_issue") val issue: WarningIssue?,
    @SerializedName("valid_from") val validFrom: String?,
    @SerializedName("valid_to") val validTo: String?,
    @SerializedName("heading_en") val heading: String?,
    @SerializedName("text_en") val text: String?,
    @SerializedName("instruction_en") val instruction: String?,
)

/** The service also "issues" a notice when there is nothing to warn about. */
fun WeatherWarning.isAllClear(): Boolean = listOf(issue?.title, heading).any { it?.contains("no advisory", ignoreCase = true) == true }

/**
 * Warnings that are in force or still to come at [now], most recently issued first. A bulletin
 * comes once for every period it mentions, with the same text; those become one warning that
 * covers them all.
 */
fun currentWarnings(rows: List<WeatherWarning>, now: String): List<WeatherWarning> = rows
    .filter { !it.isAllClear() && (it.validTo == null || it.validTo >= now) }
    .groupBy { Triple(it.issue?.issued, it.heading, it.text) }
    .values
    .map { same ->
        same.first().copy(validFrom = same.mapNotNull { it.validFrom }.minOrNull(), validTo = same.mapNotNull { it.validTo }.maxOrNull())
    }
    .sortedByDescending { it.issue?.issued }

/** Splits a bulletin, sent as one long line, where its sections and numbered points begin. */
fun warningParagraphs(text: String): List<String> =
    text.trim().split(Regex("""\s+(?=SECTION [A-Z]:|\d{1,2}\) )""")).filter { it.isNotBlank() }

/** "CONTINUOUS RAIN WARNING (ALERT)" → "Continuous rain warning (alert)". */
fun sentenceCase(text: String): String = text.lowercase().replaceFirstChar { it.uppercase() }

/** The warnings whose text names [place] as a whole word: "Klang", but not "Klangan". */
fun warningsNaming(place: String, warnings: List<WeatherWarning>): List<WeatherWarning> {
    val name = Regex("""\b${Regex.escape(place)}\b""", RegexOption.IGNORE_CASE)
    return warnings.filter { it.text != null && name.containsMatchIn(it.text) }
}

/** "5.61° N, 126.59° E". */
fun positionText(lat: Double, lon: Double): String =
    "${fixedNumber(abs(lat))}° ${if (lat >= 0) "N" else "S"}, ${fixedNumber(abs(lon))}° ${if (lon >= 0) "E" else "W"}"

/** "2026-12-25T17:00:00" → "25 Dec 2026, 5:00 pm". */
fun dateTimeLabel(value: String): String {
    val hour = value.substringAfter('T', "").take(2).toIntOrNull() ?: return dayLabel(value)
    val minute = value.substringAfter(':', "").take(2)
    val half = if (hour < 12) "am" else "pm"
    return "${dayLabel(value)}, ${if (hour % 12 == 0) 12 else hour % 12}:$minute $half"
}

// ─── Earthquakes ────────────────────────────────────────────────────────────

data class Earthquake(
    @SerializedName("localdatetime") val time: String?,
    val lat: Double?,
    val lon: Double?,
    val depth: Double?,
    @SerializedName("location_original") val place: String?,
    @SerializedName("location") val placeMalay: String?,
    @SerializedName("n_distancemas") val distance: String?,
    @SerializedName("magdefault") val magnitude: Double?,
    @SerializedName("magtypedefault") val scale: String?,
)

private val CompassPoints = mapOf(
    "N" to "north", "NE" to "northeast", "E" to "east", "SE" to "southeast",
    "S" to "south", "SW" to "southwest", "W" to "west", "NW" to "northwest",
)

/** "613km SE Semporna,Sabah" → "613 km southeast of Semporna, Sabah". */
fun distanceText(raw: String): String {
    val match = Regex("""([\d,.]+)\s*km\s+([NESW]{1,3})\s+(.+)""").matchEntire(raw.trim()) ?: return raw
    val (km, direction, place) = match.destructured
    return "$km km ${CompassPoints[direction] ?: direction} of ${place.replace(Regex(""",\s*"""), ", ")}"
}
