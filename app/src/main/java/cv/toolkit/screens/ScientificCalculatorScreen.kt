package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.ToolScaffold
import cv.toolkit.ui.theme.NumberText

private enum class KeyLook { DIGIT, FUNCTION, OPERATOR, EQUALS }

/** [spoken] is what a screen reader says for keys that are only a symbol. */
private class CalcKey(val label: String, val look: KeyLook, val spoken: String? = null, val columns: Int = 1)

private fun functionKey(label: String, spoken: String? = null) = CalcKey(label, KeyLook.FUNCTION, spoken)
private fun operatorKey(label: String, spoken: String) = CalcKey(label, KeyLook.OPERATOR, spoken)
private fun digitKey(label: String, spoken: String? = null) = CalcKey(label, KeyLook.DIGIT, spoken)

private const val ANGLE = "angle"

private val keyRows = listOf(
    listOf(
        functionKey("MC", "Clear memory"), functionKey("MR", "Insert memory"), functionKey("M+", "Add to memory"),
        functionKey("M−", "Subtract from memory"), functionKey(ANGLE),
    ),
    listOf(functionKey("sin", "Sine"), functionKey("cos", "Cosine"), functionKey("tan", "Tangent"), functionKey("ln", "Natural logarithm"), functionKey("log", "Logarithm")),
    listOf(functionKey("√", "Square root"), functionKey("xʸ", "To the power of"), functionKey("n!", "Factorial"), functionKey("π", "Pi"), functionKey("e", "Euler's number")),
    listOf(functionKey("(", "Open bracket"), functionKey(")", "Close bracket"), functionKey("%", "Percent"), functionKey("±", "Change sign"), functionKey("Ans", "Last answer")),
    listOf(digitKey("7"), digitKey("8"), digitKey("9"), operatorKey("÷", "Divided by"), operatorKey("C", "Clear all")),
    listOf(digitKey("4"), digitKey("5"), digitKey("6"), operatorKey("×", "Times"), operatorKey("CE", "Clear last entry")),
    listOf(digitKey("1"), digitKey("2"), digitKey("3"), operatorKey("−", "Minus"), operatorKey("⌫", "Delete")),
    listOf(digitKey("0"), digitKey(".", "Point"), operatorKey("+", "Plus"), CalcKey("=", KeyLook.EQUALS, "Equals", columns = 2)),
)

private const val MAX_HISTORY = 50
private const val MAX_LENGTH = 300

