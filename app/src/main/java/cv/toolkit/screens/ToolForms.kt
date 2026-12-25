package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.NumberText
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/** The answer of a converter: label, big figure, optional line under it, copy on the right. */
@Composable
internal fun ResultFigure(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    copy: String = value,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AppCard(modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = if (extra == null) 16.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                SelectionContainer { Text(value, style = figureStyle(value.length)) }
                if (note != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            CopyButton(copy, description = "Copy result")
        }
        if (extra != null) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = extra,
            )
        }
    }
}

/** One form of a value: its name, the value in full width, and copy. [copy] is what lands in the clipboard. */
@Composable
internal fun CopyRow(label: String, value: String, copy: String = value, mono: Boolean = true) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Text(value.ifEmpty { "–" }, style = if (mono) MonoText.Body else MaterialTheme.typography.titleSmall)
            }
        }
        // Pulls the icon onto the card's right edge instead of half a touch target inside it.
        CopyButton(copy, Modifier.offset(x = 14.dp), description = "Copy $label")
    }
}

/** Several [CopyRow]s in one card. */
@Composable
internal fun CopyRowsCard(title: String, rows: List<Pair<String, String>>, modifier: Modifier = Modifier, mono: Boolean = true) {
    SectionCard(modifier, title = title) {
        Column {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) RowDivider()
                CopyRow(label, value, mono = mono)
            }
        }
    }
}

/** Card for tappable rows ([HostRow]) that run from edge to edge, under a title on the usual 16 dp line. */
@Composable
internal fun RowsCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    AppCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
            Text(title, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Card with one value per row, each with its own copy button; the title row copies all of them. */
internal fun LazyListScope.valueRows(title: String, values: List<String>, leading: (@Composable (String) -> Unit)? = null) {
    if (values.isEmpty()) return
    cardRows("values", values.withIndex().toList(), { it.index }, header = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (values.size > 1) CopyButton(values.joinToString("\n"), Modifier.offset(x = 12.dp), description = "Copy all")
        }
    }) { (index, value) ->
        if (index > 0) RowDivider(Modifier.padding(horizontal = 16.dp))
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (leading != null) {
                leading(value)
                Spacer(Modifier.width(14.dp))
            }
            Text(value, Modifier.weight(1f).padding(vertical = 8.dp), style = MonoText.Body)
            CopyButton(value)
        }
    }
}

/** Two pickers under each other with a swap button that belongs to both. */
@Composable
internal fun SwapFields(onSwap: () -> Unit, from: @Composable () -> Unit, to: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            from()
            to()
        }
        IconButton(onClick = onSwap, modifier = Modifier.offset(x = 12.dp)) { Icon(Icons.Filled.SwapVert, "Swap", Modifier.size(20.dp)) }
    }
}

/** Whole number from 1 to [max]. The limit is always shown; it turns red once [checked] and wrong. */
@Composable
internal fun CountField(label: String, value: String, max: Int, checked: Boolean, onGo: () -> Unit, onChange: (String) -> Unit) {
    val invalid = checked && countIn(value, max) == null
    AppTextField(
        value = value,
        onValueChange = { text -> onChange(text.filter { it.isDigit() }.take(4)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text("1") },
        supportingText = { Text("From 1 to $max") },
        isError = invalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
    )
}

internal fun countIn(text: String, max: Int): Int? = text.toIntOrNull()?.takeIf { it in 1..max }

/** Empties a field. Stands at its end while there is something in it. */
@Composable
internal fun ClearButton(onClear: () -> Unit) {
    IconButton(onClick = onClear) { Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp)) }
}

