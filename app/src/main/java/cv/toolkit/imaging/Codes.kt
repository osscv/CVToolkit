package cv.toolkit.imaging

import com.google.zxing.BarcodeFormat
import java.net.URLEncoder

// Content of QR codes and barcodes. Drawing them is in CodeImages.kt.

// ─── Check digits ───────────────────────────────────────────────────────────

/** Check digit of an EAN-8, EAN-13, UPC-A or ITF-14 number, given all digits before it. */
fun gtinCheckDigit(digits: String): Int {
    require(digits.isNotEmpty() && digits.all { it in '0'..'9' })
    val sum = digits.reversed().mapIndexed { index, digit -> (digit - '0') * if (index % 2 == 0) 3 else 1 }.sum()
    return (10 - sum % 10) % 10
}

/** The 11 UPC-A digits behind the first 7 digits of a UPC-E number. */
fun expandUpcE(digits: String): String {
    require(digits.length == 7 && digits.all { it in '0'..'9' })
    val system = digits[0]
    val body = digits.substring(1)
    return system + when (val last = body[5]) {
        '0', '1', '2' -> body.substring(0, 2) + last + "0000" + body.substring(2, 5)
        '3' -> body.substring(0, 3) + "00000" + body.substring(3, 5)
        '4' -> body.substring(0, 4) + "00000" + body[4]
        else -> body.substring(0, 5) + "0000" + last
    }
}

// ─── Barcode input ──────────────────────────────────────────────────────────

enum class BarcodeType(
    val label: String,
    val format: BarcodeFormat,
    val description: String,
    val example: String,
    val isSquare: Boolean = false,
    val isNumber: Boolean = false,
) {
    EAN_13("EAN-13", BarcodeFormat.EAN_13, "Product barcode used worldwide", "5901234123457", isNumber = true),
    EAN_8("EAN-8", BarcodeFormat.EAN_8, "Short product barcode for small packs", "12345670", isNumber = true),
    UPC_A("UPC-A", BarcodeFormat.UPC_A, "Product barcode used in North America", "123456789012", isNumber = true),
    UPC_E("UPC-E", BarcodeFormat.UPC_E, "Shortened UPC-A for small packs", "01234565", isNumber = true),
    CODE_128("Code 128", BarcodeFormat.CODE_128, "Compact, for any letters and digits", "ABC-123456"),
    CODE_39("Code 39", BarcodeFormat.CODE_39, "Capital letters, digits and a few symbols", "CODE39"),
    CODE_93("Code 93", BarcodeFormat.CODE_93, "Like Code 39, but more compact", "CODE93"),
    CODABAR("Codabar", BarcodeFormat.CODABAR, "Numbers, for libraries and blood banks", "A123456B"),
    ITF("ITF (Interleaved 2 of 5)", BarcodeFormat.ITF, "Digits only, for cartons and logistics", "1234567890", isNumber = true),
    PDF_417("PDF417", BarcodeFormat.PDF_417, "Stacked code for a lot of text, as on tickets", "PDF417 Barcode"),
    DATA_MATRIX("Data Matrix", BarcodeFormat.DATA_MATRIX, "Tiny square code for small parts", "DataMatrix123", true),
    AZTEC("Aztec", BarcodeFormat.AZTEC, "Square code used on transport tickets", "Aztec Code", true),
}

/** [content] is null until the text can be encoded. [note] is help for the field, [problem] what is wrong with it. */
data class BarcodeInput(val content: String? = null, val problem: String? = null, val note: String? = null)

private const val CODE_39_CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 -.$/+%"
private val codabar = Regex("[A-D][0-9\\-$:/.+]+[A-D]")

fun checkBarcode(type: BarcodeType, input: String): BarcodeInput {
    val text = input.trim()
    if (text.isEmpty()) return BarcodeInput()
    return when (type) {
        BarcodeType.EAN_13 -> checkNumber(text, 13) { it }
        BarcodeType.EAN_8 -> checkNumber(text, 8) { it }
        BarcodeType.UPC_A -> checkNumber(text, 12) { it }
        BarcodeType.UPC_E ->
            if (text.first() !in "01") BarcodeInput(problem = "Start with 0 or 1") else checkNumber(text, 8, ::expandUpcE)
        BarcodeType.CODE_128, BarcodeType.CODE_93 -> when {
            text.length > 80 -> BarcodeInput(problem = "Use up to 80 characters")
            text.any { it.code > 127 } -> BarcodeInput(problem = "Use plain letters, digits and symbols, without accents")
            else -> BarcodeInput(text)
        }
        BarcodeType.CODE_39 -> when {
            text.length > 80 -> BarcodeInput(problem = "Use up to 80 characters")
            text.any { it !in CODE_39_CHARACTERS } ->
                BarcodeInput(problem = "Use capital letters, digits, spaces and - . $ / + %")
            else -> BarcodeInput(text)
        }
        BarcodeType.CODABAR ->
            if (codabar.matches(text)) BarcodeInput(text)
            else BarcodeInput(problem = "Start and end with A, B, C or D, with digits between them")
        BarcodeType.ITF -> when {
            text.any { it !in '0'..'9' } -> BarcodeInput(problem = "Use digits only")
            text.length > 80 -> BarcodeInput(problem = "Use up to 80 digits")
            text.length % 2 != 0 -> BarcodeInput(note = "Enter an even number of digits")
            else -> BarcodeInput(text)
        }
        BarcodeType.PDF_417 -> checkLength(text, 2700)
        BarcodeType.DATA_MATRIX -> checkLength(text, 2335)
        BarcodeType.AZTEC -> checkLength(text, 3000)
    }
}

