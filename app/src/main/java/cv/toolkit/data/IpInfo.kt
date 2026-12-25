package cv.toolkit.data

import com.google.gson.annotations.SerializedName

/** Answer of ipinfo.dkly.net. Anything can be missing; in [Security] null means "not checked", not "safe". */
data class IpInfo(
    val ip: String? = null,
    val type: String? = null,
    val hostname: String? = null,
    val carrier: Carrier? = null,
    val company: Company? = null,
    val location: Location? = null,
    @SerializedName("time_zone") val timeZone: TimeZone? = null,
    val currency: Currency? = null,
    val connection: Connection? = null,
    val security: Security? = null,
)

data class Carrier(val name: String? = null, val mcc: String? = null, val mnc: String? = null)

data class Company(
    val domain: String? = null,
    val name: String? = null,
    val type: String? = null,
    val logo: String? = null,
)

data class Location(
    val continent: Continent? = null,
    val country: Country? = null,
    val region: Region? = null,
    val city: String? = null,
    val postal: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val language: Language? = null,
    @SerializedName("in_eu") val inEu: Boolean? = null,
)

data class Continent(val code: String? = null, val name: String? = null)

data class Country(
    val code: String? = null,
    val name: String? = null,
    val area: Double? = null,
    val borders: List<String>? = null,
    @SerializedName("calling_code") val callingCode: String? = null,
    val capital: String? = null,
    val population: Long? = null,
    @SerializedName("population_density") val populationDensity: Double? = null,
    val flag: Flag? = null,
    val languages: List<Language>? = null,
    val tld: String? = null,
)

data class Flag(val emoji: String? = null)

data class Region(val code: String? = null, val name: String? = null)

data class Language(val code: String? = null, val name: String? = null, val native: String? = null)

data class TimeZone(
    val id: String? = null,
    val abbreviation: String? = null,
    val name: String? = null,
    /** Seconds east of UTC. */
    val offset: Int? = null,
    @SerializedName("in_daylight_saving") val inDaylightSaving: Boolean? = null,
)

data class Currency(val code: String? = null, val name: String? = null, val symbol: String? = null)

data class Connection(
    val asn: Long? = null,
    val organization: String? = null,
    val domain: String? = null,
    val route: String? = null,
    val type: String? = null,
)

data class Security(
    @SerializedName("is_vpn") val isVpn: Boolean? = null,
    @SerializedName("is_proxy") val isProxy: Boolean? = null,
    @SerializedName("is_relay") val isRelay: Boolean? = null,
    @SerializedName("is_tor") val isTor: Boolean? = null,
    @SerializedName("is_tor_exit") val isTorExit: Boolean? = null,
    @SerializedName("is_anonymous") val isAnonymous: Boolean? = null,
    @SerializedName("is_cloud_provider") val isCloudProvider: Boolean? = null,
    @SerializedName("is_abuser") val isAbuser: Boolean? = null,
    @SerializedName("is_attacker") val isAttacker: Boolean? = null,
    @SerializedName("is_threat") val isThreat: Boolean? = null,
    @SerializedName("is_bogon") val isBogon: Boolean? = null,
)
