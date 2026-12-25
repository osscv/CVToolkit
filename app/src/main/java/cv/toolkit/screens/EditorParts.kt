package cv.toolkit.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppFilterChip
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.StatusBadge
import cv.toolkit.ui.theme.MonoText
import cv.toolkit.ui.theme.extendedColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

// The pieces the text and the Markdown editor have in common.

// ─── Top bar and file line ──────────────────────────────────────────────────

/** Save, and a menu with the other things a file can do. [more] adds the entries of one editor; it gets a function that closes the menu. */
@Composable
internal fun RowScope.EditorActions(
    files: DocumentFiles,
    document: TextDocument,
    more: @Composable (close: () -> Unit) -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }

    @Composable
    fun Entry(text: String, action: () -> Unit) {
        DropdownMenuItem(
            text = { Text(text) },
            onClick = {
                open = false
                action()
            },
        )
    }

    IconButton(onClick = files.save, enabled = !document.busy) { Icon(Icons.Filled.Save, "Save") }
    Column {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "More options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Entry("New", files.new)
            Entry("Open", files.open)
            Entry("Save as", files.saveAs)
            more { open = false }
        }
    }
}

/** File name, how it is stored, and whether there is something to save. */
@Composable
internal fun DocumentLine(document: TextDocument) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                document.name ?: "New file",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            document.size?.let { size ->
                Text(
                    "${document.format.charset.name()} · ${fileSizeText(size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            document.busy -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            document.modified -> StatusBadge("Not saved", extendedColors.warning)
        }
    }
}

/** Other apps can only be handed so much text at once; more than this would close the app. */
private const val MAX_HANDED_TEXT = 200_000

/** Runs [action] with [text], or says why that isn't possible. */
internal fun handOver(text: String, onNotice: (String) -> Unit, action: (String) -> Unit) {
    if (text.length > MAX_HANDED_TEXT) onNotice("This text is too long for that. Save it as a file instead.") else action(text)
}

// ─── Tool row ───────────────────────────────────────────────────────────────

@Composable
internal fun EditorTool(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        // A disabled button brings its own faded colour.
        if (enabled) Icon(icon, description, tint = tint) else Icon(icon, description)
    }
}

/** Undo, redo and find, which every editor starts its tool row with. */
@Composable
internal fun EditorBasics(document: TextDocument) {
    EditorTool(Icons.AutoMirrored.Filled.Undo, "Undo", document::undo, document.canUndo)
    EditorTool(Icons.AutoMirrored.Filled.Redo, "Redo", document::redo, document.canRedo)
    EditorTool(Icons.Filled.Search, "Find and replace", { document.search.open = true })
}

/** "Line 3 of 120 · 1,204 words · 8,300 characters". Words are counted once the typing pauses. */
@Composable
internal fun EditorCounts(document: TextDocument, view: EditorView, modifier: Modifier = Modifier) {
    val text = document.text
    val words by produceState(0, text) {
        delay(300)
        value = withContext(Dispatchers.Default) { wordsOf(text).size }
    }
    val starts = view.lines?.starts
    val line = if (starts == null) 1 else lineAt(starts, document.value.selection.end) + 1
    Text(
        listOf(
            String.format(Locale.US, "Line %,d of %,d", line, starts?.size ?: 1),
            countOf(words, "word"),
            countOf(text.length, "character"),
        ).joinToString(" · "),
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// ─── Text field ─────────────────────────────────────────────────────────────

/** The laid out text and where its lines begin. */
internal class EditorLines(val layout: TextLayoutResult) {
    val starts: IntArray = lineStarts(layout.layoutInput.text.text)
}

/** Where an editor is scrolled to and what it shows. */
internal class EditorView {
    val vertical = ScrollState(0)
    val horizontal = ScrollState(0)
    var lines by mutableStateOf<EditorLines?>(null)
    var target by mutableStateOf<Int?>(null)

    /** Scrolls until the character at [offset] is visible. */
    fun reveal(offset: Int) {
        target = offset
    }
}

@Composable
internal fun EditorField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    view: EditorView,
    placeholder: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MonoText.Body,
    wrap: Boolean = true,
    lineNumbers: Boolean = false,
    matches: TextMatches? = null,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val matchColor = extendedColors.warning.copy(alpha = 0.25f)
    val currentColor = extendedColors.warning.copy(alpha = 0.6f)
    val lines = view.lines
    val digits = max(2, (lines?.starts?.size ?: 1).toString().length)
    val numberWidth = remember(digits, style, density) {
        with(density) { measurer.measure("0".repeat(digits), style).size.width.toDp() }
    }
    val selected = value.selection

    LaunchedEffect(view.target, lines, wrap) {
        val offset = view.target ?: return@LaunchedEffect
        val layout = lines?.layout ?: return@LaunchedEffect
        if (offset <= layout.layoutInput.text.length) {
            val spot = layout.getCursorRect(offset)
            view.vertical.animateScrollTo((spot.top - view.vertical.viewportSize / 3f).roundToInt().coerceAtLeast(0))
            if (!wrap) view.horizontal.animateScrollTo((spot.left - view.horizontal.viewportSize / 3f).roundToInt().coerceAtLeast(0))
        }
        view.target = null
    }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxSize().verticalScroll(view.vertical)
            .drawBehind {
                val shown = view.lines
                if (lineNumbers && shown != null) {
                    drawLineNumbers(shown, view.vertical, measurer, style.copy(color = quiet), (12.dp + numberWidth).toPx(), EDITOR_TOP.toPx())
                }
            }
            .padding(start = if (lineNumbers) numberWidth + 24.dp else 16.dp)
            .then(if (wrap) Modifier else Modifier.horizontalScroll(view.horizontal))
            .padding(top = EDITOR_TOP, end = 16.dp, bottom = EDITOR_TOP)
            .drawBehind {
                val shown = view.lines
                if (matches != null && shown != null) {
                    drawMatches(shown.layout, matches, view.vertical, EDITOR_TOP.toPx()) { start -> if (start == selected.min && !selected.collapsed) currentColor else matchColor }
                }
            },
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        onTextLayout = { view.lines = EditorLines(it) },
        decorationBox = { field ->
            if (value.text.isEmpty()) Text(placeholder, style = style, color = quiet)
            field()
        },
    )
}

