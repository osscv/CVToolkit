package cv.toolkit.screens

// Reads Markdown into blocks and spans, which the preview draws and the HTML export writes out.
// Every loop moves on by at least one character or line, so no input can make it hang.

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val content: List<MarkdownSpan>) : MarkdownBlock
    data class Paragraph(val content: List<MarkdownSpan>) : MarkdownBlock
    data class CodeBlock(val text: String) : MarkdownBlock
    data class Quote(val blocks: List<MarkdownBlock>) : MarkdownBlock
    /** [first] is the number of the first item, or null for a list with bullets. */
    data class Listing(val first: Int?, val items: List<ListingItem>) : MarkdownBlock
    data class Table(val columns: List<TableAlign>, val header: List<List<MarkdownSpan>>, val rows: List<List<List<MarkdownSpan>>>) : MarkdownBlock
    data object Rule : MarkdownBlock
}

/** [done] is null unless the item is a task: "- [x] Buy milk". */
internal data class ListingItem(val done: Boolean?, val blocks: List<MarkdownBlock>)

internal enum class TableAlign { START, CENTER, END }

internal enum class TextMark { BOLD, ITALIC, STRIKE }

internal sealed interface MarkdownSpan {
    data class Plain(val text: String) : MarkdownSpan
    data class Code(val text: String) : MarkdownSpan
    data class Styled(val mark: TextMark, val content: List<MarkdownSpan>) : MarkdownSpan
    data class Link(val url: String, val content: List<MarkdownSpan>) : MarkdownSpan
    data class Picture(val url: String, val description: String) : MarkdownSpan
    data object Break : MarkdownSpan
}

/** Lists, quotes and styles nested deeper than this are shown as plain text. */
private const val MAX_NESTING = 10

// ─── Blocks ─────────────────────────────────────────────────────────────────

internal fun parseMarkdown(source: String): List<MarkdownBlock> =
    parseBlocks(source.replace("\r\n", "\n").replace('\r', '\n').split('\n'), 0)

private fun parseBlocks(lines: List<String>, depth: Int): List<MarkdownBlock> {
    val blocks = ArrayList<MarkdownBlock>()
    var at = 0
    while (at < lines.size) {
        val line = lines[at]
        val fence = fenceOf(line)
        val heading = headingOf(line)
        when {
            line.isBlank() -> at++
            fence != null -> {
                val indent = indentOf(line)
                val start = ++at
                while (at < lines.size && !closesFence(lines[at], fence)) at++
                blocks += MarkdownBlock.CodeBlock(lines.subList(start, at).joinToString("\n") { dropIndent(it, indent) })
                at++
            }
            isRule(line) -> {
                blocks += MarkdownBlock.Rule
                at++
            }
            heading != null -> {
                blocks += heading
                at++
            }
            depth < MAX_NESTING && isQuote(line) -> {
                val start = at
                at++
                // The text may go on without the mark, up to the next empty line or block.
                while (at < lines.size && (isQuote(lines[at]) || !startsBlock(lines[at]))) at++
                blocks += MarkdownBlock.Quote(parseBlocks(lines.subList(start, at).map(::withoutQuoteMark), depth + 1))
            }
            depth < MAX_NESTING && itemMarkOf(line) != null -> {
                val end = listEnd(lines, at)
                blocks += parseList(lines.subList(at, end), depth)
                at = end
            }
            columnsAt(lines, at) != null -> {
                val columns = columnsAt(lines, at).orEmpty()
                val start = at + 2
                at = start
                while (at < lines.size && lines[at].isNotBlank() && '|' in lines[at]) at++
                blocks += MarkdownBlock.Table(
                    columns,
                    cellsOf(line).map(::parseSpans),
                    lines.subList(start, at).map { row ->
                        val cells = cellsOf(row)
                        List(columns.size) { parseSpans(cells.getOrElse(it) { "" }) }
                    },
                )
            }
            else -> {
                val start = at
                at++
                while (at < lines.size && !startsBlock(lines[at]) && columnsAt(lines, at) == null) at++
                blocks += MarkdownBlock.Paragraph(parseSpans(lines.subList(start, at).joinToString("\n") { it.trimStart() }.trimEnd()))
            }
        }
    }
    return blocks
}

