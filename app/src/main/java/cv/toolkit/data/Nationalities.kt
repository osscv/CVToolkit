package cv.toolkit.data

import java.util.Locale
import java.util.MissingResourceException

/** Codes the phone has no name for, and names that are shorter or clearer than the phone's. */
private val ownNames = mapOf(
    "ALL" to "All nationalities",
    "XXX" to "Not specified",
    "ANT" to "Netherlands Antilles",
    "COD" to "DR Congo",
    "COG" to "Congo",
    "HKG" to "Hong Kong",
    "MAC" to "Macao",
    "MMR" to "Myanmar",
    "PSE" to "Palestine",
    "ZAR" to "Zaire",
)

private val phoneNames: Map<String, String> by lazy {
    Locale.getISOCountries().mapNotNull { code ->
        val country = Locale.Builder().setRegion(code).build()
        try {
            country.isO3Country to country.getDisplayCountry(Locale.ENGLISH)
        } catch (_: MissingResourceException) {
            null
        }
    }.toMap()
}

/** "SGP" → "Singapore". A code nobody knows comes back as it is. */
fun nationalityName(code: String): String = ownNames[code] ?: phoneNames[code] ?: code
