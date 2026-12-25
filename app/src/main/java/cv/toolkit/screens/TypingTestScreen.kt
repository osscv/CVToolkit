package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.Metric
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import cv.toolkit.ui.theme.NumberText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

internal enum class TypingMode(val label: String) { WORDS("Words"), SENTENCES("Sentences"), PARAGRAPHS("Paragraphs") }

internal enum class TypingLevel(val label: String) { EASY("Easy"), MEDIUM("Medium"), HARD("Hard") }

private enum class TypingLength(val label: String, val seconds: Int?) {
    THIRTY("30 s", 30),
    SIXTY("60 s", 60),
    TWO_MINUTES("120 s", 120),
    WHOLE_TEXT("Whole text", null),
}

private enum class TypingStage { READY, RUNNING, DONE }

/** More words are added this many characters before a timed test would run out of text. */
private const val TEXT_AHEAD = 200

/** Longest piece one key, swipe or suggestion can add. Anything longer was pasted. */
private const val LONGEST_ENTRY = 30

@Composable
fun TypingTestScreen(navController: NavController) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var mode by rememberSaveable { mutableStateOf(TypingMode.WORDS) }
    var level by rememberSaveable { mutableStateOf(TypingLevel.MEDIUM) }
    var length by rememberSaveable { mutableStateOf(TypingLength.SIXTY) }
    var stage by rememberSaveable { mutableStateOf(TypingStage.READY) }
    var run by rememberSaveable(stateSaver = typingRunSaver) { mutableStateOf(TypingRun(typingText(mode, level, Random))) }
    var startedAt by rememberSaveable { mutableLongStateOf(0L) }
    var elapsed by rememberSaveable { mutableLongStateOf(0L) }
    var field by remember { mutableStateOf(TextFieldValue(run.typed, TextRange(run.typed.length))) }

    fun prepare(text: String = typingText(mode, level, Random)) {
        stage = TypingStage.READY
        run = TypingRun(text)
        elapsed = 0
        field = TextFieldValue()
    }

    fun finish() {
        elapsed = (steadyNow() - startedAt).let { passed -> length.seconds?.let { minOf(passed, it * 1000L) } ?: passed }
        stage = TypingStage.DONE
        focusManager.clearFocus()
    }

    fun type(next: TextFieldValue) {
        if (stage == TypingStage.DONE) return
        if (next.text.length - run.typed.length > LONGEST_ENTRY) return
        // The field itself is invisible, so its cursor has to stay at the end.
        val text = next.text.take(run.target.length)
        field = if (text == next.text) next.copy(selection = TextRange(text.length)) else TextFieldValue(text, TextRange(text.length))
        if (stage == TypingStage.READY && text.isNotEmpty()) {
            stage = TypingStage.RUNNING
            startedAt = steadyNow()
        }
        run = run.typedTo(text)
        if (length.seconds != null && run.typed.length > run.target.length - TEXT_AHEAD) {
            run = run.copy(target = run.target + " " + typingText(mode, level, Random))
        }
        if (run.typed.length == run.target.length) finish()
    }

    LaunchedEffect(stage) {
        while (stage == TypingStage.RUNNING) {
            elapsed = steadyNow() - startedAt
            val limit = length.seconds
            if (limit != null && elapsed >= limit * 1000L) finish()
            delay(100)
        }
    }

    val test = "${mode.label}, ${level.label.lowercase()}, ${length.label.lowercase()}"

    ToolPage(
        stringResource(R.string.typing_test_title),
        { navController.popBackStack() },
        actions = {
            when (stage) {
                TypingStage.READY -> Unit
                TypingStage.RUNNING -> IconButton(onClick = { prepare() }) { Icon(Icons.Filled.Refresh, "Start over with a new text") }
                TypingStage.DONE -> ShareResultAction(true) {
                    resultReport("Typing test", listOf("Speed" to "${wordsPerMinute(run.correct, elapsed)} words per minute") + resultRows(run, elapsed) + ("Test" to test))
                }
            }
        },
    ) {
        if (stage == TypingStage.DONE) {
            Results(run, elapsed, test)
            ActionRow {
                ActionButton("Same text", { prepare(run.target) }, Modifier.weight(1f), ActionTone.SECONDARY)
                ActionButton("New test", { prepare() }, Modifier.weight(1f))
            }
            return@ToolPage
        }
        if (stage == TypingStage.READY) {
            SectionCard {
                PillTabs(TypingMode.entries, mode, {
                    mode = it
                    prepare()
                }) { it.label }
                Labelled("Difficulty") {
                    ChipSelector(TypingLevel.entries, level, {
                        level = it
                        prepare()
                    }) { it.label }
                }
                Labelled("Length") { ChipSelector(TypingLength.entries, length, { length = it }) { it.label } }
            }
        } else {
            Progress(run, elapsed, length.seconds)
        }
        SectionCard {
            TypingField(run, field, focus, ::type)
            if (stage == TypingStage.READY) {
                HintText("The time starts with your first key.")
                ActionButton("Start typing", {
                    focus.requestFocus()
                    keyboard?.show()
                }, Modifier.fillMaxWidth())
            } else {
                ActionButton("Stop", ::finish, Modifier.fillMaxWidth(), ActionTone.DANGER, Icons.Filled.Stop)
            }
        }
    }
}