/** True for lines that end a paragraph. */
private fun startsBlock(line: String): Boolean {
    if (line.isBlank() || isRule(line) || isQuote(line) || fenceOf(line) != null || headingOf(line) != null) return true
    val item = itemMarkOf(line) ?: return false
    // "In 1999. That year" broken before the number must not become a list.
    return item.text.isNotBlank() && (item.number == null || item.number == 1)
}

private fun indentOf(line: String): Int {
    var width = 0
    for (c in line) width += when (c) {
        ' ' -> 1
        '\t' -> 4
        else -> return width
    }
    return width
}

private fun dropIndent(line: String, width: Int): String {
    var dropped = 0
    var at = 0
    while (at < line.length && dropped < width) {
        dropped += when (line[at]) {
            ' ' -> 1
            '\t' -> 4
            else -> return line.substring(at)
        }
        at++
    }
    return line.substring(at)
}

private fun isRule(line: String): Boolean {
    val marks = line.filter { it != ' ' && it != '\t' }
    return marks.length >= 3 && marks[0] in "-*_" && marks.all { it == marks[0] }
}

private fun isQuote(line: String) = line.trimStart().startsWith('>')

private fun withoutQuoteMark(line: String): String =
    if (isQuote(line)) line.trimStart().drop(1).removePrefix(" ") else line

/** The row of ``` or ~~~ that opens a block of code. */
private fun fenceOf(line: String): String? {
    val start = line.trimStart()
    val mark = start.firstOrNull()?.takeIf { it == '`' || it == '~' } ?: return null
    val fence = start.takeWhile { it == mark }
    // ```code``` on one line is code inside a paragraph.
    return fence.takeIf { it.length >= 3 && (mark == '~' || '`' !in start.drop(it.length)) }
}

private fun closesFence(line: String, fence: String): Boolean {
    val text = line.trim()
    return text.length >= fence.length && text.all { it == fence[0] }
}

private fun headingOf(line: String): MarkdownBlock.Heading? {
    val text = line.trim()
    val level = text.takeWhile { it == '#' }.length
    if (level !in 1..6 || (level < text.length && !text[level].isWhitespace())) return null
    val title = text.drop(level).trim()
    // "## Title ##" is an old way to write "## Title".
    val open = title.trimEnd('#')
    return MarkdownBlock.Heading(level, parseSpans(if (open.isEmpty() || open.last().isWhitespace()) open.trimEnd() else title))
}

// ─── Lists ──────────────────────────────────────────────────────────────────

private class ItemMark(val indent: Int, val inner: Int, val number: Int?, val sign: Char, val text: String)

private fun itemMarkOf(line: String): ItemMark? {
    val rest = line.trimStart()
    if (rest.isEmpty()) return null
    val digits = rest.takeWhile { it in '0'..'9' }
    val sign = rest.getOrNull(digits.length) ?: return null
    val marked = if (digits.isEmpty()) sign in "-*+" else digits.length <= 9 && sign in ".)"
    if (!marked) return null
    val after = rest.drop(digits.length + 1)
    if (after.isNotEmpty() && !after[0].isWhitespace()) return null
    val gap = if (after.isBlank()) 1 else indentOf(after).coerceIn(1, 4)
    val indent = indentOf(line)
    return ItemMark(indent, indent + digits.length + 1 + gap, digits.toIntOrNull(), sign, dropIndent(after, gap))
}

/** Two spaces are enough to nest something, although strictly it has to line up with the text above. */
private fun belongsTo(item: ItemMark, line: String) = indentOf(line) >= minOf(item.inner, item.indent + 2)

/** First line after the list that starts at [start]. */
private fun listEnd(lines: List<String>, start: Int): Int {
    val first = itemMarkOf(lines[start]) ?: return start + 1
    var item = first
    var end = start + 1
    var at = start + 1
    while (at < lines.size) {
        val line = lines[at]
        val next = itemMarkOf(line)
        when {
            line.isBlank() -> {
                at++
                continue
            }
            belongsTo(item, line) -> Unit
            next != null && next.sign == first.sign && !isRule(line) -> item = next
            // Only text right below an item still belongs to it.
            at > end || startsBlock(line) || next != null -> return end
        }
        at++
        end = at
    }
    return end
}

