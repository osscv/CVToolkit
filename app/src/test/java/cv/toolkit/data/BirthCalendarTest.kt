package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.Period
import java.time.temporal.IsoFields

class BirthCalendarTest {
    private fun day(text: String) = CivilDay.parse(text)!!

    @Test
    fun daysAgreeWithJavaTime() {
        var date = LocalDate.of(1896, 1, 1)
        while (date.year < 2104) {
            val day = CivilDay(date.year, date.monthValue, date.dayOfMonth)
            assertEquals(date.toEpochDay().toInt(), day.epochDay)
            assertEquals(day, CivilDay.ofEpochDay(day.epochDay))
            assertEquals(date.dayOfWeek.value, day.weekday)
            assertEquals(date.dayOfYear, day.dayOfYear)
            assertEquals(date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR), day.isoWeek)
            assertEquals(date.toString(), day.toString())
            date = date.plusDays(1)
        }
    }

    @Test
    fun onlyRealDaysAreRead() {
        assertEquals(CivilDay(2000, 2, 29), CivilDay.parse("2000-02-29T08:00:00"))
        assertNull(CivilDay.parse("2001-02-29"))
        assertNull(CivilDay.parse("2001-13-01"))
        assertNull(CivilDay.parse("soon"))
    }

    @Test
    fun ageAgreesWithJavaTime() {
        val today = LocalDate.of(2026, 3, 1)
        for (back in 0L..3000L) {
            val born = today.minusDays(back)
            val expected = Period.between(born, today)
            assertEquals("born $born", Age(expected.years, expected.months, expected.days), ageOn(day("$today"), day("$born")))
        }
        assertEquals(Age(0, 0, 0), ageOn(day("2026-03-01"), day("2026-03-01")))
        assertEquals(Age(22, 11, 30), ageOn(day("2023-02-28"), day("2000-02-29")))
        assertNull(ageOn(day("2026-03-01"), day("2026-03-02")))
    }

    @Test
    fun nextBirthday() {
        assertEquals(0, daysToBirthday(day("2026-03-12"), day("2000-03-12")))
        assertEquals(364, daysToBirthday(day("2026-03-13"), day("2000-03-12")))
        assertEquals(1, daysToBirthday(day("2026-02-28"), day("2000-02-29")))
        assertEquals(1, daysToBirthday(day("2028-02-28"), day("2000-02-29")))
    }

    @Test
    fun birthsAreFoundByDay() {
        val days = (day("2020-01-01").epochDay..day("2021-07-31").epochDay).map { CivilDay.ofEpochDay(it) to it % 100 }
        val calendar = BirthCalendar(days.filter { it.first != day("2020-05-05") }.shuffled())
        assertEquals(day("2020-01-01"), calendar.first)
        assertEquals(day("2021-07-31"), calendar.last)
        assertEquals(day("2020-02-29").epochDay % 100, calendar.on(day("2020-02-29")))
        assertNull(calendar.on(day("2020-05-05")))
        assertNull(calendar.on(day("2019-12-31")))
        assertNull(calendar.on(day("2021-08-01")))
        assertEquals(365, calendar.inYear(2020).size)
        assertEquals(212, calendar.inYear(2021).size)
        assertEquals(listOf("2020-02-29"), calendar.sameDay(2, 29).map { it.date })
        assertEquals(listOf("2020-08-01"), calendar.sameDay(8, 1).map { it.date })
    }
}
