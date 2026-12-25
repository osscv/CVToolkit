package cv.toolkit.data

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlin.io.encoding.Base64

/** Input a tool can't read. [message] is written for the user and can be shown as it is. */
class CodecException(override val message: String) : IllegalArgumentException(message)

/** Strict UTF-8, or null: bytes that aren't text must not turn into a row of "�". */
fun decodeUtf8OrNull(bytes: ByteArray): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (_: CharacterCodingException) {
    null
}

fun decodeUtf8(bytes: ByteArray): String = decodeUtf8OrNull(bytes) ?: throw CodecException(
    "This is binary data, not text. It starts with the bytes ${hexEncode(bytes.copyOf(minOf(bytes.size, 8)), HexStyle.SPACED)}.",
)

/** The whole character at [index], so an emoji isn't cut in half inside an error message. */
private fun String.symbolAt(index: Int): String = String(Character.toChars(codePointAt(index)))

// Base64

fun base64Encode(bytes: ByteArray, urlSafe: Boolean = false, padding: Boolean = true): String {
    val codec = if (urlSafe) Base64.UrlSafe else Base64.Default
    return codec.withPadding(if (padding) Base64.PaddingOption.PRESENT else Base64.PaddingOption.ABSENT).encode(bytes)
}

/** Reads both alphabets, with or without padding, line breaks or a `data:` prefix. */
fun base64Decode(text: String): ByteArray {
    val start = if (text.trimStart().startsWith("data:", ignoreCase = true)) text.indexOf(',') + 1 else 0
    val out = ByteArray((text.length - start) / 4 * 3 + 3)
    var size = 0
    var buffer = 0
    var bits = 0
    var count = 0
    var ended = false
    for (index in start until text.length) {
        val value = when (val char = text[index]) {
            in 'A'..'Z' -> char - 'A'
            in 'a'..'z' -> char - 'a' + 26
            in '0'..'9' -> char - '0' + 52
            '+', '-' -> 62
            '/', '_' -> 63
            '=' -> {
                ended = true
                continue
            }
            else -> {
                if (char.isWhitespace()) continue
                throw CodecException("“${text.symbolAt(index)}” at position ${index + 1} isn't a Base64 character.")
            }
        }
        if (ended) throw CodecException("There is more text after the “=” that ends the Base64 data.")
        buffer = (buffer shl 6) or value
        bits += 6
        count++
        if (bits >= 8) {
            bits -= 8
            out[size++] = (buffer shr bits).toByte()
        }
    }
    if (count == 0) throw CodecException("There is no Base64 data here.")
    if (count % 4 == 1) throw CodecException("The text is cut off: one or more characters are missing.")
    return out.copyOf(size)
}

// Hex

enum class HexStyle(val label: String) {
    PLAIN("Plain"),
    SPACED("Spaces"),
    COLON("Colons"),
    PREFIXED("0x"),
    ESCAPED("\\x"),
}

private const val HEX_UPPER = "0123456789ABCDEF"
private const val HEX_LOWER = "0123456789abcdef"

fun hexEncode(bytes: ByteArray, style: HexStyle = HexStyle.PLAIN, uppercase: Boolean = true): String {
    val digits = if (uppercase) HEX_UPPER else HEX_LOWER
    val separator = when (style) {
        HexStyle.PLAIN, HexStyle.ESCAPED -> ""
        HexStyle.SPACED, HexStyle.PREFIXED -> " "
        HexStyle.COLON -> ":"
    }
    val prefix = when (style) {
        HexStyle.PREFIXED -> "0x"
        HexStyle.ESCAPED -> "\\x"
        else -> ""
    }
    return buildString(bytes.size * (2 + prefix.length + separator.length)) {
        bytes.forEachIndexed { index, byte ->
            if (index > 0) append(separator)
            append(prefix)
            append(digits[(byte.toInt() shr 4) and 0xF])
            append(digits[byte.toInt() and 0xF])
        }
    }
}

private val hexPrefix = Regex("0x|\\\\x", RegexOption.IGNORE_CASE)
private val hexSeparators = Regex("[\\s,;:_-]+")

/** Reads every [HexStyle], also mixed, plus commas and dashes between bytes. */
fun hexDecode(text: String): ByteArray {
    val groups = text.replace(hexPrefix, " ").split(hexSeparators).filter { it.isNotEmpty() }
    if (groups.isEmpty()) throw CodecException("There are no hex digits here.")
    val out = ByteArrayOutputStream()
    for (group in groups) {
        val wrong = group.indices.firstOrNull { group[it] !in HEX_UPPER && group[it] !in HEX_LOWER }
        if (wrong != null) throw CodecException("“${group.symbolAt(wrong)}” isn't a hex digit. Use 0–9 and A–F.")
        val digits = when {
            group.length % 2 == 0 -> group
            groups.size == 1 -> throw CodecException("Hex needs two digits per byte, and this has an odd number (${group.length}).")
            group.length == 1 -> "0$group"
            else -> throw CodecException("“$group” has an odd number of digits. Hex needs two per byte.")
        }
        for (i in digits.indices step 2) out.write((digits[i].digitToInt(16) shl 4) or digits[i + 1].digitToInt(16))
    }
    return out.toByteArray()
}

// URL encoding

private const val URL_UNRESERVED = "-_.~"
private const val URL_RESERVED = ":/?#[]@!\$&'()*+,;="

private fun Char.isAsciiLetterOrDigit() = this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9'

