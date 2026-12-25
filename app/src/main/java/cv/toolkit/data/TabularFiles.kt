package cv.toolkit.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.io.StringReader
import java.math.BigDecimal
import java.math.MathContext
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/** Thrown when a downloaded file is not a table this app can read. */
class UnreadableTableException : JsonParseException("Not a table")

// ─── CSV ────────────────────────────────────────────────────────────────────

/** Reads delimited text one record at a time. Quoted fields may hold delimiters, quotes and line breaks. */
class CsvReader(private val source: Reader, private val delimiter: Char = ',') {
    private var peeked = NONE

    private fun read(): Int = if (peeked != NONE) peeked.also { peeked = NONE } else source.read()
    private fun peek(): Int {
        if (peeked == NONE) peeked = source.read()
        return peeked
    }

    /** The next record, or null at the end. A blank line comes back as one empty field. */
    fun next(): List<String>? {
        if (peek() == END) return null
        val fields = ArrayList<String>()
        val field = StringBuilder()
        while (true) {
            var c = read()
            if (c == '"'.code && field.isBlank()) {
                field.setLength(0)
                while (true) {
                    c = read()
                    if (c == END) break
                    if (c != '"'.code) field.append(c.toChar())
                    else if (peek() == '"'.code) field.append(read().toChar())
                    else break
                }
                c = read()
                while (c != END && c != delimiter.code && c != '\n'.code && c != '\r'.code) {
                    if (c != ' '.code) field.append(c.toChar())
                    c = read()
                }
            }
            when (c) {
                END, '\n'.code, '\r'.code -> {
                    if (c == '\r'.code && peek() == '\n'.code) read()
                    fields.add(field.toString())
                    return fields
                }
                delimiter.code -> {
                    fields.add(field.toString())
                    field.setLength(0)
                }
                else -> field.append(c.toChar())
            }
        }
    }

    private companion object {
        const val END = -1
        const val NONE = -2
    }
}

/** The delimiter that splits the first lines most evenly. */
fun sniffDelimiter(head: String): Char {
    val lines = head.lineSequence().filter { it.isNotBlank() }.take(10).toList()
    return listOf(',', ';', '\t', '|').maxByOrNull { delimiter ->
        val counts = lines.map { line -> line.count { it == delimiter } }
        counts.count { it > 0 && it == counts.last() } * 1000 + counts.sum()
    } ?: ','
}

/** Text of a file in whichever encoding it uses: marked Unicode, UTF-8, or the Windows one Excel exports. */
fun openText(stream: InputStream): Reader {
    val input = BufferedInputStream(stream, 1 shl 16)
    input.mark(HEAD_BYTES + 1)
    val head = ByteArray(HEAD_BYTES)
    var size = 0
    while (size < HEAD_BYTES) {
        val read = input.read(head, size, HEAD_BYTES - size)
        if (read < 0) break
        size += read
    }
    input.reset()
    fun startsWith(vararg bytes: Int) = size >= bytes.size && bytes.indices.all { head[it] == bytes[it].toByte() }
    val (charset, skip) = when {
        startsWith(0xEF, 0xBB, 0xBF) -> Charsets.UTF_8 to 3
        startsWith(0xFF, 0xFE) -> Charsets.UTF_16LE to 2
        startsWith(0xFE, 0xFF) -> Charsets.UTF_16BE to 2
        isUtf8(head, size) -> Charsets.UTF_8 to 0
        else -> Charset.forName("windows-1252") to 0
    }
    repeat(skip) { input.read() }
    return input.reader(charset).buffered(1 shl 15)
}

private const val HEAD_BYTES = 1 shl 15

private fun isUtf8(bytes: ByteArray, size: Int): Boolean {
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    val out = java.nio.CharBuffer.allocate(size + 1)
    // The sample may stop in the middle of a character, so its end is not checked.
    return !decoder.decode(ByteBuffer.wrap(bytes, 0, size), out, false).isError
}