private val EDITOR_TOP = 12.dp

/** Numbers the lines of the text, not the rows on screen, and draws only those in view. */
private fun DrawScope.drawLineNumbers(lines: EditorLines, scroll: ScrollState, measurer: TextMeasurer, style: TextStyle, right: Float, top: Float) {
    val layout = lines.layout
    val firstRow = layout.getLineForVerticalPosition((scroll.value - top).coerceAtLeast(0f))
    val bottom = scroll.value + scroll.viewportSize
    for (index in lineAt(lines.starts, layout.getLineStart(firstRow)) until lines.starts.size) {
        val row = layout.getLineForOffset(lines.starts[index])
        if (top + layout.getLineTop(row) > bottom) break
        val number = measurer.measure("${index + 1}", style)
        drawText(number, topLeft = Offset(right - number.size.width, top + layout.getLineBaseline(row) - number.firstBaseline))
    }
}

private fun DrawScope.drawMatches(layout: TextLayoutResult, matches: TextMatches, scroll: ScrollState, top: Float, color: (start: Int) -> Color) {
    // While typing, the search is a moment behind the text.
    if (layout.layoutInput.text.text != matches.text) return
    val from = layout.getLineStart(layout.getLineForVerticalPosition((scroll.value - top).coerceAtLeast(0f)))
    val to = layout.getLineEnd(layout.getLineForVerticalPosition(scroll.value - top + scroll.viewportSize))
    for (start in matches.starts) {
        if (start + matches.length < from) continue
        if (start > to) break
        drawPath(layout.getPathForRange(start, start + matches.length), color(start))
    }
}

/** Offset of the first character of every line. */
internal fun lineStarts(text: String): IntArray {
    val starts = IntArray(text.count { it == '\n' } + 1)
    var line = 1
    for (index in text.indices) {
        if (text[index] == '\n') starts[line++] = index + 1
    }
    return starts
}

/** Index of the line that holds the character at [offset]. */
internal fun lineAt(starts: IntArray, offset: Int): Int {
    val found = starts.binarySearch(offset)
    return if (found >= 0) found else -found - 2
}

private val listStart = Regex("""^(\s*)(?:([-*+])|(\d{1,9})([.)]))\s+(\[[ xX]\]\s+)?""")

/**
 * [new], but when a line break was typed the next line starts like the one before it: with the same
 * indent and, for [lists], the next list mark. Enter in an empty list item ends the list instead.
 */
internal fun continued(old: TextFieldValue, new: TextFieldValue, lists: Boolean = false): TextFieldValue {
    val cursor = new.selection.end
    val typedBreak = new.selection.collapsed && cursor > 0 && new.text[cursor - 1] == '\n' &&
        old.selection.min == cursor - 1 && new.text.length == old.text.length - old.selection.length + 1
    if (!typedBreak) return new
    val lineStart = new.text.lastIndexOf('\n', cursor - 2) + 1
    val line = new.text.substring(lineStart, cursor - 1)
    val item = if (lists) listStart.find(line) else null
    if (item != null && item.value.length == line.length) {
        return TextFieldValue(new.text.removeRange(lineStart, cursor), TextRange(lineStart))
    }
    val opening = if (item == null) line.takeWhile { it == ' ' || it == '\t' } else {
        val (indent, bullet, number, sign, box) = item.destructured
        indent + bullet.ifEmpty { "${number.toInt() + 1}$sign" } + " " + if (box.isEmpty()) "" else "[ ] "
    }
    return if (opening.isEmpty()) new else new.withInserted(opening)
}

