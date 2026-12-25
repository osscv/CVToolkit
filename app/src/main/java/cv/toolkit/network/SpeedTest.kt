package cv.toolkit.network

import android.os.SystemClock
import cv.toolkit.data.HttpStatusException
import cv.toolkit.data.OpenData
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

/** A large file to download. Saved as JSON, so the names of the fields have to stay. */
data class TestTarget(val name: String, val url: String, val userAgent: String = "")

private const val BROWSER =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/115.0.0.0 Safari/537.36"

val builtInTargets: List<TestTarget> = listOf(
    TestTarget("Hetzner NBG1 10GB", "https://nbg1-speed.hetzner.com/10GB.bin", BROWSER),
    TestTarget("Hetzner FSN1 10GB", "https://fsn1-speed.hetzner.com/10GB.bin", BROWSER),
    TestTarget("Hetzner HEL1 10GB", "https://hel1-speed.hetzner.com/10GB.bin", BROWSER),
    TestTarget("Hetzner ASH 10GB", "https://ash-speed.hetzner.com/10GB.bin", BROWSER),
    TestTarget("Hetzner HIL1 10GB", "https://hil1-speed.hetzner.com/10GB.bin", BROWSER),
    TestTarget("Hetzner SIN 10GB", "https://sin-speed.hetzner.com/10GB.bin", BROWSER),
    TestTarget("Hetzner ASH 1GB", "https://ash-speed.hetzner.com/1GB.bin", BROWSER),
    TestTarget("Mirror SG 10GB", "https://mirror.sg.gs/10gb.bin", BROWSER),
    TestTarget("NForce 10GB", "https://mirror.nforce.com/pub/speedtests/10000mb.bin", BROWSER),
    TestTarget("NForce 1GB", "https://mirror.nforce.com/pub/speedtests/1000mb.bin", BROWSER),
    TestTarget("NForce 500MB", "https://mirror.nforce.com/pub/speedtests/500mb.bin", BROWSER),
    TestTarget("Virtua 10GB", "https://ping.virtua.cloud/10GB.bin", BROWSER),
    TestTarget("Virtua 100MB", "https://ping.virtua.cloud/100MB.bin", BROWSER),
    // Its certificate is for another name, so https fails.
    TestTarget("TransIP 1GB", "http://speed.transip.nl/1gb.bin", BROWSER),
    TestTarget("OneAsiaHost 100MB", "https://speedtest.oneasiahost.com/100mb.bin", BROWSER),
    TestTarget("Cloudflare 50MB", "https://speed.cloudflare.com/__down?bytes=50000000", BROWSER),
)

/** Takes uploads of any content and throws them away. */
private const val UPLOAD_URL = "https://speed.cloudflare.com/__up"

enum class SpeedDirection(val label: String) { DOWNLOAD("Download"), UPLOAD("Upload") }

data class SpeedState(
    val running: Boolean = false,
    val direction: SpeedDirection = SpeedDirection.DOWNLOAD,
    /** Name of the server the figures come from. */
    val server: String = "",
    val bytes: Long = 0,
    val elapsedMs: Long = 0,
    val currentMbps: Double = 0.0,
    val peakMbps: Double = 0.0,
    /** Time to reach the server before the test, and while the line is full. */
    val idleLatencyMs: Double? = null,
    val busyLatencyMs: Double? = null,
    /** One value a second, newest last. */
    val history: List<Float> = emptyList(),
    val problem: String? = null,
) {
    val averageMbps: Double get() = megabits(bytes, elapsedMs)
}

/** Megabits per second, the unit internet contracts use. */
fun megabits(bytes: Long, millis: Long): Double = if (millis <= 0) 0.0 else bytes * 8 / 1e6 / (millis / 1000.0)

fun speedFigure(mbps: Double): String = String.format(Locale.US, if (mbps < 99.95) "%.1f" else "%,.0f", mbps)