/** What one pass over a delimited file found. */
class CsvScan(
    val columns: List<String>,
    /** Rows that match the filters, up to the limit asked for. */
    val rows: List<List<String>>,
    /** How many rows match, including those past the limit. */
    val matching: Int,
    /** Values of each column with few enough of them to pick from. */
    val choices: Map<String, List<String>>,
) {
    val table get() = RawTable(columns, rows)
    val complete get() = rows.size == matching
}

/**
 * Reads a delimited file of any length without keeping more than [limit] rows. Lines above the
 * header, such as a title, are skipped. [filters] keeps only rows with those values.
 */
fun scanCsv(source: Reader, filters: Map<String, String> = emptyMap(), limit: Int = 60_000): CsvScan {
    val input = if (source.markSupported()) source else source.buffered(1 shl 15)
    input.mark(8192)
    val headText = CharArray(4096)
    val headSize = input.read(headText).coerceAtLeast(0)
    input.reset()
    val csv = CsvReader(input, sniffDelimiter(String(headText, 0, headSize)))

    val head = ArrayList<List<String>>()
    while (head.size < 25) head.add(csv.next() ?: break)
    val width = head.map { row -> row.count { it.isNotBlank() } }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] }
    val headerIndex = head.indexOfFirst { row -> row.count { it.isNotBlank() } >= maxOf(1, (width + 1) / 2) }
    if (headerIndex < 0) throw UnreadableTableException()
    val names = uniqueNames(head[headerIndex].dropLastWhile { it.isBlank() })
    val tests = filters.mapNotNull { (name, value) -> names.indexOf(name).takeIf { it >= 0 }?.to(value) }

    val rows = ArrayList<List<String>>()
    val seen = names.map { LinkedHashSet<String>() }
    // Statistical files repeat a few names thousands of times; sharing them keeps large files in memory.
    val shared = HashMap<String, String>()
    var matching = 0

    fun take(record: List<String>) {
        if (record.all { it.isBlank() }) return
        val row = List(names.size) { i ->
            val value = record.getOrNull(i)?.trim().orEmpty()
            shared[value] ?: value.also { if (shared.size < 50_000) shared[it] = it }
        }
        row.forEachIndexed { i, value -> if (seen[i].size <= MAX_CATEGORIES && !isMissing(value)) seen[i].add(value) }
        if (tests.any { (i, value) -> row[i] != value }) return
        matching++
        if (rows.size < limit) rows.add(row)
    }
    head.drop(headerIndex + 1).forEach(::take)
    while (true) take(csv.next() ?: break)

    val choices = names.indices.filter { seen[it].size in 2..MAX_CATEGORIES }.associate { names[it] to seen[it].toList() }
    return CsvScan(names, rows, matching, choices)
}

/** Names for a header row: blanks get one, repeats get a number. */
fun uniqueNames(header: List<String>): List<String> {
    val used = HashSet<String>()
    return header.mapIndexed { i, text ->
        val name = text.trim().ifEmpty { "Column ${i + 1}" }
        generateSequence(1) { it + 1 }.map { n -> if (n == 1) name else "$name ($n)" }.first(used::add)
    }
}

// ─── Spreadsheets ───────────────────────────────────────────────────────────

/** A block of merged cells, rows and columns counted from 0. */
data class Merge(val top: Int, val left: Int, val bottom: Int, val right: Int)

class Sheet(val cells: List<List<String>>, val merges: List<Merge>)

/**
 * Finds the table in a sheet laid out for reading: title rows on top, headers in one to three
 * rows with merged cells, section headings between the rows and notes underneath.
 */
