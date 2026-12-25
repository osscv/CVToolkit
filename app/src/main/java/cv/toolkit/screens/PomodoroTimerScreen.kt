package cv.toolkit.screens

import android.content.Context
import android.media.Ringtone
import android.media.RingtoneManager
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.Gauge
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.theme.NumberText
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class PomodoroPhase(val label: String) { FOCUS("Focus"), SHORT_BREAK("Short break"), LONG_BREAK("Long break") }

internal data class PomodoroPlan(
    val focusMinutes: Int = 25,
    val shortMinutes: Int = 5,
    val longMinutes: Int = 15,
    /** Focus sessions before the long break. */
    val rounds: Int = 4,
    val startNext: Boolean = false,
) {
    fun lengthOf(phase: PomodoroPhase): Long = 60_000L * when (phase) {
        PomodoroPhase.FOCUS -> focusMinutes
        PomodoroPhase.SHORT_BREAK -> shortMinutes
        PomodoroPhase.LONG_BREAK -> longMinutes
    }
}

/** While running only [endsAt] counts, a moment on the clock of [steadyNow], so time spent in other apps is included. */
internal data class PomodoroState(
    val phase: PomodoroPhase,
    val length: Long,
    val left: Long = length,
    val endsAt: Long? = null,
    /** Focus sessions finished since the last long break. */
    val done: Int = 0,
) {
    val running get() = endsAt != null
    val untouched get() = !running && left == length

    fun remaining(now: Long): Long = if (endsAt != null) (endsAt - now).coerceIn(0, length) else left
    fun started(now: Long) = if (running) this else copy(endsAt = now + left)
    fun paused(now: Long) = copy(left = remaining(now), endsAt = null)
    fun reset(plan: PomodoroPlan) = of(phase, plan, done)

    fun next(plan: PomodoroPlan): PomodoroState = when (phase) {
        PomodoroPhase.FOCUS -> of(if (done + 1 >= plan.rounds) PomodoroPhase.LONG_BREAK else PomodoroPhase.SHORT_BREAK, plan, done + 1)
        PomodoroPhase.SHORT_BREAK -> of(PomodoroPhase.FOCUS, plan, done)
        PomodoroPhase.LONG_BREAK -> of(PomodoroPhase.FOCUS, plan, 0)
    }

    /** Moves past every phase that has ended by [now]. */
    fun caughtUp(now: Long, plan: PomodoroPlan): PomodoroState {
        var state = this
        while (true) {
            val end = state.endsAt ?: return state
            if (end > now) return state
            state = state.next(plan)
            if (!plan.startNext) return state
            state = state.started(end)
        }
    }

    companion object {
        fun of(phase: PomodoroPhase, plan: PomodoroPlan, done: Int = 0) = PomodoroState(phase, plan.lengthOf(phase), done = done)
    }
}

private class PomodoroStore(private val context: Context) {
    private val file = context.getSharedPreferences("pomodoro", Context.MODE_PRIVATE)

    fun plan() = PomodoroPlan(
        file.getInt("focus", 25),
        file.getInt("short", 5),
        file.getInt("long", 15),
        file.getInt("rounds", 4),
        file.getBoolean("startNext", false),
    )

    fun save(plan: PomodoroPlan) = file.edit {
        putInt("focus", plan.focusMinutes)
        putInt("short", plan.shortMinutes)
        putInt("long", plan.longMinutes)
        putInt("rounds", plan.rounds)
        putBoolean("startNext", plan.startNext)
    }

    fun state(plan: PomodoroPlan): PomodoroState {
        val phase = PomodoroPhase.entries.getOrElse(file.getInt("phase", 0)) { PomodoroPhase.FOCUS }
        val fresh = PomodoroState.of(phase, plan, file.getInt("done", 0))
        if (file.getInt("boot", -1) != bootNumber(context)) return fresh
        val length = file.getLong("length", fresh.length)
        return fresh.copy(
            length = length,
            left = file.getLong("left", length).coerceIn(0, length),
            endsAt = file.getLong("endsAt", 0).takeIf { it > 0 },
        ).caughtUp(steadyNow(), plan)
    }

    fun save(state: PomodoroState) = file.edit {
        putInt("phase", state.phase.ordinal)
        putInt("done", state.done)
        putInt("boot", bootNumber(context))
        putLong("length", state.length)
        putLong("left", state.left)
        putLong("endsAt", state.endsAt ?: 0)
    }

    var sound: Boolean
        get() = file.getBoolean("sound", true)
        set(value) {
            file.edit { putBoolean("sound", value) }
        }

    var screenOn: Boolean
        get() = file.getBoolean("screenOn", true)
        set(value) {
            file.edit { putBoolean("screenOn", value) }
        }
}

