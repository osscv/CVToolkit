package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodTest {
    private fun label(text: String, compact: Boolean = false) = parsePeriod(text, compact)?.label()

    @Test
    fun readsTheWaysCataloguesWritePeriods() {
        assertEquals("25 Dec 2026", label("2026-12-25"))
        assertEquals("25 Dec 2026", label("2026-12-25T02:10:18+08:00"))
        assertEquals("3 Nov 2025", label("3/11/2025"))
        assertEquals("3 Nov 2025", label("2025/11/03"))
        assertEquals("Nov 2025", label("2025-11"))
        assertEquals("Nov 2025", label("2025M11"))
        assertEquals("Nov 2025", label("2025 Nov"))
        assertEquals("Nov 2025", label("November 2025"))
        assertEquals("3 Nov 2025", label("3 Nov 2025"))
        assertEquals("Q3 2025", label("2025-Q3"))
        assertEquals("Q3 2025", label("2025 3Q"))
        assertEquals("Q3 2025", label("3Q2025"))
        assertEquals("2025", label("2025"))
        assertEquals("2025", label("2025p"))
        assertEquals("2023/24", label("2023/24"))
        assertEquals("2023/24", label("FY2023/2024"))
    }

    @Test
    fun leavesOtherTextAlone() {
        listOf("", "12", "3 rooms", "1,234", "20251", "2025-13-01", "2023/25", "May be late", "A2025").forEach { assertNull(it, label(it)) }
    }

    @Test
    fun bareDigitsNeedAColumnThatSaysDate() {
        assertNull(label("202511"))
        assertEquals("Nov 2025", label("202511", compact = true))
        assertEquals("3 Nov 2025", label("20251103", compact = true))
    }

    @Test
    fun sortsAcrossPrecisions() {
        val sorted = listOf("2025-03", "2024", "2025-01-15", "2025 Q3").sortedBy { parsePeriod(it) }
        assertEquals(listOf("2024", "2025-01-15", "2025-03", "2025 Q3"), sorted)
        assertTrue(parsePeriod("2025-01-01 10:30")!! > parsePeriod("2025-01-01 09:00")!!)
    }

    @Test
    fun firstDaysStandForTheirPeriod() {
        fun precision(vararg days: String) = displayPrecision(days.map { parsePeriod(it)!! })
        assertEquals(Precision.YEAR, precision("2023-01-01", "2024-01-01"))
        assertEquals(Precision.QUARTER, precision("2024-01-01", "2024-04-01", "2024-07-01"))
        assertEquals(Precision.MONTH, precision("2024-01-01", "2024-02-01"))
        assertEquals(Precision.DAY, precision("2024-01-01", "2024-01-02"))
    }
}
