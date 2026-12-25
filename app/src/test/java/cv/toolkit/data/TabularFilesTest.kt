package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.StringReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class TabularFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun scan(text: String, filters: Map<String, String> = emptyMap(), limit: Int = 60_000) = scanCsv(StringReader(text), filters, limit)

    // ── CSV ──

    @Test
    fun quotedFieldsKeepTheirCommasQuotesAndLines() {
        val csv = CsvReader(StringReader("a,\"b, c\",\"say \"\"hi\"\"\"\r\n\"two\nlines\",,3"))
        assertEquals(listOf("a", "b, c", "say \"hi\""), csv.next())
        assertEquals(listOf("two\nlines", "", "3"), csv.next())
        assertNull(csv.next())
    }

    @Test
    fun findsTheDelimiter() {
        assertEquals(',', sniffDelimiter("a,b;c\n1,2;3\n"))
        assertEquals(';', sniffDelimiter("name;value\nx;1,5\ny;2,5\n"))
        assertEquals('\t', sniffDelimiter("a\tb\n1\t2\n"))
    }

    @Test
    fun readsEveryEncodingTheseSitesUse() {
        fun read(bytes: ByteArray) = openText(bytes.inputStream()).use { it.readText() }
        assertEquals("Éire", read(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Éire".toByteArray()))
        assertEquals("Éire", read("Éire".toByteArray()))
        assertEquals("Éire", read("Éire".toByteArray(charset("windows-1252"))))
        assertEquals("Éire", read(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Éire".toByteArray(Charsets.UTF_16LE)))
    }

    @Test
    fun titleLinesAndBlankLinesAreNotData() {
        val scan = scan("Births by state,,\n\nState,Year,Births\nJohor,2023,60000\n\nKedah,2023,30000\n")
        assertEquals(listOf("State", "Year", "Births"), scan.columns)
        assertEquals(listOf(listOf("Johor", "2023", "60000"), listOf("Kedah", "2023", "30000")), scan.rows)
        assertTrue(scan.complete)
    }

    @Test
    fun shortRowsAreFilledUp() {
        assertEquals(listOf("1", "", ""), scan("a,b,c\n1\n2,3,4\n").rows[0])
    }

    @Test
    fun aLongFileIsFilteredWhileItIsRead() {
        val text = "state,value\n" + (1..100).joinToString("\n") { "${if (it % 2 == 0) "Johor" else "Kedah"},$it" }
        val first = scan(text, limit = 10)
        assertEquals(10, first.rows.size)
        assertEquals(100, first.matching)
        assertFalse(first.complete)
        val johor = scan(text, mapOf("state" to "Johor"), limit = 60)
        assertEquals(50, johor.rows.size)
        assertTrue(johor.complete)
        assertEquals("the names left out by the filter can still be picked", listOf("Kedah", "Johor"), johor.choices["state"])
    }

    @Test
    fun headersAreMadeUnique() {
        assertEquals(listOf("Total", "Column 2", "Total (2)"), uniqueNames(listOf("Total", " ", "Total")))
    }

    // ── Spreadsheets ──

    @Test
    fun findsTheTableInASheetLaidOutForReading() {
        val sheet = Sheet(
            cells = listOf(
                listOf("Population by district", "", ""),
                listOf("District", "2023", ""),
                listOf("", "Male", "Female"),
                listOf("Kuching", "", ""),
                listOf("Bau", "10", "11"),
                listOf("Lundu", "20", "21"),
                listOf("Source: census", "", ""),
            ),
            merges = listOf(Merge(0, 0, 0, 2), Merge(1, 0, 2, 0), Merge(1, 1, 1, 2), Merge(3, 0, 3, 2)),
        )
        val table = sheetToTable(sheet)!!
        assertEquals(listOf("Section", "District", "2023 · Male", "2023 · Female"), table.columns)
        assertEquals(listOf(listOf("Kuching", "Bau", "10", "11"), listOf("Kuching", "Lundu", "20", "21")), table.rows)
    }

    @Test
    fun aSheetWithoutATableIsNotOne() {
        assertNull(sheetToTable(Sheet(listOf(listOf("Only a note")), emptyList())))
        assertNull(sheetToTable(Sheet(emptyList(), emptyList())))
    }

    @Test
    fun readsAWorkbook() {
        val file = workbook(
            strings = "<si><t>Month</t></si><si><r><t>Visi</t></r><r><t>tors</t></r></si>",
            sheet = """<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
                <row r="2"><c r="A2" s="1"><v>45292</v></c><c r="B2"><v>0.30000000000000004</v></c></row>
                <row r="4"><c r="A4" s="1"><v>45323</v></c><c r="B4"><v>12</v></c></row>""",
        )
        val table = readXlsx(file)
        assertEquals(listOf("Month", "Visitors"), table.columns)
        assertEquals(listOf(listOf("2024-01-01", "0.3"), listOf("2024-02-01", "12")), table.rows)
    }

    @Test
    fun aFileThatIsNoWorkbookIsReported() {
        val page = folder.newFile("page.xlsx").apply { writeText("<!doctype html>") }
        assertThrows(UnreadableTableException::class.java) { readXlsx(page) }
    }

    @Test
    fun cellReferences() {
        assertEquals(2 to 1, cellPosition("B3"))
        assertEquals(0 to 26, cellPosition("\$AA\$1"))
        assertNull(cellPosition("x"))
    }

    private fun workbook(strings: String, sheet: String): File = folder.newFile("book.xlsx").apply {
        val space = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
        ZipOutputStream(outputStream()).use { zip ->
            fun entry(name: String, text: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            entry("xl/sharedStrings.xml", "<sst $space>$strings</sst>")
            entry("xl/styles.xml", "<styleSheet $space><cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/></cellXfs></styleSheet>")
            entry("xl/worksheets/sheet1.xml", "<worksheet $space><sheetData>$sheet</sheetData></worksheet>")
        }
    }

    // ── JSON ──

    @Test
    fun findsTheRecordsInsideADocument() {
        val table = readJsonTable(StringReader("""{"meta":{"n":2},"data":{"rows":[{"a":1,"b":null},{"a":2,"c":"x"}]}}"""))
        assertEquals(listOf("a", "b", "c"), table.columns)
        assertEquals(listOf(listOf("1", "", ""), listOf("2", "", "x")), table.rows)
        assertThrows(UnreadableTableException::class.java) { readJsonTable(StringReader("""{"message":"none"}""")) }
    }

    @Test
    fun mapLayersGiveTheirAttributes() {
        val description = "<table><tr><th>NAME</th> <td>Bishan Park</td></tr><tr><th>INC_CRC</th> <td>9F</td></tr></table>"
        val table = readJsonTable(
            StringReader("""{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{},"properties":{"Name":"kml_1","Description":"$description"}}]}"""),
        )
        assertEquals(listOf("NAME"), table.columns)
        assertEquals(listOf(listOf("Bishan Park")), table.rows)
    }
}
