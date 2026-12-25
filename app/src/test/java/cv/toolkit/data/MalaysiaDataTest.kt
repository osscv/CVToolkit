package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MalaysiaDataTest {
    @Test
    fun datasetAddressKeepsTheSlashThatAvoidsARedirect() {
        assertEquals(
            "https://api.data.gov.my/data-catalogue/?id=fuelprice&sort=-date&limit=10&filter=level@series_type",
            malaysiaDataset("fuelprice", 10, "level@series_type"),
        )
        assertEquals("https://api.data.gov.my/data-catalogue/?id=epf_dividend&sort=-date&limit=5", malaysiaDataset("epf_dividend", 5))
    }

    @Test
    fun labelsDates() {
        assertEquals("May 2026", monthLabel("2026-05-01"))
        assertEquals("1 May 2026", dayLabel("2026-05-01"))
        assertEquals("25 Dec 2026", dayLabel("2026-12-25T14:40:00"))
        assertEquals("2026", yearLabel("2026-05-01"))
        assertEquals("not a date", monthLabel("not a date"))
        assertEquals("2026-13-01", dayLabel("2026-13-01"))
    }

    @Test
    fun namesWeekdays() {
        assertEquals("Friday", weekdayName("2026-12-25"))
        assertEquals("Monday", weekdayName("2026-11-30"))
        assertEquals("", weekdayName(""))
    }

    @Test
    fun countsBackMonthsAndDays() {
        assertEquals("2025-12-24", monthsBefore("2026-12-24", 12))
        assertEquals("2025-12-15", monthsBefore("2026-01-15", 1))
        assertEquals("2026-01-01", monthsBefore("2026-12-01", 11))
        assertEquals("2026-11-23", daysBefore("2026-11-30", 7))
        assertEquals("2025-12-29", daysBefore("2026-01-05", 7))
        assertEquals("2028-02-29", daysBefore("2028-03-01", 1))
    }

    @Test
    fun usesMalaysianTimeWhereverThePhoneIs() {
        // 2026-12-24 17:30 UTC is already the 25th in Kuala Lumpur.
        assertEquals("2026-12-25T01:30:00", malaysiaNow(1_798_133_400_000))
    }

    @Test
    fun findsTheSameMonthAYearEarlier() {
        val series = listOf(Dated("2025-06-01", 1.0), Dated("2025-07-01", 2.0), Dated("2026-06-01", 3.0))
        assertEquals(1.0, series.yearBefore(series.last())!!.value, 0.0)
        assertNull(series.yearBefore(series.first()))
    }

    @Test
    fun writesChangesInPoints() {
        assertEquals("-0.15 points", pointsText(-0.15))
        assertEquals("+0.1 points", pointsText(0.1, 1))
        assertEquals("+1.00 point", pointsText(1.0))
        assertEquals("No change", pointsText(0.0))
        assertEquals("No change", pointsText(-0.001))
    }

    @Test
    fun roundsAwayBinaryNoise() {
        assertEquals(-0.05, roundTo(3.37 - 3.42, 2), 0.0)
        assertEquals(0.0, roundTo(1.9 - 1.9000000001, 1), 0.0)
        assertEquals("3.70", fixedNumber(3.7))
        assertEquals("1,234.50", fixedNumber(1234.5))
    }
}

class MalaysiaWeatherTest {
    @Test
    fun translatesForecastPhrases() {
        assertEquals("No rain", weatherText("Tiada Hujan"))
        assertEquals("Rain", weatherText("Hujan"))
        assertEquals("Scattered rain", weatherText("Hujan di beberapa tempat"))
        assertEquals("Thunderstorms in most places", weatherText("Ribut petir di kebanyakan tempat"))
        assertEquals("Widespread rain", weatherText("Hujan menyeluruh"))
        assertEquals("Scattered thunderstorms inland", weatherText("Ribut petir di beberapa tempat di kawasan pedalaman"))
        assertEquals("Isolated rain on the coast", weatherText("Hujan di satu dua tempat di kawasan pantai"))
        assertEquals("Windy", weatherText("Berangin"))
        assertEquals("Salji", weatherText("Salji"))
        assertEquals("–", weatherText(null))
    }