fun sheetToTable(sheet: Sheet): RawTable? {
    val width = sheet.cells.maxOfOrNull { it.size } ?: return null
    val grid = sheet.cells.map { row -> Array(width) { row.getOrElse(it) { "" }.trim() } }
    val banners = HashSet<Int>()
    for (merge in sheet.merges) {
        if (merge.top >= grid.size || merge.left >= width) continue
        val text = grid[merge.top][merge.left]
        for (r in merge.top..minOf(merge.bottom, grid.lastIndex)) {
            for (c in merge.left..minOf(merge.right, width - 1)) grid[r][c] = text
        }
        if (merge.top == merge.bottom && merge.right > merge.left) {
            if (grid[merge.top].filter { it.isNotEmpty() }.toSet().size <= 1) banners.add(merge.top)
        }
    }
    fun filled(r: Int) = grid[r].count { it.isNotEmpty() }
    val candidates = grid.indices.filter { it !in banners && filled(it) >= 2 }
    if (candidates.size < 2) return null
    val typical = candidates.take(50).map(::filled).sorted().let { it[it.size / 2] }
    val top = candidates.first { filled(it) * 2 >= typical }

    val headerMerges = sheet.merges.filter { it.top == top }
    var bottom = headerMerges.maxOfOrNull { it.bottom }?.coerceAtMost(grid.lastIndex) ?: top
    if (bottom == top && headerMerges.any { it.right > it.left } && top + 1 < grid.size) {
        val next = grid[top + 1].drop(1).filter { it.isNotEmpty() }
        if (next.isNotEmpty() && next.all { parseNumber(it) == null || parsePeriod(it) != null }) bottom = top + 1
    }

    val used = (0 until width).filter { c -> (top until grid.size).any { it !in banners && grid[it][c].isNotEmpty() } }
    if (used.size < 2) return null
    val names = uniqueNames(
        used.map { c -> (top..bottom).map { grid[it][c].replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.distinct().joinToString(" · ") },
    )
    var section = ""
    val sections = ArrayList<String>()
    val rows = ArrayList<List<String>>()
    for (r in bottom + 1 until grid.size) {
        if (r in banners) {
            section = grid[r].firstOrNull { it.isNotEmpty() } ?: section
            continue
        }
        val row = used.map { grid[r][it] }
        if (row.drop(1).all { it.isEmpty() }) continue
        rows.add(row)
        sections.add(section)
    }
    if (rows.isEmpty()) return null
    if (sections.all { it.isEmpty() }) return RawTable(names, rows)
    return RawTable(uniqueNames(listOf("Section") + names), rows.mapIndexed { i, row -> listOf(sections[i]) + row })
}

/** The first sheet of an .xlsx file that holds a table. */
fun readXlsx(file: File): RawTable = try {
    readWorkbook(file)
} catch (_: ZipException) {
    throw UnreadableTableException()
} catch (_: SAXException) {
    throw UnreadableTableException()
}

private fun readWorkbook(file: File): RawTable = ZipFile(file).use { zip ->
    fun stream(name: String) = zip.getEntry(name)?.let(zip::getInputStream)
    val strings = stream("xl/sharedStrings.xml")?.use(::readSharedStrings) ?: emptyList()
    val dateStyles = stream("xl/styles.xml")?.use(::readDateStyles) ?: emptySet()
    zip.entries().asSequence().map { it.name }
        .filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
        .sortedBy { name -> name.filter(Char::isDigit).toIntOrNull() ?: 0 }
        .take(12)
        .firstNotNullOfOrNull { name -> stream(name)?.use { sheetToTable(readSheet(it, strings, dateStyles)) } }
        ?: throw UnreadableTableException()
}

/** Element names without their prefix, and no fetching of anything the document points to. */
private abstract class XmlHandler : DefaultHandler() {
    abstract fun start(name: String, attributes: Attributes)
    open fun text(value: CharArray, start: Int, length: Int) = Unit
    open fun end(name: String) = Unit

    private fun name(local: String?, qualified: String?) = (if (qualified.isNullOrEmpty()) local else qualified).orEmpty().substringAfterLast(':')

    override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) = start(name(localName, qName), attributes)
    override fun endElement(uri: String?, localName: String?, qName: String?) = end(name(localName, qName))
    override fun characters(ch: CharArray, start: Int, length: Int) = text(ch, start, length)
    override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))
}