private fun parseList(lines: List<String>, depth: Int): MarkdownBlock.Listing {
    val items = ArrayList<ListingItem>()
    var item = itemMarkOf(lines[0])
    val first = item?.number
    val content = ArrayList<String>()

    fun finish() {
        val task = content.firstOrNull()?.let { Regex("""^\[([ xX])\]\s+""").find(it) }
        if (task != null) content[0] = content[0].substring(task.value.length)
        items += ListingItem(task?.let { it.groupValues[1] != " " }, parseBlocks(content, depth + 1))
        content.clear()
    }

    for ((index, line) in lines.withIndex()) {
        val current = item
        val next = itemMarkOf(line)
        if (index == 0) {
            content += next?.text ?: line
        } else if (line.isBlank()) {
            content += ""
        } else if (current != null && belongsTo(current, line)) {
            content += dropIndent(line, current.inner)
        } else if (next != null) {
            finish()
            item = next
            content += next.text
        } else {
            content += line
        }
    }
    finish()
    return MarkdownBlock.Listing(first, items)
}

// ─── Tables ─────────────────────────────────────────────────────────────────

/** Splits "| a | b |" into its cells. "\|" is a bar inside a cell. */
private fun cellsOf(line: String): List<String> {
    val cells = ArrayList<String>()
    val cell = StringBuilder()
    val row = line.trim().removePrefix("|")
    var at = 0
    while (at < row.length) {
        when {
            row[at] == '\\' && at + 1 < row.length && row[at + 1] == '|' -> {
                cell.append('|')
                at++
            }
            row[at] == '|' -> {
                cells += cell.toString().trim()
                cell.clear()
            }
            else -> cell.append(row[at])
        }
        at++
    }
    if (cell.isNotBlank() || cells.isEmpty()) cells += cell.toString().trim()
    return cells
}

/** The columns when the line at [index] is followed by one like "|---|:--:|", otherwise null. */
private fun columnsAt(lines: List<String>, index: Int): List<TableAlign>? {
    val header = lines[index]
    val below = lines.getOrNull(index + 1) ?: return null
    if ('|' !in header || '|' !in below) return null
    val marks = cellsOf(below)
    val valid = marks.all { mark -> mark.removePrefix(":").removeSuffix(":").let { it.isNotEmpty() && it.all { c -> c == '-' } } }
    if (!valid || marks.size != cellsOf(header).size) return null
    return marks.map {
        when {
            !it.endsWith(':') -> TableAlign.START
            it.startsWith(':') -> TableAlign.CENTER
            else -> TableAlign.END
        }
    }
}

// ─── Text inside a block ────────────────────────────────────────────────────

internal fun parseSpans(text: String): List<MarkdownSpan> = SpanParser(text, 0, inLink = false).parse()

private class SpanParser(private val text: String, private val depth: Int, private val inLink: Boolean) {
    private val spans = ArrayList<MarkdownSpan>()
    private val plain = StringBuilder()
    /** Marks that have no partner in the rest of the text, so it isn't searched again and again. */
    private val unclosed = HashSet<String>()
    private var at = 0

    fun parse(): List<MarkdownSpan> {
        while (at < text.length) {
            val read = when (text[at]) {
                '\\' -> escape()
                '\n' -> lineBreak()
                '`' -> code()
                '!' -> text.getOrNull(at + 1) == '[' && link(picture = true)
                '[' -> !inLink && link(picture = false)
                '<' -> !inLink && address()
                'h' -> !inLink && bareAddress()
                '*', '_', '~' -> styled()
                else -> false
            }
            if (!read) plain.append(text[at++])
        }
        flush()
        return spans
    }

    private fun flush() {
        if (plain.isNotEmpty()) spans += MarkdownSpan.Plain(plain.toString())
        plain.clear()
    }

    private fun add(span: MarkdownSpan, end: Int) {
        flush()
        spans += span
        at = end
    }

    private fun inner(from: Int, to: Int, link: Boolean = inLink) = SpanParser(text.substring(from, to), depth + 1, link).parse()