/**
 * Percent-encodes [text] as UTF-8. Characters in [keep] stay readable. With [wholeUrl] the
 * characters that give a URL its structure stay, and existing %XX escapes aren't encoded twice.
 */
fun urlEncode(text: String, keep: String = "", wholeUrl: Boolean = false, spaceAsPlus: Boolean = false): String {
    val bytes = text.toByteArray()
    fun isHex(index: Int) = index < bytes.size && bytes[index].toInt().toChar().let { it in HEX_UPPER || it in HEX_LOWER }
    return buildString {
        bytes.forEachIndexed { index, byte ->
            val code = byte.toInt() and 0xFF
            val char = code.toChar()
            when {
                char.isAsciiLetterOrDigit() || char in URL_UNRESERVED || char in keep -> append(char)
                wholeUrl && char in URL_RESERVED -> append(char)
                wholeUrl && char == '%' && isHex(index + 1) && isHex(index + 2) -> append(char)
                spaceAsPlus && char == ' ' -> append('+')
                else -> append('%').append(HEX_UPPER[code shr 4]).append(HEX_UPPER[code and 0xF])
            }
        }
    }
}

fun urlDecode(text: String, plusAsSpace: Boolean = false): String {
    val out = ByteArrayOutputStream()
    var index = 0
    while (index < text.length) {
        val char = text[index]
        if (char == '%') {
            val high = text.getOrNull(index + 1)?.digitToIntOrNull(16)
            val low = text.getOrNull(index + 2)?.digitToIntOrNull(16)
            if (high == null || low == null) {
                throw CodecException("The “%” at position ${index + 1} isn't followed by two hex digits. A plain percent sign is written %25.")
            }
            out.write((high shl 4) or low)
            index += 3
        } else if (char == '+' && plusAsSpace) {
            out.write(' '.code)
            index++
        } else {
            val symbol = text.symbolAt(index)
            val bytes = symbol.toByteArray()
            out.write(bytes, 0, bytes.size)
            index += symbol.length
        }
    }
    return decodeUtf8(out.toByteArray())
}

// Text as numbers

/** Digits that every byte takes in [radix], so that columns line up. */
fun byteWidth(radix: Int): Int = 255.toString(radix).length

private val numberSeparators = Regex("[\\s,;]+")

private fun numberIn(word: String, radix: Int): Int {
    val wrong = word.indices.firstOrNull { word[it].digitToIntOrNull(radix) == null }
    if (wrong != null) throw CodecException("“${word.symbolAt(wrong)}” isn't a digit in base $radix.")
    val code = word.toLongOrNull(radix) ?: Long.MAX_VALUE
    if (code > Character.MAX_CODE_POINT || code in 0xD800..0xDFFF) {
        throw CodecException("“${word.take(24)}” isn't the number of any character.")
    }
    return code.toInt()
}

private fun words(text: String): List<String> = text.split(numberSeparators).filter { it.isNotEmpty() }
    .ifEmpty { throw CodecException("There are no numbers here.") }

/** The UTF-8 bytes of [text] in [radix]. All bytes get the same width, so the spaces can be left out. */
fun textToBase(text: String, radix: Int, spaced: Boolean = true): String =
    text.toByteArray().joinToString(if (spaced) " " else "") {
        (it.toInt() and 0xFF).toString(radix).uppercase().padStart(byteWidth(radix), '0')
    }

/**
 * The reverse of [textToBase], with or without spaces. Numbers too large for a byte, or that don't
 * add up to UTF-8, are read as character numbers, which is what many other converters produce.
 */
fun baseToText(text: String, radix: Int): String {
    val words = words(text)
    val width = byteWidth(radix)
    val single = words.singleOrNull()
    val numbers = if (single != null && single.length > width && single.length % width == 0) {
        single.chunked(width).map { numberIn(it, radix) }.takeIf { bytes -> bytes.all { it <= 0xFF } } ?: listOf(numberIn(single, radix))
    } else {
        words.map { numberIn(it, radix) }
    }
    if (numbers.all { it <= 0xFF }) {
        decodeUtf8OrNull(ByteArray(numbers.size) { numbers[it].toByte() })?.let { return it }
    }
    return buildString { numbers.forEach { appendCodePoint(it) } }
}

/** The Unicode number of every character (not UTF-16 half) in [radix], separated by spaces. */
fun textToCodes(text: String, radix: Int): String =
    codePoints(text).joinToString(" ") { codeInBase(it, radix) }

/** Padded to a full byte, except for decimal, where nobody writes leading zeros. */
fun codeInBase(code: Int, radix: Int): String {
    val digits = code.toString(radix).uppercase()
    return if (radix == 10) digits else digits.padStart(byteWidth(radix), '0')
}

fun codesToText(text: String, radix: Int): String =
    buildString { words(text).forEach { appendCodePoint(numberIn(it, radix)) } }

fun codePoints(text: String): List<Int> = buildList {
    var index = 0
    while (index < text.length) {
        val code = text.codePointAt(index)
        add(code)
        index += Character.charCount(code)
    }
}

/** The character itself, or a name for one that would show up as nothing in a table. */
fun symbolOrName(code: Int): String = when (code) {
    0x20 -> "Space"
    0x0A -> "Newline"
    0x0D -> "Return"
    0x09 -> "Tab"
    0x7F -> "Delete"
    in 0x00..0x1F -> "Control"
    0xA0 -> "No-break space"
    0x200B -> "Zero-width space"
    0x200D -> "Joiner"
    in 0xFE00..0xFE0F -> "Variant mark"
    else -> String(Character.toChars(code))
}