private fun checkLength(text: String, most: Int) =
    if (text.length > most) BarcodeInput(problem = "Use up to $most characters") else BarcodeInput(text)

/** Accepts the number with or without its check digit; [body] turns it into the digits that are summed. */
private fun checkNumber(text: String, length: Int, body: (String) -> String): BarcodeInput {
    if (text.any { it !in '0'..'9' }) return BarcodeInput(problem = "Use digits only")
    val wanted = "Enter ${length - 1} digits, or $length with the check digit"
    if (text.length < length - 1) return BarcodeInput(note = wanted)
    if (text.length > length) return BarcodeInput(problem = wanted)
    val check = gtinCheckDigit(body(text.take(length - 1)))
    return when {
        text.length < length -> BarcodeInput(text + check, note = "Check digit $check added")
        text.last() - '0' != check -> BarcodeInput(problem = "The last digit should be $check")
        else -> BarcodeInput(text)
    }
}

// ─── QR content ─────────────────────────────────────────────────────────────

/** Adds https:// when no scheme was typed. */
fun linkContent(input: String): String {
    val url = input.trim()
    return when {
        url.isEmpty() -> ""
        Regex("[a-zA-Z][a-zA-Z0-9+.-]*:.*").matches(url) && !Regex("[^:/]+:\\d{1,5}(/.*)?").matches(url) -> url
        else -> "https://$url"
    }
}

/** [security] is WPA, WEP or nopass. */
fun wifiContent(name: String, password: String, security: String, hidden: Boolean): String {
    if (name.isBlank()) return ""
    return buildString {
        append("WIFI:T:").append(security).append(";S:").append(escapeWifi(name)).append(';')
        if (security != "nopass" && password.isNotEmpty()) append("P:").append(escapeWifi(password)).append(';')
        if (hidden) append("H:true;")
        append(';')
    }
}

fun contactContent(name: String, phone: String, email: String, organization: String): String {
    if (name.isBlank()) return ""
    val lines = mutableListOf("BEGIN:VCARD", "VERSION:3.0", "N:;${escapeCard(name)};;;", "FN:${escapeCard(name)}")
    if (organization.isNotBlank()) lines += "ORG:${escapeCard(organization)}"
    if (phone.isNotBlank()) lines += "TEL:${dialable(phone)}"
    if (email.isNotBlank()) lines += "EMAIL:${escapeCard(email)}"
    lines += "END:VCARD"
    return lines.joinToString("\r\n")
}

fun emailContent(address: String, subject: String, body: String): String {
    if (address.isBlank()) return ""
    val fields = listOf("subject" to subject, "body" to body)
        .filter { it.second.isNotBlank() }
        .joinToString("&") { "${it.first}=${percentEncode(it.second)}" }
    return "mailto:${address.trim()}" + if (fields.isEmpty()) "" else "?$fields"
}

fun phoneContent(number: String): String =
    if (dialable(number).isEmpty()) "" else "tel:" + dialable(number).replace("#", "%23")

fun smsContent(number: String, message: String): String = when {
    dialable(number).isEmpty() -> ""
    message.isBlank() -> "sms:${dialable(number)}"
    else -> "sms:${dialable(number)}?body=${percentEncode(message)}"
}

fun locationContent(latitude: String, longitude: String): String {
    val north = latitude.trim().toDoubleOrNull()?.takeIf { it in -90.0..90.0 } ?: return ""
    val east = longitude.trim().toDoubleOrNull()?.takeIf { it in -180.0..180.0 } ?: return ""
    return "geo:$north,$east"
}

private fun dialable(number: String) = number.filter { it in "0123456789+*#" }

private fun escapeWifi(text: String) = text.replace(Regex("""([\\;,:"])"""), """\\$1""")

private fun escapeCard(text: String) =
    text.trim().replace(Regex("""([\\;,])"""), """\\$1""").replace(Regex("\\r?\\n"), "\\\\n")

/** Mail and message apps show a literal "+", so spaces have to be %20. */
private fun percentEncode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
