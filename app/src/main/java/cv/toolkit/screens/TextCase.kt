package cv.toolkit.screens

import java.util.Locale

/** The label is written in the style it stands for. */
internal enum class TextCase(val label: String) {
    UPPER("UPPER CASE"),
    LOWER("lower case"),
    TITLE("Title Case"),
    SENTENCE("Sentence case"),
    CAMEL("camelCase"),
    PASCAL("PascalCase"),
    SNAKE("snake_case"),
    KEBAB("kebab-case"),
    CONSTANT("CONSTANT_CASE"),
    ALTERNATING("aLtErNaTiNg"),
}

/** Rewrites [text] in another case. The styles for code work line by line, so a list of names stays a list. */
internal fun convertCase(text: String, case: TextCase, locale: Locale = Locale.getDefault()): String = when (case) {
    TextCase.UPPER -> text.uppercase(locale)
    TextCase.LOWER -> text.lowercase(locale)
    TextCase.TITLE -> titleCase(text, locale)
    TextCase.SENTENCE -> sentenceCase(text, locale)
    TextCase.CAMEL -> joinWords(text, "") { index, word -> if (index == 0) word else word.replaceFirstChar { it.uppercase(Locale.ROOT) } }
    TextCase.PASCAL -> joinWords(text, "") { _, word -> word.replaceFirstChar { it.uppercase(Locale.ROOT) } }
    TextCase.SNAKE -> joinWords(text, "_") { _, word -> word }
    TextCase.KEBAB -> joinWords(text, "-") { _, word -> word }
    TextCase.CONSTANT -> joinWords(text, "_") { _, word -> word.uppercase(Locale.ROOT) }
    TextCase.ALTERNATING -> alternating(text, locale)
}

private fun joinWords(text: String, separator: String, change: (Int, String) -> String): String =
    text.lines().joinToString("\n") { line -> nameParts(line).mapIndexed(change).joinToString(separator) }

/** The words of a name in lower case, however it is written: "XMLHttpRequest", "xml_http request" and "xml-http-request" are the same three. */
internal fun nameParts(line: String): List<String> {
    val parts = ArrayList<String>()
    val word = StringBuilder()

    fun finish() {
        if (word.isNotEmpty()) parts.add(word.toString().lowercase(Locale.ROOT))
        word.setLength(0)
    }

    line.forEachIndexed { index, char ->
        when {
            // "don't" becomes one word, dont.
            char == '\'' || char == '’' -> Unit
            !char.isLetterOrDigit() && !char.isSurrogate() -> finish()
            else -> {
                val before = line.getOrNull(index - 1)
                val after = line.getOrNull(index + 1)
                val startsHump = char.isUpperCase() && before != null && (before.isLowerCase() || before.isDigit())
                val endsAcronym = char.isUpperCase() && before?.isUpperCase() == true && after?.isLowerCase() == true
                if (startsHump || endsAcronym) finish()
                word.append(char)
            }
        }
    }
    finish()
    return parts
}

private fun titleCase(text: String, locale: Locale): String {
    val lower = text.lowercase(locale)
    return buildString(lower.length) {
        var inWord = false
        for (char in lower) {
            val letter = char.isLetterOrDigit()
            if (letter && !inWord) append(char.toString().uppercase(locale)) else append(char)
            inWord = letter || (inWord && (char == '\'' || char == '’'))
        }
    }
}

private val standaloneI = Regex("(?<![\\p{L}\\p{N}'’])i(?![\\p{L}\\p{N}])")

private fun sentenceCase(text: String, locale: Locale): String {
    val lower = text.lowercase(locale)
    val capitals = buildString(lower.length) {
        var starts = true
        lower.forEachIndexed { index, char ->
            when {
                char.isLetterOrDigit() -> {
                    append(if (starts) char.toString().uppercase(locale) else char.toString())
                    starts = false
                }
                else -> {
                    append(char)
                    if (char == '\n' || char in "。！？") starts = true
                    if (char in ".!?…" && lower.getOrNull(index + 1)?.isWhitespace() == true && !shortens(lower, index)) starts = true
                }
            }
        }
    }
    // "i.e." has the letter without meaning the speaker.
    return standaloneI.replace(capitals) { match ->
        if (capitals.startsWith(".e", match.range.last + 1)) "i" else "I"
    }
}

/** True for the last point of "e.g." and "i.e.", which don't end a sentence. */
private fun shortens(text: String, point: Int): Boolean =
    text[point] == '.' && point >= 3 && text.substring(point - 3, point).let { it == "e.g" || it == "i.e" }

private fun alternating(text: String, locale: Locale): String {
    var upper = true
    return buildString(text.length) {
        for (char in text) {
            if (char.isLetter()) {
                upper = !upper
                append(if (upper) char.toString().uppercase(locale) else char.toString().lowercase(locale))
            } else {
                append(char)
            }
        }
    }
}
