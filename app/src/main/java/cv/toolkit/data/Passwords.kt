package cv.toolkit.data

import java.security.SecureRandom
import java.util.Collections
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToLong

enum class PasswordRating(val label: String) {
    VERY_WEAK("Very weak"),
    WEAK("Weak"),
    FAIR("Fair"),
    GOOD("Good"),
    STRONG("Strong"),
    VERY_STRONG("Very strong"),
    ;

    companion object {
        fun of(bits: Double): PasswordRating = when {
            bits < 28 -> VERY_WEAK
            bits < 40 -> WEAK
            bits < 52 -> FAIR
            bits < 70 -> GOOD
            bits < 100 -> STRONG
            else -> VERY_STRONG
        }
    }
}

// Generating

enum class PasswordSet(val label: String, val characters: String) {
    UPPERCASE("A–Z", "ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
    LOWERCASE("a–z", "abcdefghijklmnopqrstuvwxyz"),
    DIGITS("0–9", "0123456789"),
    SYMBOLS("!@#", "!@#\$%^&*()_+-=[]{}|;:,.<>?"),
}

/** Characters that are easy to mix up when a password is read aloud or typed over. */
const val LOOKALIKE_CHARACTERS = "0Oo1lI|"

private fun PasswordSet.usable(excludeLookalikes: Boolean): String =
    if (excludeLookalikes) characters.filterNot { it in LOOKALIKE_CHARACTERS } else characters

/** Random password with at least one character of every set in [sets]. */
fun generatePassword(length: Int, sets: Set<PasswordSet>, excludeLookalikes: Boolean, random: SecureRandom): String {
    require(sets.isNotEmpty() && length >= sets.size)
    val pools = sets.map { it.usable(excludeLookalikes) }
    val all = pools.joinToString("")
    fun pick(from: String) = from[random.nextInt(from.length)]
    val characters = (pools.map(::pick) + List(length - pools.size) { pick(all) }).toMutableList()
    Collections.shuffle(characters, random)
    return characters.joinToString("")
}

fun generatedPasswordBits(length: Int, sets: Set<PasswordSet>, excludeLookalikes: Boolean): Double =
    if (sets.isEmpty()) 0.0 else length * log2(sets.sumOf { it.usable(excludeLookalikes).length }.toDouble())

// Checking

data class PasswordReport(
    val length: Int,
    val upper: Int,
    val lower: Int,
    val digits: Int,
    val symbols: Int,
    val spaces: Int,
    val unique: Int,
    val poolSize: Int,
    /** Strength once dictionary words, runs and years are counted as the easy guesses they are. */
    val bits: Double,
    val isCommon: Boolean,
    val hasSequence: Boolean,
    val hasRepeats: Boolean,
) {
    val rating: PasswordRating = if (isCommon) PasswordRating.VERY_WEAK else PasswordRating.of(bits)

    /** Average time to guess it offline, at [GUESSES_PER_SECOND]. */
    val crackSeconds: Double = 2.0.pow(bits - 1) / GUESSES_PER_SECOND
}

const val GUESSES_PER_SECOND = 10_000_000_000.0

private val commonPasswords = setOf(
    "password", "123456", "12345678", "qwerty", "abc123", "monkey", "1234567", "letmein", "trustno1", "dragon", "baseball",
    "iloveyou", "master", "sunshine", "ashley", "michael", "shadow", "123123", "654321", "superman", "qazwsx", "password1",
    "password123", "admin", "welcome", "hello", "charlie", "donald", "football", "access", "thunder", "god", "love", "money",
    "test", "pass", "1234", "12345", "123456789", "1234567890", "000000", "111111", "abcdef", "abcabc", "aaaaaa",
    "princess", "secret", "summer", "winter", "flower", "freedom", "whatever", "starwars", "computer", "batman", "login",
    "guest", "root", "user", "changeme", "default", "pokemon", "google", "android", "samsung", "malaysia", "singapore",
)
private val commonWords = commonPasswords.filter { word -> word.length >= 4 && word.any(Char::isLetter) }.sortedByDescending { it.length }

private val yearPattern = Regex("(19|20)\\d\\d")

private val keyboardRows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890")

/** "P@ssw0rd" is as well known to a cracker as "password". */
private fun plainLetter(char: Char): Char = when (char) {
    '@', '4' -> 'a'
    '3' -> 'e'
    '1', '!' -> 'i'
    '0' -> 'o'
    '$', '5' -> 's'
    '7' -> 't'
    else -> char.lowercaseChar()
}

private fun follows(a: Char, b: Char, step: Int): Boolean {
    val sameKind = (a.isDigit() && b.isDigit()) || (a.isLetter() && b.isLetter())
    if (sameKind && b - a == step) return true
    return keyboardRows.any { row -> row.indexOf(a).let { it >= 0 && row.getOrNull(it + step) == b } }
}

/** Length of the run of neighbours ("abc", "321", "wert") that starts at [start]. */
private fun sequenceLength(text: String, start: Int): Int = listOf(1, -1).maxOf { step ->
    var end = start
    while (end + 1 < text.length && follows(text[end], text[end + 1], step)) end++
    end - start + 1
}

private fun repeatLength(text: String, start: Int): Int {
    var end = start
    while (end + 1 < text.length && text[end + 1] == text[start]) end++
    return end - start + 1
}

fun analyzePassword(password: String): PasswordReport {
    val codes = codePoints(password)
    val upper = codes.count { Character.isUpperCase(it) }
    val lower = codes.count { Character.isLowerCase(it) }
    val digits = codes.count { Character.isDigit(it) }
    val spaces = codes.count { Character.isWhitespace(it) }
    val symbols = codes.size - upper - lower - digits - spaces
    var pool = 0
    if (upper > 0) pool += 26
    if (lower > 0) pool += 26
    if (digits > 0) pool += 10
    if (symbols > 0) pool += 32
    if (spaces > 0) pool += 1
    if (codes.any { it > 0x7F }) pool += 100

    val lowercase = password.lowercase()
    val plain = String(CharArray(password.length) { plainLetter(password[it]) })
    val perCharacter = if (pool > 1) log2(pool.toDouble()) else 1.0
    var bits = 0.0
    var hasSequence = false
    var index = 0
    while (index < password.length) {
        val word = commonWords.firstOrNull { plain.startsWith(it, index) || lowercase.startsWith(it, index) }
        // lowercase() can change the length of a few letters outside ASCII.
        val sequence = if (index < lowercase.length) sequenceLength(lowercase, index) else 1
        val repeat = repeatLength(password, index)
        val isYear = yearPattern.matchesAt(password, index)
        if (sequence >= 4) hasSequence = true
        when {
            word != null -> {
                bits += 11
                index += word.length
            }
            sequence >= 3 -> {
                bits += 5 + log2(sequence.toDouble())
                index += sequence
            }
            repeat >= 3 -> {
                bits += perCharacter + log2(repeat.toDouble())
                index += repeat
            }
            isYear -> {
                bits += 7
                index += 4
            }
            else -> {
                bits += perCharacter
                index += if (password[index].isHighSurrogate() && index + 1 < password.length) 2 else 1
            }
        }
    }
    return PasswordReport(
        length = codes.size,
        upper = upper,
        lower = lower,
        digits = digits,
        symbols = symbols,
        spaces = spaces,
        unique = codes.distinct().size,
        poolSize = pool,
        bits = bits,
        isCommon = lowercase in commonPasswords || plain in commonPasswords,
        hasSequence = hasSequence,
        hasRepeats = password.indices.any { repeatLength(password, it) > 3 },
    )
}

/** Rounded duration in words: "about 3 hours", "less than a second", "2 million years". */
fun crackTimeText(seconds: Double): String {
    val year = 31_557_600.0
    fun amount(value: Double, unit: String): String {
        val count = value.roundToLong().coerceAtLeast(1)
        return "about $count $unit${if (count == 1L) "" else "s"}"
    }
    fun largeAmount(value: Double, unit: String) = "about ${value.roundToLong().coerceAtLeast(1)} $unit years"
    return when {
        seconds < 1 -> "less than a second"
        seconds < 60 -> amount(seconds, "second")
        seconds < 3600 -> amount(seconds / 60, "minute")
        seconds < 86_400 -> amount(seconds / 3600, "hour")
        seconds < 86_400 * 60 -> amount(seconds / 86_400, "day")
        seconds < year -> amount(seconds / (year / 12), "month")
        seconds < year * 1e3 -> amount(seconds / year, "year")
        seconds < year * 1e6 -> largeAmount(seconds / (year * 1e3), "thousand")
        seconds < year * 1e9 -> largeAmount(seconds / (year * 1e6), "million")
        else -> "over a billion years"
    }
}