@Composable
private fun Progress(run: TypingRun, elapsed: Long, limit: Int?) {
    SectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric("Speed", wordsPerMinute(run.correct, elapsed).toString(), Modifier.weight(1f), unit = "wpm")
            Metric("Accuracy", "${run.accuracy}%", Modifier.weight(1f))
            if (limit != null) {
                Metric("Time left", countdownText((limit * 1000L - elapsed).coerceAtLeast(0)), Modifier.weight(1f))
            } else {
                Metric("Time", countdownText(elapsed), Modifier.weight(1f))
            }
        }
        ProgressBar(if (limit != null) elapsed / (limit * 1000f) else run.typed.length.toFloat() / run.target.length)
    }
}

@Composable
private fun Results(run: TypingRun, elapsed: Long, test: String) {
    val speed = wordsPerMinute(run.correct, elapsed)
    SectionCard(title = typingVerdict(speed, run.accuracy)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("$speed", Modifier.alignByBaseline(), style = NumberText.Hero)
            Text("words per minute", Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    StatGrid(resultRows(run, elapsed).map { (label, value) -> Stat(label, value) })
    HintText(test)
}

private fun resultRows(run: TypingRun, elapsed: Long): List<Pair<String, String>> = listOf(
    "Accuracy" to "${run.accuracy}%",
    "Wrong keys" to "${run.misses}",
    "Time" to countdownText(elapsed),
    "Characters" to "${run.typed.length}",
)

/** The text to type. An invisible field on top of it takes the keys, so it is typed right where it stands. */
@Composable
private fun TypingField(run: TypingRun, field: TextFieldValue, focus: FocusRequester, onType: (TextFieldValue) -> Unit) {
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val style = MaterialTheme.typography.titleMedium
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    val at = run.typed.length

    // The line being typed stays second from the top.
    LaunchedEffect(at, layout) {
        val lines = layout ?: return@LaunchedEffect
        if (at > lines.layoutInput.text.length) return@LaunchedEffect
        scroll.animateScrollTo(lines.getLineTop((lines.getLineForOffset(at) - 1).coerceAtLeast(0)).roundToInt())
    }
    Box(Modifier.fillMaxWidth().height(lineHeight * 5)) {
        // Taps and drags belong to the field above, so only the code scrolls.
        Text(
            markedText(run),
            Modifier.fillMaxWidth().verticalScroll(scroll, enabled = false),
            style = style,
            onTextLayout = { layout = it },
        )
        BasicTextField(
            value = field,
            onValueChange = onType,
            modifier = Modifier.matchParentSize().alpha(0f).focusRequester(focus).semantics { contentDescription = "Type the text shown here" },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Next,
            ),
            // Enter counts as the key for a new paragraph.
            keyboardActions = KeyboardActions(onNext = { onType(TextFieldValue(run.typed + " ", TextRange(run.typed.length + 1))) }),
        )
    }
}

@Composable
private fun markedText(run: TypingRun): AnnotatedString {
    val right = SpanStyle(color = extendedColors.success)
    // Mistakes are underlined as well, for people who can't tell the two colours apart.
    val wrong = SpanStyle(
        color = MaterialTheme.colorScheme.onErrorContainer,
        background = MaterialTheme.colorScheme.errorContainer,
        textDecoration = TextDecoration.Underline,
    )
    val current = SpanStyle(background = MaterialTheme.colorScheme.primaryContainer, color = MaterialTheme.colorScheme.onPrimaryContainer)
    val ahead = SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)
    return remember(run, right, wrong, current, ahead) {
        buildAnnotatedString {
            append(run.target)
            val typed = run.typed.length
            var start = 0
            while (start < typed) {
                val hit = run.isHit(start)
                var end = start + 1
                while (end < typed && run.isHit(end) == hit) end++
                addStyle(if (hit) right else wrong, start, end)
                start = end
            }
            if (typed < run.target.length) addStyle(current, typed, typed + 1)
            if (typed + 1 < run.target.length) addStyle(ahead, typed + 1, run.target.length)
        }
    }
}

