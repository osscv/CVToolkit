package cv.toolkit.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DatasetSourcesTest {
    private fun json(text: String) = JsonParser.parseString(text) as JsonObject

    // ── Paging ──

    private fun records(count: Int) = List(count) { """{"_id":$it,"month":"2024-01","price":"$it"}""" }.joinToString(",")

    private fun store(count: Int, total: Int?) = json(
        """{"fields":[{"id":"_id"},{"id":"month"},{"id":"price"}],"records":[${records(count)}]${total?.let { ",\"total\":$it" }.orEmpty()}}""",
    )

    @Test
    fun theNextPageStartsAfterThisOne() {
        val first = readDatastore(store(3, total = 5), offset = 0)
        assertEquals(listOf("month", "price"), first.table.columns)
        assertEquals(3, first.next)
        assertEquals(5, first.total)
        assertFalse(first.complete)
        val last = readDatastore(store(2, total = 5), offset = 3)
        assertNull(last.next)
        assertTrue(last.complete)
    }

    @Test
    fun withoutATotalOnlyAFullPageHasMore() {
        assertNull(readDatastore(store(3, total = null), offset = 0).next)
        assertNull("an empty page ends the table", readDatastore(store(0, total = 9), offset = 6).next)
    }

    // ── data.gov.my ──

    @Test
    fun fieldTagsGiveTypeAndUnit() {
        assertEquals(ColumnMeta("Exports", "Value of exports", ColumnKind.NUMBER, "RM mil"), malaysiaColumn("Exports", "[Float, RM mil] Value of exports"))
        assertEquals(ColumnMeta("State", "One of 16 states", ColumnKind.CATEGORY), malaysiaColumn("State", "[Categorical] One of 16 states"))
        assertEquals(ColumnMeta("Date", "Year", ColumnKind.DATE), malaysiaColumn("Date", "[Date] Year"))
        assertEquals(ColumnMeta("Plain", "No tag"), malaysiaColumn("Plain", "No tag"))
    }

    @Test
    fun yearlyFilesAreFoundByTheLastUpdate() {
        assertEquals(listOf("https://x/births.csv"), malaysiaFileUrls("https://x/births.csv", "2026-05-01"))
        assertEquals(
            listOf("https://x/cars_2026.csv", "https://x/cars_2026-05.csv"),
            malaysiaFileUrls("https://x/cars_YYYY-MM-DD.csv", "2026-05-01"),
        )
    }

    @Test
    fun outdatedApiCopiesAreReadFromTheFile() {
        val fields = """"fields":[{"name":"date","title_en":"Date","description_en":"[Date] Year"}],"title_en":"Population""""
        val stale = readMalaysiaInfo(json("""{"exclude_openapi":true,"link_csv":"https://x/p.csv","data_as_of":"2025",$fields}"""), "p", "", "")
        assertEquals("https://x/p.csv", stale.files.single().url)
        assertEquals("CSV", stale.files.single().format)
        assertTrue("Data up to" to "2025" in stale.details)
        val live = readMalaysiaInfo(json("""{"exclude_openapi":false,"link_csv":"https://x/p.csv",$fields}"""), "p", "", "")
        assertNull(live.files.single().url)
        assertEquals(ColumnKind.DATE, live.columns.getValue("date").kind)
    }

    // ── data.gov.sg ──

    @Test
    fun columnTypesComeFromTheDescription() {
        val info = readSingaporeInfo(
            json(
                """{"name":"Resale prices","format":"CSV","managedBy":"HDB","coverageStart":"2017-01-01T00:00:00+08:00","coverageEnd":"2026-12-01T00:00:00+08:00",
                "columnMetadata":{"metaMapping":{
                  "b":{"name":"resale_price","columnTitle":"Resale price","dataType":"Numeric","index":"1"},
                  "a":{"name":"month","columnTitle":"Month","dataType":"Month (YYYY-MM)","index":"0"},
                  "c":{"name":"town","columnTitle":"Town","dataType":"Text","index":"2"}}}}""",
            ),
            "d_1", "",
        )
        assertEquals(listOf("month", "resale_price", "town"), info.columns.keys.toList())
        assertEquals(listOf(ColumnKind.DATE, ColumnKind.NUMBER, null), info.columns.values.map { it.kind })
        assertTrue("Covers" to "1 Jan 2017 to 1 Dec 2026" in info.details)
        assertEquals("https://data.gov.sg/datasets/d_1/view", info.webUrl)
    }

    // ── Files ──

    @Test
    fun formatsHaveOneName() {
        assertEquals("CSV", normalFormat("csv", null))
        assertEquals("CSV", normalFormat("text/csv", null))
        assertEquals("XLSX", normalFormat("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", null))
        assertEquals("XLSX", normalFormat("", "https://x/files/Report 2024.xlsx?download=1"))
        assertEquals("File", normalFormat(null, "https://x/api/records"))
    }

    @Test
    fun opensTheLatestFileItCanRead() {
        fun file(name: String, format: String) = DatasetFile(name, name, format, "https://x")
        val files = listOf(file("Report 2025", "PDF"), file("Data 2022", "XLSX"), file("Data 2024", "XLSX"), file("Data 2023", "XLSX"))
        assertEquals("Data 2024", defaultFile(files)?.name)
        assertEquals("Report 2025", defaultFile(files.take(1))?.name)
        assertNull(defaultFile(emptyList()))
    }

    @Test
    fun descriptionsBecomePlainText() {
        assertEquals("Bold & plain\n• one\n• two", plainText("<b>Bold</b> &amp; plain<ul><li>one</li><li>two</li></ul>"))
        assertEquals("See the guide", plainText("See [the guide](https://x)"))
    }
}