/** End of the dial: the first round number above the fastest moment so far. */
fun speedScale(peakMbps: Double): Int = listOf(10, 25, 50, 100, 250, 500, 1000, 2500).firstOrNull { it >= peakMbps } ?: 10_000

/** [word] names the speed and [meaning] says what it is good for. */
data class SpeedVerdict(val word: String, val meaning: String, val quality: Quality)

fun speedVerdict(mbps: Double, direction: SpeedDirection): SpeedVerdict = when (direction) {
    SpeedDirection.DOWNLOAD -> when {
        mbps >= 100 -> SpeedVerdict("Very fast", "Enough for a whole household and several 4K films at once.", Quality.GOOD)
        mbps >= 25 -> SpeedVerdict("Fast", "Enough for 4K video.", Quality.GOOD)
        mbps >= 8 -> SpeedVerdict("Fair", "Enough for HD video.", Quality.FAIR)
        mbps >= 2 -> SpeedVerdict("Slow", "Enough for web pages, music and video in low quality.", Quality.POOR)
        else -> SpeedVerdict("Very slow", "Web pages and messages work, but slowly.", Quality.POOR)
    }
    SpeedDirection.UPLOAD -> when {
        mbps >= 50 -> SpeedVerdict("Very fast", "Large backups finish quickly.", Quality.GOOD)
        mbps >= 10 -> SpeedVerdict("Fast", "Enough for live streaming in HD.", Quality.GOOD)
        mbps >= 3 -> SpeedVerdict("Fair", "Enough for video calls in HD.", Quality.FAIR)
        mbps >= 1 -> SpeedVerdict("Slow", "Enough for simple video calls.", Quality.POOR)
        else -> SpeedVerdict("Very slow", "Sending photos takes a while.", Quality.POOR)
    }
}

/**
 * The one speed test of the app. The page runs it while it is open and [cv.toolkit.service.SpeedTestService]
 * runs it in the background; both show [state].
 */
object SpeedTest {
    private const val SAMPLE_MS = 250L
    private const val HISTORY = 120

    private val mutableState = MutableStateFlow(SpeedState())
    val state: StateFlow<SpeedState> = mutableState.asStateFlow()

    private val busy = AtomicBoolean(false)
    private val bytes = AtomicLong(0)
    @Volatile private var active: Job? = null
    @Volatile private var lastFailure: IOException? = null

    /** HTTP/2 would send all threads through one connection, and one connection is what they are meant to beat. */
    private val client: OkHttpClient by lazy {
        OpenData.client.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(32, 30, TimeUnit.SECONDS))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun stop() {
        active?.cancel()
    }

    /** Runs until [stop], until the caller is cancelled or until no thread gets through any more. */
    suspend fun run(target: TestTarget, direction: SpeedDirection, threads: Int) {
        if (!busy.compareAndSet(false, true)) return
        val server = if (direction == SpeedDirection.UPLOAD) "Cloudflare" else target.name
        mutableState.value = SpeedState(running = true, direction = direction, server = server)
        try {
            coroutineScope {
                active = coroutineContext.job
                measure(target, direction, threads)
            }
        } catch (_: CancellationException) {
            // Stopped with stop(). When the caller itself was cancelled this throws again.
            currentCoroutineContext().ensureActive()
        } finally {
            active = null
            mutableState.update { it.copy(running = false) }
            busy.set(false)
        }
    }