private fun parseXml(stream: InputStream, handler: DefaultHandler) =
    SAXParserFactory.newInstance().newSAXParser().parse(InputSource(stream), handler)

private fun readSharedStrings(stream: InputStream): List<String> {
    val strings = ArrayList<String>()
    parseXml(stream, object : XmlHandler() {
        val item = StringBuilder()
        var inText = false
        var inPhonetic = false

        override fun start(name: String, attributes: Attributes) {
            when (name) {
                "si" -> item.setLength(0)
                "rPh" -> inPhonetic = true
                "t" -> inText = !inPhonetic
            }
        }

        override fun text(value: CharArray, start: Int, length: Int) {
            if (inText) item.append(value, start, length)
        }

        override fun end(name: String) {
            when (name) {
                "si" -> strings.add(item.toString())
                "rPh" -> inPhonetic = false
                "t" -> inText = false
            }
        }
    })
    return strings
}

/** Indexes of the cell styles that show a number as a date. */
private fun readDateStyles(stream: InputStream): Set<Int> {
    val dateFormats = (14..22).mapTo(HashSet()) { "$it" }
    val styles = HashSet<Int>()
    parseXml(stream, object : XmlHandler() {
        var inCellStyles = false
        var index = 0

        override fun start(name: String, attributes: Attributes) {
            when (name) {
                "numFmt" -> {
                    val code = attributes.getValue("formatCode").orEmpty().replace(FormatLiteral, "").lowercase(Locale.US)
                    if ('y' in code || "mmm" in code || "d/m" in code) attributes.getValue("numFmtId")?.let(dateFormats::add)
                }
                "cellXfs" -> inCellStyles = true
                "xf" -> if (inCellStyles) {
                    if (attributes.getValue("numFmtId").orEmpty() in dateFormats) styles.add(index)
                    index++
                }
            }
        }

        override fun end(name: String) {
            if (name == "cellXfs") inCellStyles = false
        }
    })
    return styles
}

private val FormatLiteral = Regex("\"[^\"]*\"|\\[[^\\]]*\\]")
private const val MAX_SHEET_ROWS = 60_000
private const val MAX_SHEET_COLUMNS = 300

private fun readSheet(stream: InputStream, strings: List<String>, dateStyles: Set<Int>): Sheet {
    val rows = ArrayList<List<String>>()
    val merges = ArrayList<Merge>()
    parseXml(stream, object : XmlHandler() {
        var row = ArrayList<String>()
        var rowIndex = -1
        var column = -1
        var type = ""
        var isDate = false
        var inValue = false
        val content = StringBuilder()

        override fun start(name: String, attributes: Attributes) {
            when (name) {
                "row" -> {
                    row = ArrayList()
                    rowIndex = attributes.getValue("r")?.toIntOrNull()?.minus(1) ?: (rowIndex + 1)
                    column = -1
                }
                "c" -> {
                    column = attributes.getValue("r")?.let(::cellPosition)?.second ?: (column + 1)
                    type = attributes.getValue("t").orEmpty()
                    isDate = type.isEmpty() && (attributes.getValue("s")?.toIntOrNull() ?: -1) in dateStyles
                    content.setLength(0)
                }
                "v", "t" -> inValue = true
                "mergeCell" -> {
                    val corners = attributes.getValue("ref").orEmpty().split(':').mapNotNull(::cellPosition)
                    if (corners.size == 2) merges.add(Merge(corners[0].first, corners[0].second, corners[1].first, corners[1].second))
                }
            }
        }

        override fun text(value: CharArray, start: Int, length: Int) {
            if (inValue) content.append(value, start, length)
        }

        override fun end(name: String) {
            when (name) {
                "v", "t" -> inValue = false
                "c" -> if (content.isNotEmpty() && column in 0 until MAX_SHEET_COLUMNS) {
                    while (row.size < column) row.add("")
                    row.add(cellText(content.toString()))
                }
                "row" -> if (rowIndex < MAX_SHEET_ROWS) {
                    while (rows.size < rowIndex) rows.add(emptyList())
                    rows.add(row)
                }
            }
        }

        private fun cellText(text: String): String = when (type) {
            "s" -> text.toIntOrNull()?.let(strings::getOrNull).orEmpty()
            "b" -> if (text == "1") "Yes" else "No"
            "e" -> ""
            "", "n" -> if (isDate) excelDate(text) else plainNumber(text)
            else -> text
        }
    })
    return Sheet(rows, merges)
}