    private fun escape(): Boolean {
        val next = text.getOrNull(at + 1) ?: return false
        when (next) {
            '\n' -> add(MarkdownSpan.Break, at + 2)
            in "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~" -> {
                plain.append(next)
                at += 2
            }
            else -> return false
        }
        return true
    }

    /** A line break in the source is just a space, unless two spaces come before it. */
    private fun lineBreak(): Boolean {
        val spaces = plain.length - plain.trimEnd(' ').length
        plain.setLength(plain.length - spaces)
        if (spaces >= 2) add(MarkdownSpan.Break, at + 1) else {
            plain.append(' ')
            at++
        }
        return true
    }

    private fun runAt(index: Int): Int {
        var end = index
        while (end < text.length && text[end] == text[index]) end++
        return end - index
    }

    /** Where the code that opens with [run] backticks at [start] closes, or -1. */
    private fun codeEnd(start: Int, run: Int): Int {
        val mark = "`".repeat(run)
        if (mark in unclosed) return -1
        var next = text.indexOf('`', start + run)
        while (next >= 0) {
            val length = runAt(next)
            if (length == run) return next
            next = text.indexOf('`', next + length)
        }
        unclosed += mark
        return -1
    }

    private fun code(): Boolean {
        val run = runAt(at)
        val end = codeEnd(at, run)
        if (end < 0) {
            plain.append(text, at, at + run)
            at += run
            return true
        }
        val content = text.substring(at + run, end).replace('\n', ' ')
        // One space on both sides only keeps backticks inside the code apart from the marks.
        val padded = content.length > 2 && content.first() == ' ' && content.last() == ' ' && content.isNotBlank()
        add(MarkdownSpan.Code(if (padded) content.substring(1, content.length - 1) else content), end + run)
        return true
    }

    private fun styled(): Boolean {
        val sign = text[at]
        val run = runAt(at)
        val start = at + run
        val insideWord = sign == '_' && at > 0 && text[at - 1].isLetterOrDigit()
        val opens = run <= 3 && depth < MAX_NESTING && !insideWord && start < text.length && !text[start].isWhitespace()
        val smallest = if (sign == '~') 2 else 1
        if (opens) {
            for (size in run downTo smallest) {
                if (sign == '~' && size == 3) continue
                val end = closing(start, sign, size)
                if (end < 0) continue
                plain.append(text, at, start - size)
                val content = inner(start, end)
                add(
                    when {
                        sign == '~' -> MarkdownSpan.Styled(TextMark.STRIKE, content)
                        size == 1 -> MarkdownSpan.Styled(TextMark.ITALIC, content)
                        size == 2 -> MarkdownSpan.Styled(TextMark.BOLD, content)
                        else -> MarkdownSpan.Styled(TextMark.BOLD, listOf(MarkdownSpan.Styled(TextMark.ITALIC, content)))
                    },
                    end + size,
                )
                return true
            }
        }
        plain.append(text, at, start)
        at = start
        return true
    }

    /** Where the style that opens before [from] ends, or -1. */
    private fun closing(from: Int, sign: Char, size: Int): Int {
        val mark = sign.toString().repeat(size)
        if (mark in unclosed) return -1
        var index = from
        while (index < text.length) {
            when (text[index]) {
                '\\' -> index += 2
                '`' -> {
                    val run = runAt(index)
                    val end = codeEnd(index, run)
                    index = (if (end < 0) index else end) + run
                }
                sign -> {
                    val run = runAt(index)
                    val insideWord = sign == '_' && text.getOrNull(index + run)?.isLetterOrDigit() == true
                    val closes = index > from && !text[index - 1].isWhitespace() && !insideWord
                    // Three marks in a row can end bold and italic at once.
                    if (closes && (run == size || run == 3)) return index + run - size
                    index += run
                }
                else -> index++
            }
        }
        unclosed += mark
        return -1
    }

