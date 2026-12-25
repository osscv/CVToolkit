package cv.toolkit.screens

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import java.util.Locale

/**
 * All times are milliseconds. A running watch only keeps the moment it was started, so it stays
 * right while the screen, or the whole app, is closed.
 */
internal data class StopwatchState(
    val since: Long? = null,
    val banked: Long = 0,
    /** Where the first lap in [laps] began. */
    val lapsFrom: Long = 0,
    /** Total time at the end of each lap, oldest first. */
    val laps: List<Long> = emptyList(),
) {
    val running get() = since != null
    val currentLapFrom get() = laps.lastOrNull() ?: lapsFrom

    fun elapsed(now: Long): Long = banked + if (since != null) (now - since).coerceAtLeast(0) else 0

    fun started(now: Long) = if (running) this else copy(since = now)
    fun paused(now: Long) = copy(since = null, banked = elapsed(now))
    fun lapped(now: Long) = if (running) copy(laps = laps + elapsed(now)) else this
    /** The lap that is still running keeps its start. */
    fun lapsCleared() = copy(laps = emptyList(), lapsFrom = currentLapFrom)
    fun lapTime(index: Int): Long = laps[index] - if (index == 0) lapsFrom else laps[index - 1]
}

/** Milliseconds since the phone was started. Changing the clock or time zone doesn't touch it. */
internal fun steadyNow(): Long = SystemClock.elapsedRealtime()

/** [steadyNow] starts over when the phone restarts, so saved times are only good for the same start. */
internal fun bootNumber(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

private class StopwatchStore(private val context: Context) {
    private val file = context.getSharedPreferences("stopwatch", Context.MODE_PRIVATE)

    fun load(): StopwatchState {
        val since = file.getLong("since", 0).takeIf { it > 0 && file.getInt("boot", -1) == bootNumber(context) }
        val laps = file.getString("laps", null).orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        return StopwatchState(since, file.getLong("banked", 0), file.getLong("lapsFrom", 0), laps)
    }

    fun save(state: StopwatchState) = file.edit {
        putLong("since", state.since ?: 0)
        putInt("boot", bootNumber(context))
        putLong("banked", state.banked)
        putLong("lapsFrom", state.lapsFrom)
        putString("laps", state.laps.joinToString(","))
    }
}

@Composable
fun StopwatchScreen(navController: NavController) {
    val context = LocalContext.current.applicationContext
    val store = remember { StopwatchStore(context) }
    var watch by remember { mutableStateOf(store.load()) }

    fun change(next: StopwatchState) {
        watch = next
        store.save(next)
    }

    ListPage(
        stringResource(R.string.stopwatch_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(watch.banked > 0 || watch.laps.isNotEmpty()) {
                resultReport("Stopwatch", listOf("Time" to stopwatchText(watch.elapsed(steadyNow())), "" to lapsText(watch)))
            }
        },
    ) {
        section("time") {
            SectionCard {
                RunningTime(watch)
                ActionRow {
                    if (watch.running) {
                        ActionButton("Lap", { change(watch.lapped(steadyNow())) }, Modifier.weight(1f), ActionTone.SECONDARY, Icons.Filled.Flag)
                        ActionButton("Pause", { change(watch.paused(steadyNow())) }, Modifier.weight(1f), icon = Icons.Filled.Pause)
                    } else {
                        if (watch.banked > 0) {
                            ActionButton("Reset", { change(StopwatchState()) }, Modifier.weight(1f), ActionTone.SECONDARY, Icons.Filled.Refresh)
                        }
                        ActionButton(
                            if (watch.banked > 0) "Resume" else "Start",
                            { change(watch.started(steadyNow())) },
                            Modifier.weight(1f),
                            icon = Icons.Filled.PlayArrow,
                        )
                    }
                }
            }
        }
        if (watch.laps.isNotEmpty()) {
            val times = watch.laps.indices.map { watch.lapTime(it) }
            val fastest = times.min()
            val slowest = times.max()
            // Newest first, so the lap just taken is in view.
            cardRows("lap", times.indices.reversed().toList(), { it }, header = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Laps", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    CopyButton(lapsText(watch), description = "Copy laps")
                    IconButton(onClick = { change(watch.lapsCleared()) }, modifier = Modifier.offset(x = 12.dp)) {
                        Icon(Icons.Filled.DeleteOutline, "Clear laps", Modifier.size(20.dp))
                    }
                }
            }) { index ->
                if (index != times.lastIndex) RowDivider(Modifier.padding(horizontal = 16.dp))
                HostRow {
                    Text("Lap ${index + 1}", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        if (fastest != slowest) {
                            if (times[index] == fastest) StatusBadge("Fastest", extendedColors.success, showDot = false)
                            if (times[index] == slowest) StatusBadge("Slowest", extendedColors.warning, showDot = false)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(stopwatchText(times[index]), style = NumberText.Small)
                        Text(
                            "Total ${stopwatchText(watch.laps[index])}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Reads the clock on every frame, and is the only part of the page that does. */
@Composable
private fun RunningTime(watch: StopwatchState) {
    val now by produceState(steadyNow(), watch.since) {
        value = steadyNow()
        while (watch.running) withFrameMillis { value = steadyNow() }
    }
    val elapsed = watch.elapsed(now)
    val text = stopwatchText(elapsed)
    Column {
        Text(
            if (watch.running) "Running" else if (watch.banked > 0) "Paused" else "Ready",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text, Modifier.padding(vertical = 4.dp), style = if (text.length <= 8) NumberText.Hero else NumberText.Large, maxLines = 1)
        Text(
            "Lap ${watch.laps.size + 1}: ${stopwatchText(elapsed - watch.currentLapFrom)}",
            style = NumberText.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun lapsText(watch: StopwatchState): String = watch.laps.indices.joinToString("\n") {
    "Lap ${it + 1}: ${stopwatchText(watch.lapTime(it))} (Total: ${stopwatchText(watch.laps[it])})"
}

/** "02:05.37", and from one hour on "1:02:05.37". */
internal fun stopwatchText(millis: Long): String {
    val time = millis.coerceAtLeast(0)
    val hours = time / 3_600_000
    val rest = String.format(Locale.US, "%02d:%02d.%02d", time / 60_000 % 60, time / 1000 % 60, time / 10 % 100)
    return if (hours > 0) "$hours:$rest" else rest
}