    @Test
    fun picksTheSky() {
        assertEquals(MalaysiaSky.CLEAR, malaysiaSkyOf("Tiada Hujan"))
        assertEquals(MalaysiaSky.STORM, malaysiaSkyOf("Ribut petir"))
        assertEquals(MalaysiaSky.RAIN, malaysiaSkyOf("Hujan menyeluruh"))
        assertEquals(MalaysiaSky.UNKNOWN, malaysiaSkyOf(null))
    }

    @Test
    fun translatesWhen() {
        assertEquals("Afternoon and night", weatherWhen("Petang dan Malam"))
        assertEquals("All day", weatherWhen("Sepanjang Hari"))
        assertNull(weatherWhen(null))
    }

    @Test
    fun ordersOnePlaceFromToday() {
        fun day(id: String, date: String) = ForecastDay(ForecastPlace(id, "Kuala Lumpur"), date, null, null, null, null, null, 24, 33)
        val all = listOf(day("Ds058", "2026-12-27"), day("Ds058", "2026-12-25"), day("Ds058", "2026-12-24"), day("Tn077", "2026-12-25"))
        assertEquals(listOf("2026-12-25", "2026-12-27"), forecastFor(all, "Ds058", "2026-12-25").map { it.date })
        assertEquals(listOf("Ds058", "Tn077"), forecastPlaces(all).map { it.id })
    }

    private fun warning(from: String?, to: String?, title: String = "Rough Seas Warning", text: String = "Waves", issued: String = "2026-12-25T13:00:00") =
        WeatherWarning(WarningIssue(issued, title), from, to, title.uppercase(), text, null)

    @Test
    fun joinsRepeatsOfOneBulletinAndDropsWhatIsOver() {
        val rows = listOf(
            warning("2026-12-25T00:00:00", "2026-12-30T23:59:59"),
            warning("2026-12-26T00:00:00", "2026-12-28T23:59:59"),
            warning("2026-12-25T13:00:00", "2026-12-25T17:00:00", "Thunderstorms Warning", "Storms", "2026-12-25T12:40:00"),
            warning("2026-12-24T00:00:00", "2026-12-24T23:59:59", "Continuous Rain Warning", "Rain"),
            warning(null, null, "No Advisory", "No tropical cyclone"),
        )
        val current = currentWarnings(rows, "2026-12-25T14:00:00")
        assertEquals(listOf("Rough Seas Warning", "Thunderstorms Warning"), current.map { it.issue?.title })
        assertEquals("2026-12-25T00:00:00", current[0].validFrom)
        assertEquals("2026-12-30T23:59:59", current[0].validTo)
    }

    @Test
    fun findsWarningsThatNameAPlace() {
        val rows = listOf(warning(null, null, text = "over Selangor (Klang, Sepang)"), warning(null, null, text = "over Kedah"))
        assertEquals(1, warningsNaming("Klang", rows).size)
        assertTrue(warningsNaming("Lang", rows).isEmpty())
    }

    @Test
    fun splitsABulletinAtItsPoints() {
        val text = "SECTION A: FOR MALAYSIAN WATERS 1) WARNING ON SEAS Strong winds. 2) THUNDERSTORMS Rain. SECTION B: FOR SHIPPING 1) WARNING Winds."
        assertEquals(
            listOf(
                "SECTION A: FOR MALAYSIAN WATERS", "1) WARNING ON SEAS Strong winds.", "2) THUNDERSTORMS Rain.",
                "SECTION B: FOR SHIPPING", "1) WARNING Winds.",
            ),
            warningParagraphs(text),
        )
    }

    @Test
    fun writesTimesPlacesAndDistances() {
        assertEquals("25 Dec 2026, 5:00 pm", dateTimeLabel("2026-12-25T17:00:00"))
        assertEquals("26 Dec 2026, 12:00 am", dateTimeLabel("2026-12-26T00:00:00"))
        assertEquals("25 Dec 2026, 12:05 pm", dateTimeLabel("2026-12-25T12:05:00"))
        assertEquals("907 km east of Semporna, Sabah", distanceText("907km E Semporna,Sabah"))
        assertEquals("1,710 km southeast of Semporna, Sabah", distanceText("1,710km SE Semporna,Sabah"))
        assertEquals("somewhere", distanceText("somewhere"))
        assertEquals("2.15° S, 98.48° E", positionText(-2.154147, 98.477493))
        assertEquals("Continuous rain warning (alert)", sentenceCase("CONTINUOUS RAIN WARNING (ALERT)"))
    }
}