    private fun link(picture: Boolean): Boolean {
        if (depth >= MAX_NESTING) return false
        val open = if (picture) at + 1 else at
        val close = matching(open, '[', ']')
        if (close < 0 || text.getOrNull(close + 1) != '(') return false
        val end = matching(close + 1, '(', ')')
        if (end < 0) return false
        // What is in the brackets: an address, then perhaps a title in quotes, which isn't shown.
        val target = text.substring(close + 2, end).trim()
        val url = if (target.startsWith('<')) target.drop(1).substringBefore('>') else target.takeWhile { !it.isWhitespace() }
        val rest = target.drop(if (target.startsWith('<')) url.length + 2 else url.length).trim()
        if (rest.isNotEmpty() && !(rest.length >= 2 && rest.first() in "\"'(" && rest.last() in "\"')")) return false
        add(
            if (picture) MarkdownSpan.Picture(url, text.substring(open + 1, close))
            else MarkdownSpan.Link(url, inner(open + 1, close, link = true)),
            end + 1,
        )
        return true
    }

    /** The bracket that closes the one at [start], or -1. Looks only so far, to stay fast with odd input. */
    private fun matching(start: Int, open: Char, close: Char): Int {
        var level = 0
        var index = start
        while (index < text.length && index < start + 2000) {
            when (text[index]) {
                '\\' -> index++
                open -> level++
                close -> if (--level == 0) return index
            }
            index++
        }
        return -1
    }

    /** <https://example.com> or <name@example.com> */
    private fun address(): Boolean {
        val end = text.indexOf('>', at)
        if (end < 0 || end - at > 2000) return false
        val content = text.substring(at + 1, end)
        if (content.isEmpty() || content.any { it.isWhitespace() || it == '<' }) return false
        val url = when {
            isWebAddress(content) || content.startsWith("mailto:") -> content
            '@' in content && ':' !in content && '/' !in content -> "mailto:$content"
            else -> return false
        }
        add(MarkdownSpan.Link(url, listOf(MarkdownSpan.Plain(content.removePrefix("mailto:")))), end + 1)
        return true
    }

    private fun bareAddress(): Boolean {
        if (!text.startsWith("http://", at) && !text.startsWith("https://", at)) return false
        if (at > 0 && text[at - 1].isLetterOrDigit()) return false
        var end = at
        while (end < text.length && !text[end].isWhitespace() && text[end] != '<') end++
        // Punctuation after an address belongs to the sentence.
        while (text[end - 1] in ".,;:!?)'\"*_~") end--
        val url = text.substring(at, end)
        if (url.substringAfter("://", "").isEmpty()) return false
        add(MarkdownSpan.Link(url, listOf(MarkdownSpan.Plain(url))), end)
        return true
    }
}

private fun isWebAddress(url: String) = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

/** Addresses the app may open or load itself. */
internal fun canOpen(url: String): Boolean = isWebAddress(url) || url.startsWith("mailto:", ignoreCase = true)

// ─── HTML ───────────────────────────────────────────────────────────────────

private const val PAGE_STYLE = """
body { font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; max-width: 800px; margin: 0 auto; padding: 20px; line-height: 1.6; color: #333; }
h1, h2, h3, h4, h5, h6 { margin: 1.2em 0 0.6em; line-height: 1.3; }
h1 { font-size: 2em; border-bottom: 2px solid #eee; padding-bottom: 0.3em; }
h2 { font-size: 1.5em; border-bottom: 1px solid #eee; padding-bottom: 0.3em; }
h3 { font-size: 1.25em; }
code { background: #f4f4f4; padding: 2px 6px; border-radius: 4px; font-size: 0.9em; }
pre { background: #f4f4f4; padding: 16px; border-radius: 8px; overflow-x: auto; }
pre code { background: none; padding: 0; }
blockquote { border-left: 4px solid #ddd; margin: 0; padding: 0.5em 1em; color: #666; }
hr { border: none; border-top: 2px solid #eee; margin: 1.5em 0; }
a { color: #0366d6; text-decoration: none; }
a:hover { text-decoration: underline; }
ul, ol { padding-left: 2em; }
table { border-collapse: collapse; margin: 1em 0; }
th, td { border: 1px solid #ddd; padding: 8px 12px; text-align: left; }
th { background: #f4f4f4; }
img { max-width: 100%; }
"""

/** A complete web page. Tags in the source are shown as text, and links can't run scripts. */
internal fun markdownPage(source: String, title: String): String = buildString {
    append("<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"UTF-8\">\n")
    append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
    append("<title>").append(htmlText(title)).append("</title>\n<style>").append(PAGE_STYLE).append("</style>\n</head>\n<body>\n")
    append(markdownHtml(source))
    append("</body>\n</html>\n")
}

