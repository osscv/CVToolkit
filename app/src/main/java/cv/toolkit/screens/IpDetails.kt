package cv.toolkit.screens

import cv.toolkit.data.IpInfo
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.SimpleTimeZone
import kotlin.math.abs

/** One security check. [detected] is null when the service has no answer; [neutral] ones are not a warning. */
internal class SecuritySignal(val label: String, val meaning: String, val detected: Boolean?, val neutral: Boolean = false)

internal fun securitySignals(info: IpInfo): List<SecuritySignal> {
    val security = info.security
    return listOf(
        SecuritySignal("VPN", "Traffic comes out of a VPN service", security?.isVpn),
        SecuritySignal("Proxy", "Forwards traffic for someone else", security?.isProxy),
        SecuritySignal("Relay", "Privacy relay, such as iCloud Private Relay", security?.isRelay),
        SecuritySignal("Tor", "Part of the Tor network", security?.isTor),
        SecuritySignal("Tor exit", "Where Tor traffic reaches the internet", security?.isTorExit),
        SecuritySignal("Anonymous", "Hides who is behind it", security?.isAnonymous),
        SecuritySignal("Cloud or hosting", "Belongs to a data centre, not a home", security?.isCloudProvider, neutral = true),
        SecuritySignal("Abuse", "Reported for spam or abuse", security?.isAbuser),
        SecuritySignal("Attacks", "Seen attacking other systems", security?.isAttacker),
        SecuritySignal("Threat", "On a list of known threats", security?.isThreat),
        SecuritySignal("Bogon", "Should not appear on the public internet", security?.isBogon),
    )
}

internal fun placeName(info: IpInfo): String? {
    val location = info.location ?: return null
    return listOfNotNull(location.city, location.region?.name, location.country?.name)
        .filter { it.isNotBlank() }.distinct().joinToString(", ").ifEmpty { null }
}

/** Short type codes from the service, in words. */
internal fun networkType(code: String): String = when (code.lowercase()) {
    "isp" -> "Internet provider"
    "hosting" -> "Hosting"
    "business" -> "Business"
    "education" -> "Education"
    "government" -> "Government"
    "cell", "mobile" -> "Mobile network"
    else -> code.replaceFirstChar { it.titlecase(Locale.ROOT) }
}

internal fun formatOffset(seconds: Int): String {
    val minutes = abs(seconds) / 60
    return String.format(Locale.ROOT, "UTC%s%02d:%02d", if (seconds < 0) "−" else "+", minutes / 60, minutes % 60)
}

internal fun localTime(now: Long, offsetSeconds: Int, pattern: String = "EEE, d MMM yyyy, HH:mm:ss"): String =
    SimpleDateFormat(pattern, Locale.ENGLISH).apply { timeZone = SimpleTimeZone(offsetSeconds * 1000, "IP") }.format(Date(now))

private fun number(value: Number): String = NumberFormat.getIntegerInstance(Locale.ENGLISH).format(value)

private fun withCode(name: String?, code: String?): String? = when {
    name == null -> code
    code == null || code == "ZZ" -> name
    else -> "$name ($code)"
}

private fun rows(vararg pairs: Pair<String, String?>): List<Pair<String, String>> =
    pairs.mapNotNull { (label, value) -> value?.takeIf { it.isNotBlank() }?.let { label to it } }

internal fun locationRows(info: IpInfo): List<Pair<String, String>> {
    val location = info.location ?: return emptyList()
    return rows(
        "City" to location.city,
        "Region" to withCode(location.region?.name, location.region?.code),
        "Postal code" to location.postal,
        "Country" to withCode(location.country?.name, location.country?.code),
        "Continent" to location.continent?.name,
        "Coordinates" to location.latitude?.let { lat ->
            location.longitude?.let { lon -> String.format(Locale.ROOT, "%.4f, %.4f", lat, lon) }
        },
        "In the EU" to location.inEu?.let { if (it) "Yes" else "No" },
    )
}

internal fun networkRows(info: IpInfo): List<Pair<String, String>> = rows(
    "Provider" to info.connection?.organization,
    "AS number" to info.connection?.asn?.let { "AS$it" },
    "Route" to info.connection?.route,
    "Network type" to info.connection?.type?.let(::networkType),
    "Company" to info.company?.name?.takeIf { it != info.connection?.organization },
    "Company type" to info.company?.type?.let(::networkType),
    "Domain" to (info.connection?.domain ?: info.company?.domain),
    "Host name" to info.hostname,
    "Mobile carrier" to info.carrier?.name,
    "Carrier code" to info.carrier?.mcc?.let { mcc -> info.carrier.mnc?.let { "$mcc-$it" } },
)

internal fun timeRows(info: IpInfo, now: Long): List<Pair<String, String>> {
    val zone = info.timeZone ?: return emptyList()
    return rows(
        "Local time" to zone.offset?.let { localTime(now, it) },
        "Time zone" to withCode(zone.name, zone.abbreviation),
        "Region" to zone.id,
        "Offset" to zone.offset?.let(::formatOffset),
        "Daylight saving" to zone.inDaylightSaving?.let { if (it) "In effect" else "Not in effect" },
    )
}

internal fun countryRows(info: IpInfo): List<Pair<String, String>> {
    val country = info.location?.country ?: return emptyList()
    return rows(
        "Country" to withCode(country.name, country.code),
        "Capital" to country.capital,
        "Population" to country.population?.let(::number),
        "Area" to country.area?.let { number(it) + " km²" },
        "People per km²" to country.populationDensity?.let { String.format(Locale.ROOT, "%.1f", it) },
        "Languages" to (country.languages?.mapNotNull { it.name }?.joinToString(", ")?.ifEmpty { null } ?: info.location.language?.name),
        "Currency" to info.currency?.let { currency -> withCode(currency.name, currency.code)?.let { listOfNotNull(it, currency.symbol).joinToString("  ") } },
        "Calling code" to country.callingCode?.let { "+${it.removePrefix("+")}" },
        "Domain ending" to country.tld,
        "Borders" to country.borders?.joinToString(", "),
    )
}

/** Plain-text report for sharing. */
internal fun describeIp(info: IpInfo, now: Long = System.currentTimeMillis()): String = buildString {
    appendLine("IP address: ${info.ip}")
    (locationRows(info) + networkRows(info) + timeRows(info, now)).forEach { (label, value) -> appendLine("$label: $value") }
    val signals = securitySignals(info)
    val found = signals.filter { it.detected == true }
    appendLine("Security: " + when {
        signals.all { it.detected == null } -> "not checked"
        found.isEmpty() -> "nothing found"
        else -> found.joinToString { it.label }
    })
}.trim()
