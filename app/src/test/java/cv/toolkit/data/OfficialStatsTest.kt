package cv.toolkit.data

import com.google.gson.JsonParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class OfficialStatsTest {
    @Test
    fun csvCellsComeInTheOrderAskedFor() {
        val text = "\uFEFFdate,sex,abs,rate\r\n2017-01-01,female,203741,24.48\r\n\r\n2018-01-01,male,206352,\r\n"
        val rows = parseCsv(text, listOf("rate", "date")) { it }
        assertEquals(listOf(listOf("24.48", "2017-01-01"), listOf("", "2018-01-01")), rows)
    }

    @Test
    fun csvRowsThatCannotBeReadAreLeftOut() {
        val numbers = parseCsv("a\n1\nx\n3", listOf("a")) { (cell) -> cell.toIntOrNull() }
        assertEquals(listOf(1, 3), numbers)
    }

    @Test
    fun aPageInsteadOfAFileIsReported() {
        assertThrows(JsonParseException::class.java) { parseCsv("<!doctype html>", listOf("date")) { it } }
        assertThrows(JsonParseException::class.java) { parseCsv("", listOf("date")) { it } }
    }

    @Test
    fun placesStartWithTheCountryAndIgnoreThePrefix() {
        assertEquals(
            listOf("Malaysia", "Johor", "W.P. Kuala Lumpur", "Perlis"),
            placesInOrder(listOf("Perlis", "W.P. Kuala Lumpur", "Malaysia", "Johor", "Malaysia")),
        )
    }

    @Test
    fun rankCountsFromTheLargest() {
        val values = mapOf("a" to 1.0, "b" to 5.0, "c" to 3.0)
        assertEquals("2 of 3", rankText("c", values))
        assertNull(rankText("d", values))
    }

    @Test
    fun figures() {
        assertEquals("516,700", shortFigure(516_700.0))
        assertEquals("17.41M", shortFigure(17_406_800.0))
        assertEquals("1.74T", shortFigure(1.735647167e12))
        assertEquals("437.7M", shortFigure(437_710_000.0))
        assertEquals("–", wholeNumber(null))
        assertEquals("0", wholeNumber(-0.2))
        assertEquals("+168,900", signedCount(168_900.0))
        assertEquals("-1,204", signedCount(-1204.0))
        assertEquals("No change", signedCount(0.0))
        assertEquals("21.7%", shareText(7454.2, 34389.4))
        assertEquals("–", shareText(1.0, 0.0))
    }

    @Test
    fun growthPerYearCompounds() {
        assertEquals(10.0, growthPerYear(100.0, 121.0, 2)!!, 1e-9)
        assertNull(growthPerYear(0.0, 121.0, 2))
        assertNull(growthPerYear(100.0, 121.0, 0))
    }

    @Test
    fun nationalities() {
        assertEquals("All nationalities", nationalityName("ALL"))
        assertEquals("Singapore", nationalityName("SGP"))
        assertEquals("Hong Kong", nationalityName("HKG"))
        assertEquals("QQQ", nationalityName("QQQ"))
    }
}
