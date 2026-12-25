package cv.toolkit.data

enum class JsonTokenType { NAME, STRING, NUMBER, BOOLEAN, NULL, PUNCTUATION }

class JsonToken(val type: JsonTokenType, val text: String)

data class JsonStats(
    val objects: Int,
    val arrays: Int,
    val names: Int,
    val strings: Int,
    val numbers: Int,
    val booleans: Int,
    val nulls: Int,
    val depth: Int,
) {
    val values: Int get() = objects + arrays + strings + numbers + booleans + nulls
}

/** Formatted JSON with the ranges to colour. */
class JsonOutput(val text: String, val spans: List<Span>) {
    class Span(val start: Int, val end: Int, val type: JsonTokenType)
}

/**
 * JSON checked against the standard (RFC 8259) and kept as its original tokens, so formatting
 * never reorders names, rounds numbers or rewrites escapes the way parse-and-print does.
 */
class JsonDocument(val tokens: List<JsonToken>, val stats: JsonStats, val duplicateNames: List<String>) {

    fun format(indent: Int): JsonOutput {
        val out = StringBuilder()
        val spans = ArrayList<JsonOutput.Span>()
        var depth = 0
        fun newLine() {
            out.append('\n')
            repeat(depth * indent) { out.append(' ') }
        }
        tokens.forEachIndexed { index, token ->
            when (token.text) {
                "{", "[" -> {
                    out.append(token.text)
                    if (!tokens[index + 1].isClosing) {
                        depth++
                        newLine()
                    }
                }
                "}", "]" -> {
                    if (!tokens[index - 1].isOpening) {
                        depth--
                        newLine()
                    }
                    out.append(token.text)
                }
                "," -> {
                    out.append(',')
                    newLine()
                }
                ":" -> out.append(": ")
                else -> {
                    spans += JsonOutput.Span(out.length, out.length + token.text.length, token.type)
                    out.append(token.text)
                }
            }
        }
        return JsonOutput(out.toString(), spans)
    }

    fun minify(): JsonOutput {
        val out = StringBuilder()
        val spans = ArrayList<JsonOutput.Span>()
        tokens.forEach { token ->
            if (token.type != JsonTokenType.PUNCTUATION) {
                spans += JsonOutput.Span(out.length, out.length + token.text.length, token.type)
            }
            out.append(token.text)
        }
        return JsonOutput(out.toString(), spans)
    }

    private val JsonToken.isOpening get() = text == "{" || text == "["
    private val JsonToken.isClosing get() = text == "}" || text == "]"
}

/** Throws [CodecException] with the line, the column and what was expected there. */
fun parseJson(text: String): JsonDocument = JsonReader(text).read()

private class JsonReader(private val text: String) {
    private enum class Expect { VALUE, VALUE_OR_END, NAME, NAME_OR_END, COLON, COMMA_OR_END, NOTHING }

    private val tokens = ArrayList<JsonToken>()
    private val nesting = ArrayDeque<Char>()
    private val names = ArrayDeque<HashSet<String>>()
    private val duplicates = LinkedHashSet<String>()
    private val counts = IntArray(JsonTokenType.entries.size)
    private var position = 0
    private var depth = 0
    private var objects = 0
    private var arrays = 0

    fun read(): JsonDocument {
        if (text.startsWith('\uFEFF')) position = 1
        var expect = Expect.VALUE
        while (true) {
            while (position < text.length && text[position] in " \t\r\n") position++
            if (position >= text.length) break
            val char = text[position]
            expect = when (expect) {
                Expect.VALUE, Expect.VALUE_OR_END -> when {
                    char == '{' -> enter(char, Expect.NAME_OR_END)
                    char == '[' -> enter(char, Expect.VALUE_OR_END)
                    char == ']' && expect == Expect.VALUE_OR_END -> leave()
                    (char == ']' || char == '}') && tokens.lastOrNull()?.text == "," -> fail("Remove the comma before the “$char”.")
                    char == '"' -> value(JsonTokenType.STRING, string())
                    char == '-' || char.isDigit() -> value(JsonTokenType.NUMBER, number())
                    char.isLetter() -> word()
                    char == '\'' -> fail("Text needs double quotes, not single ones.")
                    else -> fail("A value is expected here, not “$char”.")
                }
                Expect.NAME, Expect.NAME_OR_END -> when {
                    char == '"' -> name()
                    char == '}' && expect == Expect.NAME_OR_END -> leave()
                    char == '}' -> fail("Remove the comma before the “}”.")
                    else -> fail("A name in double quotes is expected here.")
                }
                Expect.COLON -> if (char == ':') punctuation(char, Expect.VALUE) else fail("A colon is missing after the name.")
                Expect.COMMA_OR_END -> when {
                    char == ',' -> punctuation(char, if (nesting.last() == '{') Expect.NAME else Expect.VALUE)
                    char == closing(nesting.last()) -> leave()
                    else -> fail("A comma or “${closing(nesting.last())}” is expected here.")
                }
                Expect.NOTHING -> fail("There is more text after the end of the JSON.")
            }
        }
        if (tokens.isEmpty()) throw CodecException("There is no JSON here.")
        if (expect != Expect.NOTHING) {
            if (nesting.isEmpty()) fail("The JSON ends too early.")
            fail("The JSON ends too early: a “${closing(nesting.last())}” is missing.")
        }
        return JsonDocument(
            tokens,
            JsonStats(
                objects = objects,
                arrays = arrays,
                names = count(JsonTokenType.NAME),
                strings = count(JsonTokenType.STRING),
                numbers = count(JsonTokenType.NUMBER),
                booleans = count(JsonTokenType.BOOLEAN),
                nulls = count(JsonTokenType.NULL),
                depth = depth,
            ),
            duplicates.toList(),
        )
    }

