package cv.toolkit.device

import android.nfc.NdefRecord
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.Ndef
import android.nfc.tech.NfcA

/** What an NFC tag gives away by being held against the phone. */
class ScannedTag(
    val kind: String,
    val id: String,
    val time: Long,
    val technologies: List<String>,
    val facts: List<Pair<String, String?>>,
    val records: List<TagRecord>,
)

/** Uses only what Android read when it found the tag, so it works even if the tag is gone already. */
fun readTag(tag: Tag, time: Long = System.currentTimeMillis()): ScannedTag {
    val technologies = tag.techList.map { it.substringAfterLast('.') }
    val ndef = readOrNull { Ndef.get(tag) }
    val nfcA = readOrNull { NfcA.get(tag) }
    return ScannedTag(
        kind = readOrNull { ultralightName(tag) } ?: tagKind(technologies),
        id = tag.id?.takeIf { it.isNotEmpty() }?.let { hexText(it, ":") } ?: "–",
        time = time,
        technologies = technologies,
        facts = listOf(
            "Memory" to readOrNull { MifareClassic.get(tag)?.let { "${it.size} bytes in ${it.sectorCount} sectors" } },
            "Room for data" to ndef?.let { "${it.maxSize} bytes" },
            "Writable" to yesNo(ndef?.isWritable),
            "ATQA" to nfcA?.atqa?.let { hexText(it.reversedArray()) },
            "SAK" to nfcA?.let { hexText(byteArrayOf(it.sak.toByte())) },
        ),
        records = readOrNull { ndef?.cachedNdefMessage }?.records.orEmpty().map { record: NdefRecord -> readTagRecord(record.tnf.toInt(), record.type, record.payload) },
    )
}

private fun ultralightName(tag: Tag): String? = MifareUltralight.get(tag)?.let { if (it.type == MifareUltralight.TYPE_ULTRALIGHT_C) "MIFARE Ultralight C" else "MIFARE Ultralight" }

internal fun tagKind(technologies: List<String>): String = when {
    "MifareClassic" in technologies -> "MIFARE Classic"
    "MifareUltralight" in technologies -> "MIFARE Ultralight"
    "IsoDep" in technologies && "NfcA" in technologies -> "Smart card (ISO 14443-4 A)"
    "IsoDep" in technologies && "NfcB" in technologies -> "Smart card (ISO 14443-4 B)"
    "IsoDep" in technologies -> "Smart card (ISO 14443-4)"
    "NfcA" in technologies -> "NFC-A (ISO 14443-3A)"
    "NfcB" in technologies -> "NFC-B (ISO 14443-3B)"
    "NfcF" in technologies -> "FeliCa (NFC-F)"
    "NfcV" in technologies -> "NFC-V (ISO 15693)"
    "NfcBarcode" in technologies -> "NFC barcode"
    "Ndef" in technologies -> "NDEF tag"
    "NdefFormatable" in technologies -> "Empty tag, ready for NDEF"
    else -> "Unknown tag"
}
