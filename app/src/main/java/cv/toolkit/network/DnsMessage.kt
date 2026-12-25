package cv.toolkit.network

import java.io.ByteArrayOutputStream

object DnsType {
    const val A = 1
    const val PTR = 12
}

/** A plain DNS question, ready to go into a UDP packet. */
fun dnsQuery(id: Int, name: String, type: Int): ByteArray {
    val out = ByteArrayOutputStream()
    fun short(value: Int) {
        out.write((value shr 8) and 0xFF)
        out.write(value and 0xFF)
    }
    short(id)
    short(0x0100) // Recursion desired.
    short(1) // One question, no records.
    repeat(3) { short(0) }
    name.trimEnd('.').split('.').forEach { label ->
        val bytes = label.toByteArray(Charsets.US_ASCII)
        out.write(bytes.size)
        out.write(bytes, 0, bytes.size)
    }
    out.write(0)
    short(type)
    short(1) // Internet class.
    return out.toByteArray()
}

/** [code] is 0 for success and 3 for a name that does not exist. [names] are the PTR answers. */
data class DnsReply(val id: Int, val code: Int, val answers: Int, val names: List<String>)

/** Null when [data] is not a complete DNS answer. */
fun parseDnsReply(data: ByteArray, length: Int = data.size): DnsReply? = try {
    DnsReader(data, length).read()
} catch (_: IndexOutOfBoundsException) {
    null
}

private class DnsReader(private val data: ByteArray, private val length: Int) {
    private var at = 12

    private fun byteAt(index: Int): Int {
        if (index >= length) throw IndexOutOfBoundsException()
        return data[index].toInt() and 0xFF
    }

    private fun shortAt(index: Int): Int = (byteAt(index) shl 8) or byteAt(index + 1)

    fun read(): DnsReply? {
        val flags = shortAt(2)
        val isReply = flags and 0x8000 != 0
        if (!isReply) return null
        val questions = shortAt(4)
        val answers = shortAt(6)
        repeat(questions) {
            readName()
            at += 4
        }
        val names = mutableListOf<String>()
        repeat(answers) {
            readName()
            val type = shortAt(at)
            val size = shortAt(at + 8)
            at += 10
            val end = at + size
            if (type == DnsType.PTR) names += readName()
            at = end
        }
        return DnsReply(shortAt(0), flags and 0xF, answers, names)
    }

    /** Reads the name at [at] and moves past it. Names may point back to an earlier one. */
    private fun readName(): String {
        val labels = mutableListOf<String>()
        var index = at
        var end = -1
        var jumps = 0
        while (true) {
            val size = byteAt(index)
            if (size == 0) break
            if (size >= 0xC0) {
                if (end < 0) end = index + 2
                if (++jumps > 10) throw IndexOutOfBoundsException()
                index = shortAt(index) and 0x3FFF
            } else {
                byteAt(index + size)
                labels += String(data, index + 1, size, Charsets.UTF_8)
                index += size + 1
            }
        }
        at = if (end < 0) index + 1 else end
        return labels.joinToString(".")
    }
}
