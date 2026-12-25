package cv.toolkit.data

import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32

/** [isBroken]: collisions can be made on purpose, so it only catches accidental damage. */
enum class HashAlgorithm(val label: String, val bits: Int, val isBroken: Boolean = false) {
    MD5("MD5", 128, isBroken = true),
    SHA_1("SHA-1", 160, isBroken = true),
    SHA_256("SHA-256", 256),
    SHA_384("SHA-384", 384),
    SHA_512("SHA-512", 512),
    CRC_32("CRC32", 32, isBroken = true),
}

val textHashes = HashAlgorithm.entries - HashAlgorithm.CRC_32
val fileHashes = HashAlgorithm.entries - HashAlgorithm.SHA_384

/** Hashes [input] with all [algorithms] in one pass. [onRead] gets the bytes read so far; throw from it to stop. */
fun hashStream(input: InputStream, algorithms: List<HashAlgorithm>, onRead: (Long) -> Unit = {}): Map<HashAlgorithm, String> {
    val digests = algorithms.filter { it != HashAlgorithm.CRC_32 }.associateWith { MessageDigest.getInstance(it.label) }
    val crc = CRC32()
    val buffer = ByteArray(128 * 1024)
    var total = 0L
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        digests.values.forEach { it.update(buffer, 0, count) }
        crc.update(buffer, 0, count)
        total += count
        onRead(total)
    }
    return algorithms.associateWith { algorithm ->
        digests[algorithm]?.let { hexEncode(it.digest(), uppercase = false) } ?: String.format(Locale.ROOT, "%08x", crc.value)
    }
}

/** The algorithm that [expected] is the result of, ignoring case, spaces and colons. */
fun matchingHash(expected: String, hashes: Map<HashAlgorithm, String>): HashAlgorithm? {
    val wanted = expected.filter { it.isLetterOrDigit() }.lowercase()
    return hashes.entries.firstOrNull { it.value.equals(wanted, ignoreCase = true) }?.key
}
