package cv.toolkit.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import okhttp3.HttpUrl

enum class ApiBody(val id: String, val label: String, val contentType: String) {
    NONE("none", "None", ""),
    JSON("json", "JSON", "application/json"),
    FORM("form", "Form fields", "application/x-www-form-urlencoded"),
    GRAPHQL("graphql", "GraphQL", "application/json"),
    XML("xml", "XML", "text/xml"),
    RAW("raw", "Plain text", "text/plain"),
}

enum class ApiAuth(val id: String, val label: String) {
    NONE("none", "None"),
    BEARER("bearer", "Bearer token"),
    BASIC("basic", "User name and password"),
    API_KEY("apikey", "API key"),
}

/**
 * Everything the API tester can send. It is stored as JSON with these field names, so renaming one
 * loses it from the requests people saved. Every field has a default, for saves from older versions.
 */
data class SavedApiRequest(
    val name: String = "",
    val method: String = "GET",
    val url: String = "",
    val headers: List<List<String>> = emptyList(),
    val params: List<List<String>> = emptyList(),
    val body: String = "",
    val bodyType: String = "json",
    val authType: String = "none",
    val authToken: String = "",
    val authUser: String = "",
    val authPass: String = "",
    val authKeyName: String = "",
    val authKeyValue: String = "",
    val authKeyIn: String = "header",
    val timeout: Int = 30,
    val followRedirects: Boolean = true,
    val verifySSL: Boolean = true,
) {
    val auth: ApiAuth get() = ApiAuth.entries.firstOrNull { it.id == authType } ?: ApiAuth.NONE
    val bodyKind: ApiBody get() = ApiBody.entries.firstOrNull { it.id == bodyType } ?: ApiBody.RAW
}

fun List<List<String>>.toPairs(): List<NamedValue> = map { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }.filter { it.first.isNotBlank() }

fun List<NamedValue>.toLists(): List<List<String>> = map { listOf(it.first, it.second) }

/** The request as it goes out: parameters in the address, and the sign-in and body as headers. */
fun SavedApiRequest.toDraft(address: HttpUrl): HttpDraft {
    val keyInUrl = auth == ApiAuth.API_KEY && authKeyIn == "query"
    val url = address.withParams(params.toPairs() + if (keyInUrl) listOf(authKeyName to authKeyValue) else emptyList())
    val signIn = when (auth) {
        ApiAuth.NONE -> null
        ApiAuth.BEARER -> if (authToken.isBlank()) null else "Authorization" to "Bearer ${authToken.trim()}"
        ApiAuth.BASIC -> "Authorization" to basicAuth(authUser, authPass)
        ApiAuth.API_KEY -> if (keyInUrl || authKeyName.isBlank()) null else authKeyName.trim() to authKeyValue.trim()
    }
    val sent = when {
        !allowsBody(method) || bodyKind == ApiBody.NONE -> ""
        bodyKind == ApiBody.FORM -> formBody(body)
        bodyKind == ApiBody.GRAPHQL -> graphQlBody(body)
        else -> body
    }
    var all = headers.toPairs()
    if (signIn != null) all = all.filterNot { it.first.equals(signIn.first, ignoreCase = true) } + signIn
    if (sent.isNotEmpty()) all = all.withDefault("Content-Type", bodyKind.contentType)
    return HttpDraft(method, url.toString(), all, sent, followRedirects, verifySSL)
}

/** GraphQL servers take JSON with the query in it. A query on its own is wrapped. */
private fun graphQlBody(text: String): String {
    val isJson = try {
        parseJson(text)
        true
    } catch (_: CodecException) {
        false
    }
    return if (isJson || text.isBlank()) text.trim() else Gson().toJson(mapOf("query" to text.trim()))
}

fun readSavedRequests(json: String?): List<SavedApiRequest> = readList(json, object : TypeToken<List<SavedApiRequest?>>() {})

fun readPresets(json: String?): List<NamedValue> = readList(json, object : TypeToken<List<List<String>?>>() {}).toPairs()

private fun <T : Any> readList(json: String?, type: TypeToken<List<T?>>): List<T> = try {
    Gson().fromJson(json, type)?.filterNotNull().orEmpty()
} catch (_: JsonParseException) {
    emptyList()
}

/** Saved requests and header presets of the API tester. */
class ApiCollection(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("api_tester_collection", Context.MODE_PRIVATE)

    var requests: List<SavedApiRequest>
        get() = readSavedRequests(prefs.getString("saved_requests", null))
        set(value) = prefs.edit().putString("saved_requests", Gson().toJson(value)).apply()

    var presets: List<NamedValue>
        get() = readPresets(prefs.getString("custom_header_presets", null))
        set(value) = prefs.edit().putString("custom_header_presets", Gson().toJson(value.toLists())).apply()
}