    private fun count(type: JsonTokenType) = counts[type.ordinal]

    private fun closing(opening: Char) = if (opening == '{') '}' else ']'

    private fun afterValue() = if (nesting.isEmpty()) Expect.NOTHING else Expect.COMMA_OR_END

    private fun add(type: JsonTokenType, token: String) {
        tokens += JsonToken(type, token)
        counts[type.ordinal]++
        position += token.length
    }

    private fun punctuation(char: Char, next: Expect): Expect {
        add(JsonTokenType.PUNCTUATION, char.toString())
        return next
    }

    private fun enter(char: Char, next: Expect): Expect {
        nesting.addLast(char)
        if (char == '{') objects++ else arrays++
        names.addLast(HashSet())
        depth = maxOf(depth, nesting.size)
        return punctuation(char, next)
    }

    private fun leave(): Expect {
        punctuation(closing(nesting.removeLast()), Expect.NOTHING)
        names.removeLast()
        return afterValue()
    }

    private fun value(type: JsonTokenType, token: String): Expect {
        add(type, token)
        return afterValue()
    }

    private fun name(): Expect {
        val token = string()
        if (!names.last().add(token)) duplicates += token.trim('"')
        add(JsonTokenType.NAME, token)
        return Expect.COLON
    }

    private fun word(): Expect {
        var end = position
        while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_')) end++
        return when (val word = text.substring(position, end)) {
            "true", "false" -> value(JsonTokenType.BOOLEAN, word)
            "null" -> value(JsonTokenType.NULL, word)
            "True", "False", "TRUE", "FALSE", "Null", "NULL", "None" -> fail("“$word” has to be written as true, false or null.")
            else -> fail("“${word.take(24)}” isn't a JSON value. Text needs double quotes.")
        }
    }

    private fun number(): String {
        val match = NUMBER.matchAt(text, position)?.value
        val end = position + (match?.length ?: 0)
        val stops = end >= text.length || text[end] in " \t\r\n,]}"
        if (match == null || !stops) fail("This isn't a valid number. JSON numbers look like 12, -3.5 or 1e6.")
        return match
    }

    /** The string that starts at [position], quotes included, exactly as written. */
    private fun string(): String {
        val start = position
        var index = start + 1
        while (true) {
            if (index >= text.length) fail("The closing quote of this text is missing.")
            val char = text[index]
            when {
                char == '"' -> return text.substring(start, index + 1)
                char == '\\' -> {
                    val escape = text.getOrNull(index + 1)
                    if (escape == 'u') {
                        val digits = text.fourFrom(index + 2)
                        if (digits.length < 4 || digits.any { it.digitToIntOrNull(16) == null }) {
                            position = index
                            fail("“\\u” needs four hex digits after it.")
                        }
                        index += 6
                    } else if (escape != null && escape in "\"\\/bfnrt") {
                        index += 2
                    } else {
                        position = index
                        fail("A backslash here has to be written as \\\\.")
                    }
                }
                char < ' ' -> {
                    position = index
                    fail("Line breaks and tabs inside text have to be written as \\n and \\t.")
                }
                else -> index++
            }
        }
    }

    private fun String.fourFrom(from: Int) = substring(minOf(from, length), minOf(from + 4, length))

    private fun fail(problem: String): Nothing {
        val before = text.substring(0, minOf(position, text.length))
        val line = before.count { it == '\n' } + 1
        val column = before.length - (before.lastIndexOf('\n') + 1) + 1
        throw CodecException("Line $line, column $column: $problem")
    }

    private companion object {
        val NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")
    }
}
