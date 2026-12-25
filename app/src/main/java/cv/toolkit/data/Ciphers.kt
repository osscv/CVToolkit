package cv.toolkit.data

/** Moves A–Z and a–z by [shift] places, wrapping around. Everything else stays. */
fun caesarShift(text: String, shift: Int): String {
    val by = shift.mod(26)
    return text.map { char ->
        when (char) {
            in 'a'..'z' -> 'a' + (char - 'a' + by) % 26
            in 'A'..'Z' -> 'A' + (char - 'A' + by) % 26
            else -> char
        }
    }.joinToString("")
}

/** Swaps every printable ASCII character with the one 47 places on; running it twice undoes it. */
fun rot47(text: String): String = text.map { if (it in '!'..'~') '!' + (it - '!' + 47) % 94 else it }.joinToString("")

// Morse

val morseTable: Map<Char, String> = linkedMapOf(
    'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".", 'F' to "..-.", 'G' to "--.",
    'H' to "....", 'I' to "..", 'J' to ".---", 'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.",
    'O' to "---", 'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-", 'U' to "..-",
    'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--", 'Z' to "--..",
    '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-", '5' to ".....",
    '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
    '.' to ".-.-.-", ',' to "--..--", '?' to "..--..", '\'' to ".----.", '!' to "-.-.--", '/' to "-..-.",
    '(' to "-.--.", ')' to "-.--.-", '&' to ".-...", ':' to "---...", ';' to "-.-.-.", '=' to "-...-",
    '+' to ".-.-.", '-' to "-....-", '_' to "..--.-", '"' to ".-..-.", '$' to "...-..-", '@' to ".--.-.",
)

private val morseReverse = morseTable.entries.associate { (char, code) -> code to char }

/** [skipped] lists what has no Morse code, so the tool can say so instead of dropping it silently. */
data class MorseResult(val text: String, val skipped: List<String>)

fun textToMorse(text: String): MorseResult {
    val skipped = linkedSetOf<String>()
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { word ->
        codePoints(word).mapNotNull { code ->
            val symbol = String(Character.toChars(code))
            val morse = symbol.singleOrNull()?.let { morseTable[plainQuote(it).uppercaseChar()] }
            if (morse == null) skipped += symbol
            morse
        }.joinToString(" ")
    }
    return MorseResult(words.filter { it.isNotEmpty() }.joinToString(" / "), skipped.toList())
}

// Phone keyboards type curly quotes.
private fun plainQuote(char: Char) = when (char) {
    '’', '‘' -> '\''
    '“', '”' -> '"'
    else -> char
}

/**
 * Letters are separated by a space, words by "/", "|", a new line or three and more spaces.
 * Dots and dashes may be typed as "·•" and "−–—_".
 */
fun morseToText(morse: String): MorseResult {
    val normal = morse.trim()
        .replace("…", "...")
        .map { char ->
            when (char) {
                '·', '•', '∙', '*' -> '.'
                '−', '–', '—', '‐', '‑', '_' -> '-'
                '|', '\n' -> '/'
                else -> char
            }
        }.joinToString("")
    val skipped = linkedSetOf<String>()
    val words = normal.split(Regex("\\s*/\\s*|\\s{3,}")).filter { it.isNotBlank() }.map { word ->
        word.trim().split(Regex("\\s+")).mapNotNull { code ->
            morseReverse[code].also { if (it == null) skipped += code }
        }.joinToString("")
    }
    return MorseResult(words.filter { it.isNotEmpty() }.joinToString(" "), skipped.toList())
}