internal fun markdownHtml(source: String): String = buildString { parseMarkdown(source).forEach { writeBlock(it) } }

private fun StringBuilder.writeBlock(block: MarkdownBlock) {
    when (block) {
        is MarkdownBlock.Heading -> element("h${block.level}") { writeSpans(block.content) }
        is MarkdownBlock.Paragraph -> element("p") { writeSpans(block.content) }
        is MarkdownBlock.CodeBlock -> append("<pre><code>").append(htmlText(block.text)).append("\n</code></pre>\n")
        is MarkdownBlock.Quote -> {
            append("<blockquote>\n")
            block.blocks.forEach { writeBlock(it) }
            append("</blockquote>\n")
        }
        is MarkdownBlock.Listing -> {
            append(if (block.first == null) "<ul>\n" else if (block.first == 1) "<ol>\n" else "<ol start=\"${block.first}\">\n")
            block.items.forEach { item ->
                element("li") {
                    if (item.done != null) append(if (item.done) "<input type=\"checkbox\" checked disabled> " else "<input type=\"checkbox\" disabled> ")
                    // An item that is just one line of text needs no paragraph around it.
                    val single = item.blocks.count { it is MarkdownBlock.Paragraph } == 1
                    item.blocks.forEach { if (single && it is MarkdownBlock.Paragraph) writeSpans(it.content) else writeBlock(it) }
                }
            }
            append(if (block.first == null) "</ul>\n" else "</ol>\n")
        }
        is MarkdownBlock.Table -> {
            append("<table>\n")
            writeRow(block.columns, block.header, "th")
            block.rows.forEach { writeRow(block.columns, it, "td") }
            append("</table>\n")
        }
        MarkdownBlock.Rule -> append("<hr>\n")
    }
}

private fun StringBuilder.element(name: String, content: StringBuilder.() -> Unit) {
    append('<').append(name).append('>')
    content()
    append("</").append(name).append(">\n")
}

private fun StringBuilder.writeRow(columns: List<TableAlign>, cells: List<List<MarkdownSpan>>, tag: String) {
    append("<tr>")
    cells.forEachIndexed { index, cell ->
        val align = when (columns[index]) {
            TableAlign.START -> ""
            TableAlign.CENTER -> " style=\"text-align: center\""
            TableAlign.END -> " style=\"text-align: right\""
        }
        append("<$tag$align>")
        writeSpans(cell)
        append("</$tag>")
    }
    append("</tr>\n")
}

private fun StringBuilder.writeSpans(spans: List<MarkdownSpan>) {
    spans.forEach { span ->
        when (span) {
            is MarkdownSpan.Plain -> append(htmlText(span.text))
            is MarkdownSpan.Code -> append("<code>").append(htmlText(span.text)).append("</code>")
            is MarkdownSpan.Styled -> {
                val tag = when (span.mark) {
                    TextMark.BOLD -> "strong"
                    TextMark.ITALIC -> "em"
                    TextMark.STRIKE -> "del"
                }
                append("<$tag>")
                writeSpans(span.content)
                append("</$tag>")
            }
            is MarkdownSpan.Link -> {
                val safe = isSafeInPage(span.url)
                if (safe) append("<a href=\"").append(htmlText(span.url)).append("\">")
                writeSpans(span.content)
                if (safe) append("</a>")
            }
            is MarkdownSpan.Picture ->
                if (isSafeInPage(span.url)) append("<img src=\"").append(htmlText(span.url)).append("\" alt=\"").append(htmlText(span.description)).append("\">")
                else append(htmlText(span.description))
            MarkdownSpan.Break -> append("<br>\n")
        }
    }
}

/** Allows relative addresses and the usual kinds of link, but not "javascript:" and the like. */
private fun isSafeInPage(url: String): Boolean {
    // Browsers skip control characters and spaces when they look for the scheme.
    val scheme = url.filter { it > ' ' }.substringBefore(':', "").lowercase()
    if (scheme.isEmpty() || scheme.any { it == '/' || it == '?' || it == '#' }) return true
    return scheme in setOf("http", "https", "mailto", "tel", "ftp")
}

private fun htmlText(text: String): String =
    text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