private val CellReference = Regex("\\$?([A-Z]{1,3})\\$?(\\d+)")

/** "B3" → row 2, column 1. */
internal fun cellPosition(reference: String): Pair<Int, Int>? {
    val (letters, number) = CellReference.matchEntire(reference)?.destructured ?: return null
    return number.toInt() - 1 to letters.fold(0) { total, letter -> total * 26 + (letter - 'A' + 1) } - 1
}

/** Excel counts days from the end of 1899. */
internal fun excelDate(serial: String): String {
    val days = serial.toDoubleOrNull() ?: return serial
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
    return format.format(Date(Math.round((days - 25_569) * 86_400_000)))
}

/** Spreadsheets store 0.3 as 0.30000000000000004; twelve digits are plenty. */
internal fun plainNumber(text: String): String {
    if (text.length < 15 && 'E' !in text && 'e' !in text) return text
    val number = text.toDoubleOrNull() ?: return text
    return BigDecimal(number).round(MathContext(12)).stripTrailingZeros().toPlainString()
}

// ─── JSON ───────────────────────────────────────────────────────────────────

/** A list of records, or the first one found inside the document; map features give their properties. */
fun readJsonTable(source: Reader): RawTable {
    val records = findRecords(JsonParser.parseReader(source), 0) ?: throw UnreadableTableException()
    val rows = records.filterIsInstance<JsonObject>().map { record ->
        val properties = record.get("properties")
        if (record.has("geometry") && properties is JsonObject) mapProperties(properties) else textFields(record)
    }
    return recordsToTable(rows)
}

private fun recordsToTable(records: List<Map<String, String>>): RawTable {
    val names = LinkedHashSet<String>()
    records.forEach { names.addAll(it.keys) }
    if (names.isEmpty()) throw UnreadableTableException()
    return RawTable(names.toList(), records.map { record -> names.map { record[it].orEmpty() } })
}

internal fun textFields(record: JsonObject): Map<String, String> = record.entrySet().mapNotNull { (name, value) ->
    when {
        value.isJsonNull -> name to ""
        value.isJsonPrimitive -> name to value.asString.trim()
        else -> null
    }
}.toMap()

private fun findRecords(element: JsonElement, depth: Int): JsonArray? = when {
    element is JsonArray -> element.takeIf { array -> array.size() > 0 && array.all { it is JsonObject } }
    element is JsonObject && depth < 4 -> element.entrySet().firstNotNullOfOrNull { (_, value) -> findRecords(value, depth + 1) }
    else -> null
}

private val AttributeRow = Regex("<th>(.*?)</th>\\s*<td>(.*?)</td>", RegexOption.DOT_MATCHES_ALL)

/** Older map layers keep their attributes as an HTML table inside one "Description" field. */
private fun mapProperties(properties: JsonObject): Map<String, String> {
    val own = textFields(properties)
    val html = own["Description"] ?: return own
    val attributes = AttributeRow.findAll(html).associate { it.groupValues[1].trim() to it.groupValues[2].trim() }
    if (attributes.isEmpty()) return own
    return attributes.filterKeys { it != "INC_CRC" && it != "FMEL_UPD_D" }.mapValues { (_, value) -> if (value == "null") "" else value }
}
