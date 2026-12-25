package cv.toolkit.data

import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.lang.reflect.Type
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * One client for all the open-data screens. The government APIs allow only a few requests a
 * minute (data.gov.my: four), so answers are kept in memory for a while: going back to a page,
 * or flipping between two filters, costs nothing.
 */
object OpenData {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val gson = Gson()

    private const val MAX_ENTRIES = 40

    private class Entry(val body: String, val time: Long)

    private val cache = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) = size > MAX_ENTRIES
    }

    /** Body of a GET. Reuses an answer younger than [maxAgeMinutes] unless [refresh] is set. */
    suspend fun text(
        url: String,
        refresh: Boolean = false,
        maxAgeMinutes: Int = 15,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val now = System.currentTimeMillis()
        if (!refresh) {
            synchronized(cache) { cache[url] }
                ?.takeIf { now - it.time < maxAgeMinutes * 60_000L }
                ?.let { return it.body }
        }
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        val body = fetch(request) { it.body.string() }
        synchronized(cache) { cache[url] = Entry(body, now) }
        return body
    }

    /**
     * Runs [request] without blocking a thread; cancelling the coroutine cancels the call.
     * Turn [requireSuccess] off to read the body of an error answer.
     */
    suspend fun <T> fetch(request: Request, requireSuccess: Boolean = true, read: (Response) -> T): T {
        val call = client.newCall(request)
        val response = suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: Response) =
                    continuation.resume(response) { _, value, _ -> value.close() }
            })
        }
        return withContext(Dispatchers.IO) {
            response.use {
                if (requireSuccess && !it.isSuccessful) throw HttpStatusException(it.code)
                read(it)
            }
        }
    }

    /** GET and parse. Pass `object : TypeToken<List<X>>() {}.type` for generic types. */
    suspend fun <T> json(
        url: String,
        type: Type,
        refresh: Boolean = false,
        maxAgeMinutes: Int = 15,
        headers: Map<String, String> = emptyMap(),
    ): T {
        val body = text(url, refresh, maxAgeMinutes, headers)
        return withContext(Dispatchers.Default) {
            gson.fromJson<T>(body, type) ?: throw JsonParseException("Empty response")
        }
    }

    /** What went wrong, in words that say what to do next. */
    fun describe(error: Throwable): String = when (error) {
        is UnknownHostException, is ConnectException -> "Can't reach the server. Check your internet connection and try again."
        is SocketTimeoutException -> "The server took too long to answer. Try again in a moment."
        is HttpStatusException -> when (error.code) {
            429 -> "Too many requests. This service allows only a few a minute, so wait a minute and try again."
            401, 403 -> "The service refused this request (HTTP ${error.code})."
            404 -> "This data is no longer published at its usual address (HTTP 404)."
            in 500..599 -> "The data service is having problems (HTTP ${error.code}). Try again later."
            else -> "The service answered with an error (HTTP ${error.code})."
        }
        is JsonParseException -> "The service sent data in a format this app doesn't recognise."
        is IOException -> "The connection was interrupted. Try again."
        else -> error.message ?: "Something went wrong. Try again."
    }
}