    private suspend fun CoroutineScope.measure(target: TestTarget, direction: SpeedDirection, threads: Int) {
        val url = (if (direction == SpeedDirection.UPLOAD) UPLOAD_URL else target.url).toHttpUrlOrNull()
        val server = url?.let { resolveHost(it.host) }
        if (url == null || server == null) {
            mutableState.update { it.copy(problem = "Can't find the test server. Check your connection, or pick another server.") }
            return
        }
        val idle = List(3) { connectMs(server, url.port) }.filterNotNull().minOrNull()
        mutableState.update { it.copy(idleLatencyMs = idle) }

        val request = Request.Builder().url(url).apply {
            if (direction == SpeedDirection.UPLOAD) {
                post(UploadBody { bytes.addAndGet(it) })
            } else if (target.userAgent.isNotBlank()) {
                header("User-Agent", target.userAgent)
            }
        }.build()
        bytes.set(0)
        lastFailure = null
        val workers = List(threads) { launch { keepTransferring(request) } }
        val latency = launch {
            while (true) {
                delay(1_000)
                val busyLatency = connectMs(server, url.port)
                mutableState.update { it.copy(busyLatencyMs = busyLatency ?: it.busyLatencyMs) }
            }
        }
        sample(workers)
        latency.cancel()
        val failure = lastFailure
        mutableState.update { it.copy(problem = if (failure == null) null else describe(failure)) }
    }

    /** Publishes the figures four times a second until every worker has given up. */
    private suspend fun sample(workers: List<Job>) {
        val start = SystemClock.elapsedRealtime()
        // Marks of the last second: the speed over a shorter time jumps around too much to read.
        val marks = ArrayDeque(listOf(0L to 0L))
        var ticks = 0
        while (workers.any { it.isActive }) {
            delay(SAMPLE_MS)
            val elapsed = SystemClock.elapsedRealtime() - start
            val total = bytes.get()
            marks.addLast(elapsed to total)
            while (marks.size > 5) marks.removeFirst()
            val (sinceTime, sinceBytes) = marks.first()
            val current = megabits(total - sinceBytes, elapsed - sinceTime)
            ticks++
            mutableState.update {
                it.copy(
                    bytes = total,
                    elapsedMs = elapsed,
                    currentMbps = current,
                    // The first second is a burst out of buffers.
                    peakMbps = if (marks.size == 5) maxOf(it.peakMbps, current) else it.peakMbps,
                    history = if (ticks % 4 == 0) (it.history + current.toFloat()).takeLast(HISTORY) else it.history,
                )
            }
        }
    }

    /** Asks for the file again and again. Gives up after a few failures in a row that moved no data. */
    private suspend fun keepTransferring(request: Request) {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val before = bytes.get()
            try {
                transfer(request)
                failures = 0
            } catch (e: IOException) {
                failures = if (bytes.get() > before) 0 else failures + 1
                lastFailure = e
                if (failures >= 4) return
                delay(500L shl failures)
            }
        }
    }

    private suspend fun transfer(request: Request) =
        closeOnCancel(open = { client.newCall(request) }, close = { it.cancel() }) { call ->
            call.execute().use { response ->
                if (!response.isSuccessful) throw HttpStatusException(response.code)
                val buffer = ByteArray(64 * 1024)
                val input = response.body.byteStream()
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (request.method == "GET") bytes.addAndGet(count.toLong())
                }
            }
        }

    /** Time for a TCP handshake, which is one trip to the server and back. */
    private suspend fun connectMs(server: InetAddress, port: Int): Double? = try {
        closeOnCancel(open = { Socket() }, close = { it.close() }) { socket ->
            val start = System.nanoTime()
            socket.connect(InetSocketAddress(server, port), 2_000)
            millisSince(start)
        }
    } catch (_: IOException) {
        null
    }

    private fun describe(error: IOException): String =
        if (error is HttpStatusException) "The server refused the test (HTTP ${error.code}). Pick another server."
        else OpenData.describe(error)
}

/** 25 MB of random data, which no proxy on the way can compress. */
private class UploadBody(private val onWritten: (Long) -> Unit) : RequestBody() {
    private val chunk = Random.nextBytes(CHUNK)

    override fun contentType(): MediaType? = null

    override fun contentLength(): Long = CHUNK.toLong() * CHUNKS

    override fun writeTo(sink: BufferedSink) {
        repeat(CHUNKS) {
            sink.write(chunk)
            onWritten(CHUNK.toLong())
        }
    }

    private companion object {
        const val CHUNK = 64 * 1024
        const val CHUNKS = 400
    }
}
