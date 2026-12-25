package cv.toolkit.screens

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.math.min

// What the buttons of the Markdown editor do to the text.

/** Puts [mark] around the selection, or takes it away when it is already there. */
internal fun TextFieldValue.withMark(mark: String): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val size = mark.length
    val sign = mark[0]
    val outside = min(text.substring(0, start).takeLastWhile { it == sign }.length, text.substring(end).takeWhile { it == sign }.length)
    val chosen = text.substring(start, end)
    val within = min(chosen.takeWhile { it == sign }.length, chosen.takeLastWhile { it == sign }.length)
    return when {
        isMarked(outside, mark) ->
            TextFieldValue(text.removeRange(end, end + size).removeRange(start - size, start), TextRange(start - size, end - size))
        isMarked(within, mark) && chosen.length > 2 * size ->
            TextFieldValue(text.replaceRange(start, end, chosen.substring(size, chosen.length - size)), TextRange(start, end - 2 * size))
        else ->
            TextFieldValue(text.replaceRange(start, end, mark + chosen + mark), TextRange(start + size, end + size))
    }
}

/** Two asterisks are bold and not italic; three are both. */
private fun isMarked(run: Int, mark: String) = if (mark == "*") run == 1 || run == 3 else run >= mark.length

internal enum class LineMark(val pattern: Regex) {
    BULLET(Regex("""^(\s*)[-*+]\s+""")),
    NUMBER(Regex("""^(\s*)\d{1,9}[.)]\s+""")),
    QUOTE(Regex("""^(\s*)>\s?""")),
}

/** Turns the selected lines into a list or a quote, or back into plain lines. */
internal fun TextFieldValue.withLineMark(mark: LineMark): TextFieldValue = changeLines { lines ->
    val filled = lines.filter { it.isNotBlank() }
    val marked = filled.isNotEmpty() && filled.all { mark.pattern.containsMatchIn(it) }
    var number = 0
    lines.map { line ->
        when {
            line.isBlank() && lines.size > 1 -> line
            marked -> mark.pattern.replace(line) { it.groupValues[1] }
            mark == LineMark.QUOTE -> "> $line"
            else -> {
                // A list of the other kind changes its marks instead of getting a second one.
                val other = if (mark == LineMark.BULLET) LineMark.NUMBER else LineMark.BULLET
                val bare = other.pattern.replace(line) { it.groupValues[1] }
                val indent = bare.takeWhile { it.isWhitespace() }
                number++
                indent + (if (mark == LineMark.BULLET) "- " else "$number. ") + bare.substring(indent.length)
            }
        }
    }
}

private val headingMark = Regex("""^#{1,6}\s+""")

/** Makes the selected lines headings of [level]. A second time turns them back into text. */
internal fun TextFieldValue.withHeading(level: Int): TextFieldValue = changeLines { lines ->
    val mark = "#".repeat(level) + " "
    val marked = lines.any { it.isNotBlank() } && lines.all { it.isBlank() || it.startsWith(mark) }
    lines.map { line ->
        val bare = headingMark.replace(line, "")
        if (marked || (line.isBlank() && lines.size > 1)) bare else mark + bare
    }
}

private fun TextFieldValue.changeLines(change: (List<String>) -> List<String>): TextFieldValue {
    val from = text.lastIndexOf('\n', selection.min - 1) + 1
    // A selection that ends right after a line break doesn't mean the next line.
    val last = if (!selection.collapsed && text[selection.max - 1] == '\n') selection.max - 1 else selection.max
    val to = text.indexOf('\n', last).let { if (it < 0) text.length else it }
    val old = text.substring(from, to)
    val new = change(old.split('\n')).joinToString("\n")
    val range = if (selection.collapsed) TextRange((selection.start + new.length - old.length).coerceAtLeast(from)) else TextRange(from, from + new.length)
    return TextFieldValue(text.replaceRange(from, to, new), range)
}

/** Adds [block] below the selection, with empty lines around it so that it can't join the text next to it. */
internal fun TextFieldValue.withBlock(block: String): TextFieldValue = placed(selection.max, selection.max, block, block.length)

/** Makes the selection a block of code, or adds an empty one to type into. */
internal fun TextFieldValue.withCodeBlock(): TextFieldValue {
    val code = text.substring(selection.min, selection.max)
    var fence = "```"
    while (fence in code) fence += "`"
    return placed(selection.min, selection.max, "$fence\n$code\n$fence", fence.length + 1 + code.length)
}

private fun TextFieldValue.placed(from: Int, to: Int, block: String, cursor: Int): TextFieldValue {
    val before = text.substring(0, from)
    val after = text.substring(to)
    val above = when {
        before.isEmpty() || before.endsWith("\n\n") -> ""
        before.endsWith('\n') -> "\n"
        else -> "\n\n"
    }
    val below = when {
        after.startsWith("\n\n") -> ""
        after.isEmpty() || after.startsWith('\n') -> "\n"
        else -> "\n\n"
    }
    return TextFieldValue(before + above + block + below + after, TextRange(before.length + above.length + cursor))
}

/** Makes the selection a link or a picture and selects the part that still has to be filled in. */
internal fun TextFieldValue.withAddress(picture: Boolean): TextFieldValue {
    val chosen = text.substring(selection.min, selection.max)
    val isAddress = canOpen(chosen.trim())
    val label = if (chosen.isEmpty() || isAddress) (if (picture) "description" else "text") else chosen
    val address = if (isAddress) chosen.trim() else "https://"
    val open = if (picture) "![" else "["
    val labelStart = selection.min + open.length
    val addressStart = labelStart + label.length + 2
    return TextFieldValue(
        text.replaceRange(selection.min, selection.max, "$open$label]($address)"),
        if (chosen.isEmpty() || isAddress) TextRange(labelStart, labelStart + label.length) else TextRange(addressStart, addressStart + address.length),
    )
}