/** Number keyboards often have no minus key, so fields that may be negative get this at the end. */
@Composable
internal fun SignButton(value: String, onChange: (String) -> Unit) {
    val negative = value.startsWith("-") || value.startsWith("\u2212")
    IconButton(onClick = { onChange(if (negative) value.drop(1) else "-$value") }) {
        Text(
            "\u00B1",
            Modifier.clearAndSetSemantics { contentDescription = if (negative) "Make positive" else "Make negative" },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Largest style that keeps a figure of [length] characters on one line of a narrow phone. */
@Composable
internal fun figureStyle(length: Int): TextStyle = when {
    length <= 6 -> NumberText.Hero
    length <= 9 -> MaterialTheme.typography.displaySmall
    length <= 12 -> NumberText.Large
    else -> NumberText.Medium
}

// ─── Text that survives recreation ──────────────────────────────────────────

/** Like the saver behind rememberTextInput: too much saved text would close the app. */
private const val MAX_SAVED_EDITOR_TEXT = 100_000

internal val LongTextFieldSaver: Saver<TextFieldValue, ArrayList<Any>> = Saver(
    save = { value ->
        if (value.text.length > MAX_SAVED_EDITOR_TEXT) null
        else arrayListOf<Any>(value.text, value.selection.start, value.selection.end)
    },
    restore = { TextFieldValue(it[0] as String, TextRange(it[1] as Int, it[2] as Int)) },
)

// ─── Numbers ────────────────────────────────────────────────────────────────

private val numberPattern = Regex("""[-+]?(\d+\.?\d*|\.\d+)([eE][-+]?\d+)?""")

/**
 * Reads a typed number with either decimal mark: "1.5", "1,5", "1,234.5", "1.234,5" and "1 234,5".
 * A single comma is a decimal mark; repeated ones group thousands. Null when it is not a number.
 */
internal fun parseDecimal(text: String): Double? {
    val compact = buildString {
        for (c in text.trim()) when {
            c.isDigit() -> append(Character.digit(c, 10))
            c.isWhitespace() || c == '\u00A0' || c == '\u202F' || c == '_' || c == '\'' -> Unit
            c == '\u2212' -> append('-')
            c == '\u066B' -> append('.')
            else -> append(c)
        }
    }
    val commas = compact.count { it == ',' }
    val dots = compact.count { it == '.' }
    val normal = when {
        commas > 0 && dots > 0 ->
            if (compact.lastIndexOf(',') > compact.lastIndexOf('.')) compact.replace(".", "").replace(',', '.')
            else compact.replace(",", "")
        commas == 1 -> compact.replace(',', '.')
        commas > 1 -> compact.replace(",", "")
        dots > 1 -> compact.replace(".", "")
        else -> compact
    }
    if (!numberPattern.matches(normal)) return null
    return normal.toDouble().takeIf { it.isFinite() }
}

/**
 * Up to [significant] digits without trailing zeros. Very large and very small values switch to
 * "1.5e21". The decimal mark is always a point, so the text can be pasted back into any tool.
 */
internal fun formatDecimal(value: Double, significant: Int = 10, grouping: Boolean = true): String {
    if (value.isNaN()) return "–"
    if (value.isInfinite()) return if (value > 0) "∞" else "-∞"
    if (value == 0.0) return "0"
    val size = abs(value)
    if (size >= 1e15 || size < 1e-6) {
        val (mantissa, exponent) = String.format(Locale.US, "%.${significant - 1}e", value).split('e')
        val digits = if ('.' in mantissa) mantissa.trimEnd('0').trimEnd('.') else mantissa
        return "${digits}e${exponent.toInt()}"
    }
    // Digits before the point are never rounded away: 1 TB is 1,099,511,627,776 bytes.
    val whole = if (size >= 1) log10(size).toInt() + 1 else 0
    val rounded = BigDecimal(value).round(MathContext(max(significant, whole), RoundingMode.HALF_UP))
    val pattern = (if (grouping) "#,##0." else "0.") + "#".repeat(24)
    return DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(rounded)
}

/** "1 page", "12 pages", "1,204 words". */
internal fun countOf(count: Int, singular: String, plural: String = singular + "s"): String =
    if (count == 1) "1 $singular" else String.format(Locale.US, "%,d %s", count, plural)

/** File size with one decimal from KB up: "820 B", "1.4 MB". */
internal fun fileSizeText(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