// ─── Find and replace ───────────────────────────────────────────────────────

/** Places in [text] where the searched words begin. They all have the same [length]. */
internal class TextMatches(val text: String, val starts: IntArray, val length: Int) {
    /** First match from [offset] on, going round to the top. */
    fun next(offset: Int): Int? = starts.firstOrNull { it >= offset } ?: starts.firstOrNull()

    /** Last match before [offset], going round to the end. */
    fun previous(offset: Int): Int? = starts.lastOrNull { it < offset } ?: starts.lastOrNull()
}

internal fun findMatches(text: String, query: String, ignoreCase: Boolean): TextMatches {
    val starts = ArrayList<Int>()
    if (query.isNotEmpty()) {
        var at = text.indexOf(query, 0, ignoreCase)
        while (at >= 0) {
            starts += at
            at = text.indexOf(query, at + query.length, ignoreCase)
        }
    }
    return TextMatches(text, starts.toIntArray(), query.length)
}

internal class TextSearch(private val document: TextDocument) {
    var open by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var matchCase by mutableStateOf(false)
    var matches by mutableStateOf<TextMatches?>(null)

    /** Number of the selected match, counted from 1. */
    val current: Int?
        get() {
            val found = matches ?: return null
            val selection = document.value.selection
            if (selection.length != found.length) return null
            return found.starts.binarySearch(selection.min).takeIf { it >= 0 }?.plus(1)
        }

    private fun search() = findMatches(document.text, query, !matchCase)

    /** Selects the next or the previous match and gives its place. */
    fun go(forward: Boolean): Int? {
        val selection = document.value.selection
        val found = search()
        val start = (if (forward) found.next(selection.max) else found.previous(selection.min)) ?: return null
        document.select(TextRange(start, start + found.length))
        return start
    }

    /** Replaces the selected match and goes to the next one. With no match selected it only goes there. */
    fun replace(): Int? {
        val value = document.value
        val selected = value.text.substring(value.selection.min, value.selection.max)
        if (query.isNotEmpty() && selected.equals(query, ignoreCase = !matchCase)) {
            document.edit(value.withInserted(replacement), single = true)
        }
        return go(forward = true)
    }

    fun replaceAll(): Int {
        val count = search().starts.size
        if (count > 0) {
            document.edit(TextFieldValue(document.text.replace(query, replacement, ignoreCase = !matchCase)), single = true)
        }
        return count
    }
}

@Composable
internal fun FindCard(document: TextDocument, view: EditorView, onNotice: (String) -> Unit) {
    val search = document.search
    val focus = remember { FocusRequester() }
    var opened by rememberSaveable { mutableStateOf(false) }
    val text = document.text

    LaunchedEffect(text, search.query, search.matchCase) {
        search.matches = withContext(Dispatchers.Default) { findMatches(text, search.query, !search.matchCase) }
    }
    LaunchedEffect(Unit) {
        // Not again when the phone is turned, which would bring the keyboard back.
        if (!opened) focus.requestFocus()
        opened = true
    }

    fun go(forward: Boolean) {
        search.go(forward)?.let(view::reveal)
    }

    val count = search.matches?.starts?.size ?: 0
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        search.query.isEmpty() -> "Find and replace"
                        count == 0 -> "Not found"
                        else -> search.current?.let { "$it of $count" } ?: countOf(count, "match", "matches")
                    },
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                )
                AppFilterChip(search.matchCase, { search.matchCase = !search.matchCase }, { Text("Match case") })
                IconButton(onClick = { search.open = false }) { Icon(Icons.Filled.Close, "Close find and replace", Modifier.size(20.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppTextField(
                    value = search.query,
                    onValueChange = { search.query = it },
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    placeholder = { Text("Find") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go(forward = true) }),
                    singleLine = true,
                )
                IconButton(onClick = { go(forward = false) }, enabled = count > 0) { Icon(Icons.Filled.KeyboardArrowUp, "Previous match", Modifier.size(20.dp)) }
                IconButton(onClick = { go(forward = true) }, enabled = count > 0) { Icon(Icons.Filled.KeyboardArrowDown, "Next match", Modifier.size(20.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppTextField(
                    value = search.replacement,
                    onValueChange = { search.replacement = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Replace with") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    singleLine = true,
                )
                TextButton(onClick = { search.replace()?.let(view::reveal) }, enabled = count > 0) { Text("Replace") }
                TextButton(onClick = { onNotice("Replaced ${countOf(search.replaceAll(), "match", "matches")}") }, enabled = count > 0) { Text("All") }
            }
        }
    }
}
