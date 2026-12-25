package cv.toolkit.device

import java.util.Locale

/** One record of an NFC tag, in words. [link] is set when it holds an address that can be opened. */
data class TagRecord(val title: String, val content: String, val details: List<Pair<String, String?>> = emptyList(), val link: String? = null)

private const val EMPTY = 0
private const val WELL_KNOWN = 1
private const val MIME_MEDIA = 2
private const val ABSOLUTE_URI = 3
private const val EXTERNAL_TYPE = 4
private const val UNKNOWN = 5
private const val UNCHANGED = 6

/** Reads a record by its type name format. Tags are written by anyone, so no length in it can be trusted. */
fun readTagRecord(format: Int, type: ByteArray, payload: ByteArray): TagRecord {
    val typeName = String(type, Charsets.UTF_8)
    val details = listOf("Format" to formatName(format), "Type" to typeName.ifEmpty { null }, "Size" to "${payload.size} bytes")
    fun record(title: String, content: String, link: String? = null, more: List<Pair<String, String?>> = emptyList()) =
        TagRecord(title, content.ifEmpty { "Empty" }, more + details, link)

    return when {
        format == EMPTY -> record("Empty record", "")
        format == WELL_KNOWN && typeName == "U" -> tagUri(payload).let { record(uriTitle(it), it, it.ifEmpty { null }) }
        format == WELL_KNOWN && typeName == "T" -> {
            val text = tagText(payload)
            if (text == null) record("Damaged text", hexText(payload)) else record("Text", text.second, more = listOf("Language" to text.first.ifEmpty { null }))
        }
        format == WELL_KNOWN && typeName == "Sp" -> {
            val parts = tagRecords(payload)
            val link = parts.firstNotNullOfOrNull { it.link }
            val title = parts.firstOrNull { it.title == "Text" }?.content
            record("Smart poster", listOfNotNull(title, link).joinToString("\n").ifEmpty { hexText(payload) }, link)
        }
        format == ABSOLUTE_URI -> record("Link", typeName, typeName.ifEmpty { null })
        format == MIME_MEDIA && typeName.equals("application/vnd.wfa.wsc", ignoreCase = true) -> record("Wi-Fi network", wifiName(payload) ?: hexText(payload))
        format == EXTERNAL_TYPE && typeName == "android.com:pkg" -> record("Android app", readableText(payload) ?: hexText(payload))
        format == MIME_MEDIA -> record("File", readableText(payload) ?: hexText(payload))
        else -> record("Data", readableText(payload) ?: hexText(payload))
    }
}

private fun formatName(format: Int): String = when (format) {
    EMPTY -> "Empty"
    WELL_KNOWN -> "Well-known"
    MIME_MEDIA -> "MIME media"
    ABSOLUTE_URI -> "Absolute URI"
    EXTERNAL_TYPE -> "External type"
    UNKNOWN -> "Unknown"
    UNCHANGED -> "Unchanged"
    else -> "Reserved ($format)"
}

private fun uriTitle(uri: String): String = when {
    uri.startsWith("tel:") -> "Phone number"
    uri.startsWith("mailto:") -> "Email address"
    uri.startsWith("sms:") || uri.startsWith("smsto:") -> "Text message"
    uri.startsWith("geo:") -> "Place"
    else -> "Link"
}

/** The first byte stands for the usual beginnings of an address. */
private val uriPrefixes = listOf(
    "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:", "ftp://anonymous:anonymous@", "ftp://ftp.",
    "ftps://", "sftp://", "smb://", "nfs://", "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://", "urn:", "pop:",
    "sip:", "sips:", "tftp:", "btspp://", "btl2cap://", "btgoep://", "tcpobex://", "irdaobex://", "file://", "urn:epc:id:",
    "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:", "urn:nfc:",
)

private fun tagUri(payload: ByteArray): String {
    if (payload.isEmpty()) return ""
    return uriPrefixes.getOrElse(payload[0].toInt() and 0xFF) { "" } + String(payload, 1, payload.size - 1, Charsets.UTF_8)
}

/** Language code and text, or null when the length in the first byte doesn't fit. */
private fun tagText(payload: ByteArray): Pair<String, String>? {
    if (payload.isEmpty()) return null
    val status = payload[0].toInt() and 0xFF
    val start = 1 + (status and 0x3F)
    if (start > payload.size) return null
    // Without a byte order mark UTF-16 is big endian here, which is also what this charset assumes.
    val charset = if (status and 0x80 != 0) Charsets.UTF_16 else Charsets.UTF_8
    return String(payload, 1, start - 1, Charsets.US_ASCII) to String(payload, start, payload.size - start, charset)
}

/** The records inside a smart poster, which is a message of its own. Stops where the lengths no longer fit. */
internal fun tagRecords(message: ByteArray): List<TagRecord> {
    val records = mutableListOf<TagRecord>()
    var at = 0
    fun byte(): Int = if (at < message.size) message[at++].toInt() and 0xFF else -1
    fun part(length: Int): ByteArray? = if (length < 0 || length > message.size - at) null else message.copyOfRange(at, at + length).also { at += length }
    while (at < message.size) {
        val header = byte()
        val typeLength = byte()
        val payloadLength = if (header and 0x10 != 0) byte() else (1..4).fold(0) { sum, _ -> byte().let { if (it < 0 || sum < 0) -1 else (sum shl 8) or it } }
        val idLength = if (header and 0x08 != 0) byte() else 0
        val type = part(typeLength) ?: break
        part(idLength) ?: break
        val payload = part(payloadLength) ?: break
        // A poster in a poster could go on forever.
        val format = header and 0x07
        records += if (format == WELL_KNOWN && type.contentEquals("Sp".toByteArray())) TagRecord("Smart poster", hexText(payload)) else readTagRecord(format, type, payload)
    }
    return records
}

/** The network name in a Wi-Fi record: fields of a two-byte number and a two-byte length, some inside others. */
private fun wifiName(data: ByteArray): String? {
    fun number(at: Int) = (data[at].toInt() and 0xFF shl 8) or (data[at + 1].toInt() and 0xFF)
    var at = 0
    while (at + 4 <= data.size) {
        val field = number(at)
        val length = number(at + 2)
        at += 4
        when {
            // The credential holds the other fields.
            field == 0x100E -> continue
            at + length > data.size -> return null
            field == 0x1045 -> return String(data, at, length, Charsets.UTF_8)
        }
        at += length
    }
    return null
}

/** The bytes as text, unless they are no UTF-8 or full of control characters. */
internal fun readableText(bytes: ByteArray): String? {
    val text = String(bytes, Charsets.UTF_8)
    return text.takeIf { '\uFFFD' !in it && it.none { char -> char.isISOControl() && char !in "\n\r\t" } }
}

fun hexText(bytes: ByteArray, separator: String = " "): String = bytes.joinToString(separator) { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }
