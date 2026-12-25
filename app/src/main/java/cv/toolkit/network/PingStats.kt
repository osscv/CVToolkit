package cv.toolkit.network

import java.util.Locale
import kotlin.math.abs

/** Totals of a whole ping run, however long it is. Every result gives a new value in constant time. */
data class PingStats(
    val sent: Int = 0,
    val received: Int = 0,
    val minMs: Double? = null,
    val maxMs: Double? = null,
    /** Latency of the newest packet, or null when that one was lost. */
    val lastMs: Double? = null,
    private val totalMs: Double = 0.0,
    private val changeMs: Double = 0.0,
    private val previousReplyMs: Double? = null,
) {
    val lost: Int get() = sent - received

    val lossPercent: Double get() = if (sent == 0) 0.0 else lost * 100.0 / sent

    val averageMs: Double? get() = if (received == 0) null else totalMs / received

    /** Average change between one reply and the next. */
    val jitterMs: Double? get() = if (received < 2) null else changeMs / (received - 1)

    /** Adds one packet. Pass null when it was lost. */
    fun record(latencyMs: Double?): PingStats =
        if (latencyMs == null) {
            copy(sent = sent + 1, lastMs = null)
        } else {
            PingStats(
                sent = sent + 1,
                received = received + 1,
                minMs = minOf(minMs ?: latencyMs, latencyMs),
                maxMs = maxOf(maxMs ?: latencyMs, latencyMs),
                lastMs = latencyMs,
                totalMs = totalMs + latencyMs,
                changeMs = changeMs + if (previousReplyMs == null) 0.0 else abs(latencyMs - previousReplyMs),
                previousReplyMs = latencyMs,
            )
        }
}

enum class Quality { GOOD, FAIR, POOR }

data class PingVerdict(val text: String, val quality: Quality)

/** The run in a few words: what is wrong if something is, otherwise how fast it is. Null before the first result. */
fun pingVerdict(stats: PingStats): PingVerdict? {
    if (stats.sent == 0) return null
    val average = stats.averageMs ?: return PingVerdict("No reply", Quality.POOR)
    val jitter = stats.jitterMs ?: 0.0
    val latency = formatLatency(average)
    return when {
        stats.lost > 0 -> PingVerdict(
            "${formatCount(stats.lost)} of ${formatCount(stats.sent)} lost",
            if (stats.lossPercent >= 5) Quality.POOR else Quality.FAIR,
        )
        average >= 200 -> PingVerdict("Very slow · $latency", Quality.POOR)
        average >= 100 -> PingVerdict("Slow · $latency", Quality.FAIR)
        jitter >= 30 && jitter > average / 2 -> PingVerdict("Unsteady · $latency", Quality.FAIR)
        else -> PingVerdict("Stable · $latency", Quality.GOOD)
    }
}

/** The number alone, for figures that show their unit separately: "0.4", "23.1", "215". */
fun latencyFigure(ms: Double?): String = when {
    ms == null -> "–"
    ms < 0.05 -> "<0.1"
    ms < 99.95 -> String.format(Locale.US, "%.1f", ms)
    else -> String.format(Locale.US, "%,.0f", ms)
}

/** Figure and unit on one line: "23.1 ms", or "–" without a reply. */
fun formatLatency(ms: Double?): String = if (ms == null) "–" else "${latencyFigure(ms)}\u00A0ms"

/** Loss with one decimal. Never rounds to 0% or 100% unless that is exact. */
fun formatLoss(stats: PingStats): String = when (stats.lost) {
    0 -> "0%"
    stats.sent -> "100%"
    else -> String.format(Locale.US, "%.1f", stats.lossPercent.coerceIn(0.1, 99.9)).removeSuffix(".0") + "%"
}

fun formatCount(count: Int): String = String.format(Locale.US, "%,d", count)