@Composable
fun PomodoroTimerScreen(navController: NavController) {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val store = remember { PomodoroStore(context) }
    var plan by remember { mutableStateOf(store.plan()) }
    var timer by remember { mutableStateOf(store.state(plan)) }
    var sound by remember { mutableStateOf(store.sound) }
    var screenOn by remember { mutableStateOf(store.screenOn) }
    val signal = remember { EndSignal(context) }

    fun change(next: PomodoroState) {
        timer = next
        store.save(next)
    }

    fun changePlan(next: PomodoroPlan) {
        val fresh = timer.untouched
        plan = next
        store.save(next)
        // A timer that hasn't been started takes the new length at once; a running one keeps its own.
        if (fresh) change(timer.reset(next))
    }

    LaunchedEffect(timer.endsAt) {
        val end = timer.endsAt ?: return@LaunchedEffect
        // Short waits, because a long one would stand still while the phone sleeps.
        while (steadyNow() < end) delay((end - steadyNow()).coerceIn(1, 1000))
        val late = steadyNow() - end
        change(timer.caughtUp(steadyNow(), plan))
        if (late < 5000) {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            if (sound) signal.play()
        }
    }
    DisposableEffect(Unit) { onDispose { signal.stop() } }
    val holdScreen = timer.running && screenOn
    DisposableEffect(holdScreen) {
        view.keepScreenOn = holdScreen
        onDispose { view.keepScreenOn = false }
    }

    ToolPage(stringResource(R.string.pomodoro_timer_title), { navController.popBackStack() }) {
        SectionCard(
            title = timer.phase.label,
            trailing = {
                IconButton(onClick = { change(timer.reset(plan)) }, enabled = !timer.untouched) {
                    Icon(Icons.Filled.Refresh, "Start this part over", Modifier.size(20.dp))
                }
                IconButton(onClick = {
                    val next = timer.next(plan)
                    change(if (timer.running) next.started(steadyNow()) else next)
                }) { Icon(Icons.Filled.SkipNext, "Skip to the next part", Modifier.size(20.dp)) }
            },
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { TimeRing(timer, plan.rounds) }
            if (timer.running) {
                ActionButton("Pause", { change(timer.paused(steadyNow())) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Pause)
            } else {
                ActionButton(
                    if (timer.untouched) "Start" else "Resume",
                    { change(timer.started(steadyNow())) },
                    Modifier.fillMaxWidth(),
                    icon = Icons.Filled.PlayArrow,
                )
            }
        }
        SectionCard(title = "Lengths") {
            MinutesSlider("Focus", plan.focusMinutes, 90) { changePlan(plan.copy(focusMinutes = it)) }
            MinutesSlider("Short break", plan.shortMinutes, 30) { changePlan(plan.copy(shortMinutes = it)) }
            MinutesSlider("Long break", plan.longMinutes, 60) { changePlan(plan.copy(longMinutes = it)) }
            AppSlider(
                "Sessions before a long break",
                plan.rounds.toFloat(),
                { changePlan(plan.copy(rounds = it.roundToInt())) },
                "${plan.rounds}",
                valueRange = 2f..8f,
                steps = 5,
            )
        }
        SectionCard(title = "When time is up") {
            Column {
                SwitchRow("Start the next part", plan.startNext, { changePlan(plan.copy(startNext = it)) })
                SwitchRow(
                    "Play a sound",
                    sound,
                    {
                        sound = it
                        store.sound = it
                    },
                    subtitle = "Only while this page is open. The time goes on either way.",
                )
                SwitchRow("Keep the screen on", screenOn, {
                    screenOn = it
                    store.screenOn = it
                })
            }
        }
    }
}

@Composable
private fun MinutesSlider(label: String, minutes: Int, max: Int, onChange: (Int) -> Unit) {
    AppSlider(label, minutes.toFloat(), { onChange(it.roundToInt()) }, "$minutes min", valueRange = 1f..max.toFloat())
}

@Composable
private fun TimeRing(timer: PomodoroState, rounds: Int) {
    val now by produceState(steadyNow(), timer) {
        value = steadyNow()
        while (timer.running) {
            delay(200)
            value = steadyNow()
        }
    }
    val left = timer.remaining(now)
    val focusing = timer.phase == PomodoroPhase.FOCUS
    Gauge(
        if (timer.length > 0) left.toFloat() / timer.length else 0f,
        color = if (focusing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
    ) {
        Text(countdownText(left), style = NumberText.Hero, maxLines = 1)
        Text(
            if (focusing) "Session ${min(timer.done + 1, rounds)} of $rounds" else "${timer.done} of $rounds done",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(
        Modifier.clearAndSetSemantics { contentDescription = "${timer.done} of $rounds focus sessions done" },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(rounds) { index ->
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (index < timer.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

/** Whole seconds, rounded up, so it starts at 25:00 and the end comes right after 00:01. */
internal fun countdownText(millis: Long): String {
    val seconds = (millis + 999) / 1000
    return String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
}

/** The phone's own notification sound, at the volume the user chose for notifications. */
private class EndSignal(private val context: Context) {
    private var playing: Ringtone? = null

    fun play() {
        stop()
        // Phones without a default sound, or with a broken one, stay silent.
        playing = try {
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, sound)?.also { it.play() }
        } catch (_: Exception) {
            null
        }
    }

    fun stop() {
        playing?.stop()
        playing = null
    }
}