// ─── The test itself ────────────────────────────────────────────────────────

/** [hits] and [misses] count keys, so a corrected mistake still costs accuracy. */
internal data class TypingRun(val target: String, val typed: String = "", val hits: Int = 0, val misses: Int = 0) {
    val correct: Int get() = typed.indices.count { isHit(it) }

    /** Share of right keys in percent. */
    val accuracy: Int get() = if (hits + misses == 0) 100 else (hits * 100.0 / (hits + misses)).toInt()

    fun isHit(index: Int): Boolean = sameKey(typed[index], target[index])

    /** The state after the field changed to [next], which may add or remove several characters at once. */
    fun typedTo(next: String): TypingRun {
        val text = next.take(target.length)
        val kept = typed.commonPrefixWith(text).length
        val right = (kept until text.length).count { sameKey(text[it], target[it]) }
        return copy(typed = text, hits = hits + right, misses = misses + (text.length - kept - right))
    }

    /** Paragraphs are separated by a line break, which the space bar types as well. */
    private fun sameKey(typed: Char, wanted: Char) = typed == wanted || (wanted == '\n' && typed == ' ')
}

private val typingRunSaver = Saver<TypingRun, ArrayList<Any>>(
    save = { arrayListOf(it.target, it.typed, it.hits, it.misses) },
    restore = { TypingRun(it[0] as String, it[1] as String, it[2] as Int, it[3] as Int) },
)

/** Five characters count as one word. In the first two seconds the figure would only jump around. */
internal fun wordsPerMinute(correct: Int, millis: Long): Int =
    if (millis < 2000) 0 else (correct / 5.0 / (millis / 60_000.0)).roundToInt()

internal fun typingVerdict(speed: Int, accuracy: Int): String = when {
    speed >= 80 && accuracy >= 95 -> "Excellent typist"
    speed >= 60 && accuracy >= 90 -> "Great job"
    speed >= 40 && accuracy >= 85 -> "Good effort"
    speed >= 25 -> "Keep practicing"
    else -> "Practice makes perfect"
}

internal fun typingText(mode: TypingMode, level: TypingLevel, random: Random): String = when (mode) {
    TypingMode.WORDS -> when (level) {
        TypingLevel.EASY -> easyWords
        TypingLevel.MEDIUM -> easyWords + mediumWords
        TypingLevel.HARD -> mediumWords + hardWords
    }.shuffled(random).take(50).joinToString(" ")
    TypingMode.SENTENCES -> sentenceBank.shuffled(random).take(
        when (level) {
            TypingLevel.EASY -> 3
            TypingLevel.MEDIUM -> 5
            TypingLevel.HARD -> 8
        },
    ).joinToString(" ")
    TypingMode.PARAGRAPHS -> paragraphBank.shuffled(random).take(level.ordinal + 1).joinToString("\n")
}