@Composable
fun ScientificCalculatorScreen(navController: NavController) {
    var expression by rememberSaveable { mutableStateOf("") }
    var degrees by rememberSaveable { mutableStateOf(true) }
    var memory by rememberSaveable { mutableStateOf<Double?>(null) }
    var answer by rememberSaveable { mutableStateOf<Double?>(null) }
    /** True right after "=": the next digit starts over, the next operator goes on with the answer. */
    var finished by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    // Expression and result take turns, which a Bundle can hold as it is.
    var history by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var showHistory by rememberSaveable { mutableStateOf(false) }

    // While typing the result follows along; anything unfinished simply shows nothing yet.
    val live = remember(expression, degrees) {
        try {
            evaluate(expression, degrees)
        } catch (_: CalcException) {
            null
        }
    }

    fun edit(next: String) {
        if (next.length > MAX_LENGTH) return
        expression = next
        finished = false
        error = null
    }

    fun type(key: String) {
        val continues = key.length == 1 && key[0] in "+-×÷^!%"
        val value = answer
        val base = when {
            !finished -> expression
            continues && value != null -> asInput(value)
            else -> ""
        }
        edit(appendKey(base, key))
    }

    fun solve() {
        if (expression.isEmpty()) return
        try {
            val value = evaluate(expression, degrees)
            answer = value
            if (!finished) history = ArrayList((listOf(expression, calcText(value)) + history).take(MAX_HISTORY * 2))
            finished = true
            error = null
        } catch (e: CalcException) {
            error = e.message
        }
    }

    fun press(key: String) {
        when (key) {
            ANGLE -> {
                degrees = !degrees
                error = null
            }
            "MC" -> memory = null
            "MR" -> memory?.let { type(asInput(it)) }
            "M+" -> live?.let { memory = (memory ?: 0.0) + it }
            "M−" -> live?.let { memory = (memory ?: 0.0) - it }
            "sin", "cos", "tan", "ln", "log", "√" -> type("$key(")
            "xʸ" -> type("^")
            "n!" -> type("!")
            "−" -> type("-")
            "Ans" -> answer?.let { type(asInput(it)) }
            "±" -> edit(toggleSign(if (finished) answer?.let { asInput(it).removeSurrounding("(", ")") }.orEmpty() else expression))
            "C" -> edit("")
            "CE" -> edit(if (finished) "" else dropLastEntry(expression))
            "⌫" -> edit(if (finished) "" else dropLastKey(expression))
            "=" -> solve()
            else -> type(key)
        }
    }

    BackHandler(showHistory) { showHistory = false }

    ToolScaffold(
        stringResource(R.string.scientific_calc_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(live != null) { resultReport("Calculation", listOf("" to "${shownExpression(expression)} = ${live?.let(::calcText).orEmpty()}")) }
            IconButton(onClick = { showHistory = !showHistory }) {
                if (showHistory) Icon(Icons.Filled.Dialpad, "Show keys") else Icon(Icons.Filled.History, "Show history")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Display(
                mode = listOfNotNull(if (degrees) "Degrees" else "Radians", memory?.let { "Memory ${calcText(it)}" }).joinToString(" · "),
                expression = expression,
                result = live,
                error = error,
            )
            if (showHistory) {
                HistoryCard(history, Modifier.weight(1f), onClear = { history = arrayListOf() }) {
                    edit(it)
                    showHistory = false
                }
            } else {
                Keypad(degrees, Modifier.weight(1f), ::press)
            }
        }
    }
}

internal fun calcText(value: Double): String = formatDecimal(value, 12)

private fun shownExpression(expression: String) = expression.replace('-', '−')

@Composable
private fun Display(mode: String, expression: String, result: Double?, error: String?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Text(mode, style = MaterialTheme.typography.labelMedium, color = muted)
            // New digits appear at the end, so a long expression stays scrolled to it.
            Box(Modifier.fillMaxWidth().heightIn(min = 28.dp, max = 72.dp).verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                Text(
                    shownExpression(expression).ifEmpty { "0" },
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    style = NumberText.Medium,
                    color = muted,
                    textAlign = TextAlign.End,
                )
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                val text = result?.let(::calcText).orEmpty()
                CopyButton(text.replace(",", ""), Modifier.offset(x = (-14).dp), description = "Copy result")
                Text(
                    error ?: text,
                    Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = if (error != null) MaterialTheme.typography.bodyMedium else figureStyle(text.length),
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

private val keyGap = 8.dp
private const val KEY_COLUMNS = 5

@Composable
private fun Keypad(degrees: Boolean, modifier: Modifier, onKey: (String) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Fills the screen, but keys and the gap below them stay a full touch target; very short screens scroll.
        val keyHeight = ((maxHeight - keyGap * (keyRows.size - 1)) / keyRows.size).coerceIn(48.dp - keyGap, 72.dp)
        val keyWidth = (maxWidth - keyGap * (KEY_COLUMNS - 1)) / KEY_COLUMNS
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(keyGap)) {
            keyRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                    row.forEach { key -> KeyButton(key, degrees, Modifier.size(keyWidth * key.columns + keyGap * (key.columns - 1), keyHeight)) { onKey(key.label) } }
                }
            }
        }
    }
}

@Composable
private fun KeyButton(key: CalcKey, degrees: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (fill, ink) = when (key.look) {
        KeyLook.DIGIT -> scheme.surface to scheme.onSurface
        KeyLook.FUNCTION -> scheme.surfaceContainerHighest to scheme.onSurface
        KeyLook.OPERATOR -> scheme.secondaryContainer to scheme.onSecondaryContainer
        KeyLook.EQUALS -> scheme.primary to scheme.onPrimary
    }
    val spoken = if (key.label == ANGLE) "Angles in ${if (degrees) "degrees" else "radians"}, change" else key.spoken ?: key.label
    Surface(onClick, modifier.semantics { contentDescription = spoken }, shape = MaterialTheme.shapes.medium, color = fill, contentColor = ink) {
        Box(contentAlignment = Alignment.Center) {
            when {
                key.label == "⌫" -> Icon(Icons.AutoMirrored.Filled.Backspace, null)
                key.look == KeyLook.FUNCTION -> Text(
                    if (key.label == ANGLE) (if (degrees) "Deg" else "Rad") else key.label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
                else -> Text(key.label, style = NumberText.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun HistoryCard(history: List<String>, modifier: Modifier, onClear: () -> Unit, onPick: (String) -> Unit) {
    AppCard(modifier.fillMaxWidth()) {
        if (history.isEmpty()) {
            EmptyState(Icons.Filled.History, "Nothing calculated yet", message = "Every result you get with = is kept here.")
        } else {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("History", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onClear) { Text("Clear") }
            }
            LazyColumn {
                itemsIndexed(history.chunked(2)) { index, entry ->
                    if (index > 0) RowDivider(Modifier.padding(horizontal = 16.dp))
                    HostRow(onClick = { onPick(entry[0]) }) {
                        Column(Modifier.weight(1f)) {
                            Text(shownExpression(entry[0]), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(entry[1], style = NumberText.Medium)
                        }
                    }
                }
            }
        }
    }
}
