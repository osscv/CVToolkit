package cv.toolkit.screens

import cv.toolkit.data.Age
import cv.toolkit.data.Dated
import cv.toolkit.data.MALAYSIA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows below are copied from, or shaped like, what the services really send. */
class SocietyStatisticsTest {
    // ─── Population ─────────────────────────────────────────────────────────

    private fun group(state: String, sex: String, age: String, ethnicity: String, people: Double) =
        PopulationGroup(state, 2026, sex, age, ethnicity, people)

    private val groups = listOf(
        group("Johor", "both", "overall", "overall", 100.0),
        group("Johor", "male", "overall", "overall", 60.0),
        group("Johor", "female", "overall", "overall", 40.0),
        group("Johor", "both", "overall", "chinese", 30.0),
        group("Johor", "both", "10-14", "overall", 20.0),
        group("Johor", "both", "5-9", "overall", 10.0),
        group("Johor", "both", "85+", "overall", 5.0),
        group("Perlis", "both", "overall", "overall", 10.0),
        group("Perlis", "both", "85+", "overall", 1.0),
    )

    @Test
    fun populationIsReadInThousandsByStateAndYear() {
        val older = listOf(
            PopulationRow("2023-01-01", "Johor", 4100.9),
            PopulationRow("2023-01-01", "Malaysia", 33401.8),
            PopulationRow("2022-01-01", "Johor", null),
        )
        val byState = populationByState(older, groups)
        assertEquals(mapOf("Johor" to 4_100_900.0), byState[2023])
        assertEquals(mapOf("Johor" to 100.0, "Perlis" to 10.0), byState[2026])
        assertNull(byState[2022])
    }

    @Test
    fun profileKeepsTotalsApartFromTheirParts() {
        val johor = PopulationProfile(groups, "Johor")
        assertEquals(100.0, johor.total, 0.0)
        assertEquals(60.0, johor.men, 0.0)
        assertEquals(listOf("5-9", "10-14", "85+"), johor.byAge.map { it.first })
        assertEquals(30.0, johor.aged(0, 14), 0.0)
        assertEquals(30.0, johor.byEthnicity.first { it.first == "Chinese" }.second, 0.0)

        val country = PopulationProfile(groups, MALAYSIA)
        assertEquals(110.0, country.total, 0.0)
        assertEquals(6.0, country.aged(65), 0.0)
    }

    // ─── Births, deaths and marriages ───────────────────────────────────────

    @Test
    fun aYearWithOnlyDeathsIsKept() {
        val births = listOf(VitalRow(MALAYSIA, 2024, 414_918.0, 12.2))
        val deaths = listOf(VitalRow(MALAYSIA, 2025, 199_807.0, 5.8), VitalRow(MALAYSIA, 2024, 198_992.0, 5.8))
        val years = vitalYears(births, deaths)
        assertEquals(listOf(2024, 2025), years.map { it.year })
        assertEquals(215_926.0, years[0].increase!!, 0.0)
        assertNull(years[1].increase)
    }

    @Test
    fun aMarriageIsCountedOnce() {
        val rows = listOf(
            MarriageRow(2024, "male", 190_304.0, 19.5),
            MarriageRow(2024, "female", 190_304.0, 22.1),
            MarriageRow(2023, "female", 188_100.0, 22.3),
        )
        assertEquals(
            listOf(MarriageYear(2023, 188_100.0, null, 22.3), MarriageYear(2024, 190_304.0, 19.5, 22.1)),
            marriageYears(rows),
        )
    }

    @Test
    fun ageNoteUsesSingularForOne() {
        assertEquals("and 1 month, 0 days", ageNote(Age(26, 1, 0)))
    }

    // ─── Arrivals ───────────────────────────────────────────────────────────

    @Test
    fun arrivalsAreSummedOverWholePeriodsOnly() {
        val series = (0 until 24).map { i -> Dated("%04d-%02d-01".format(2024 + (i + 9) / 12, (i + 9) % 12 + 1), (i + 1).toDouble()) }
        assertEquals("2026-09-01", series.last().date)
        assertEquals((13..24).sum().toDouble(), sumOfMonths(series, "2026-09-01", 12)!!, 0.0)
        assertEquals((1..12).sum().toDouble(), sumOfMonths(series, "2026-09-01", 12, skip = 12)!!, 0.0)
        assertNull(sumOfMonths(series, "2026-09-01", 12, skip = 13))
    }

    // ─── Economy ────────────────────────────────────────────────────────────

    @Test
    fun gdpSkipsGrowthRowsAndReadsMillions() {
        val row = gdpYear(listOf("abs", "2025-01-01", "1735647.167", "1667108.8", "50707.1", "48704.7"))!!
        assertEquals(1.735647167e12, row.gdp!!, 1.0)
        assertEquals(50_707.1, row.gdpPerPerson!!, 1e-6)
        assertEquals(48_704.7, row.gniPerPerson!!, 1e-6)
        assertNull(gdpYear(listOf("growth_yoy", "2025-01-01", "5.2", "4.7", "4.6", "4.1")))
    }

    @Test
    fun incomeGrowthStartsAtTheSurveyClosestToTenYearsBefore() {
        val years = listOf(1970, 2009, 2012, 2014, 2016, 2019, 2020, 2022, 2024)
        assertEquals(2014, surveyTenYearsBefore(years, 2024))
        assertEquals(2012, surveyTenYearsBefore(years, 2022))
        assertNull(surveyTenYearsBefore(years, 1970))
    }

    @Test
    fun labourCountsAreInThousandsAndMissingRatesStayMissing() {
        val month = labourMonth(listOf("2026-10-01", "17406.8", "16890.1", "516.7", "7101.0", "71.0", "", "3.0"))!!
        assertEquals(17_406_800.0, month.labourForce!!, 0.0)
        assertEquals(516_700.0, month.unemployed!!, 0.0)
        assertEquals(3.0, month.unemployment!!, 0.0)
        assertNull(month.employmentRatio)
        assertNull(labourMonth(listOf("", "", "", "", "", "", "", "")))
    }

    // ─── Crime ──────────────────────────────────────────────────────────────

    private fun crime(state: String, category: String, type: String, count: Double, year: Int = 2023) =
        CrimeRow("$year-01-01", state, category, type, count)

    private val crimes = listOf(
        crime("Malaysia", "assault", "all", 10_453.0),
        crime("Malaysia", "property", "all", 41_991.0),
        crime("Perak", "assault", "all", 700.0),
        crime("Perak", "property", "all", 2_000.0),
        crime("Malaysia", "assault", "robbery_solo_armed", 13.0),
        crime("Malaysia", "assault", "robbery_gang_unarmed", 2_578.0),
        crime("Malaysia", "property", "theft_vehicle_lorry", 764.0),
        crime("Malaysia", "property", "theft_vehicle_motorcar", 3_245.0),
        crime("Malaysia", "assault", "all", 22_327.0, year = 2016),
    )

    @Test
    fun nationalCrimesDoNotIncludeTheStatesAgain() {
        val all = crimesByPlace(crimes, CrimeType.ALL)
        assertEquals(mapOf(2016 to 22_327.0, 2023 to 52_444.0), all[MALAYSIA])
        assertEquals(mapOf(2023 to 2_700.0), all["Perak"])
    }

    @Test
    fun crimeTypesAreAddedUpFromTheirCodes() {
        assertEquals(10_453.0, crimesByPlace(crimes, CrimeType.VIOLENT)[MALAYSIA]!!.getValue(2023), 0.0)
        assertEquals(2_591.0, crimesByPlace(crimes, CrimeType.ROBBERY)[MALAYSIA]!!.getValue(2023), 0.0)
        assertEquals(4_009.0, crimesByPlace(crimes, CrimeType.VEHICLE)[MALAYSIA]!!.getValue(2023), 0.0)
        assertTrue(crimesByPlace(crimes, CrimeType.MURDER).isEmpty())
    }

    @Test
    fun crimeGroupsAreSplitWithoutTheirTotals() {
        assertEquals(listOf(CrimeType.BREAK_IN, CrimeType.VEHICLE, CrimeType.THEFT), CrimeType.PROPERTY.parts)
        assertEquals(CrimeType.entries - setOf(CrimeType.ALL, CrimeType.VIOLENT, CrimeType.PROPERTY), CrimeType.ALL.parts)
        assertTrue(CrimeType.MURDER.parts.isEmpty())
    }

    // ─── Health ─────────────────────────────────────────────────────────────

    @Test
    fun zerosAfterTheLastReportMeanNotReported() {
        val days = reported(
            listOf(
                CovidDay("2025-05-05", "Kedah", 174.0, 0.0, 0.0, 0.0),
                CovidDay("2025-05-03", "Kedah", 125.0, 0.0, 109.0, -523.0),
                CovidDay("2025-05-02", "Kedah", 0.0, 0.0, 0.0, 12.0),
                CovidDay("2025-05-01", "Kedah", 0.0, 0.0, 0.0, 0.0),
            ),
        )
        assertEquals(listOf("2025-05-01", "2025-05-02", "2025-05-03", "2025-05-05"), days.map { it.date })
        assertEquals(listOf(0.0, 12.0, null, null), days.map { it.active })
        assertEquals(listOf(0.0, 0.0, 109.0, null), days.map { it.recovered })
        assertEquals(174.0, days.last().cases, 0.0)
    }

    @Test
    fun monthTotalsAreInOrder() {
        val days = listOf(Dated("2025-05-02", 2.0), Dated("2025-04-30", 5.0), Dated("2025-05-01", 1.0))
        assertEquals(listOf(Dated("2025-04-01", 5.0), Dated("2025-05-01", 3.0)), monthTotals(days))
    }

    @Test
    fun donationsAreSplitByGroupOldestFirst() {
        val rows = listOf(
            DonationRow("2026-12-24", "all", 1104.0),
            DonationRow("2026-12-24", "ab", 58.0),
            DonationRow("2026-12-23", "all", 1241.0),
            DonationRow("2026-12-22", "all", null),
        )
        assertEquals(listOf(Dated("2026-12-23", 1241.0), Dated("2026-12-24", 1104.0)), donationsOf(rows, "all"))
    }

    @Test
    fun monthsThatAreNotCompleteAreLeftOut() {
        val january = (1..31).map { Dated("2026-01-%02d".format(it), 2.0) }
        val february = (1..28).map { Dated("2026-02-%02d".format(it), 1.0) }
        val december = (15..31).map { Dated("2025-12-%02d".format(it), 1.0) }
        val march = (1..30).map { Dated("2026-03-%02d".format(it), 1.0) }
        assertEquals(
            listOf(Dated("2026-01-01", 62.0), Dated("2026-02-01", 28.0)),
            fullMonths(december + january + february + march),
        )
    }

    @Test
    fun betweenLeavesTheStartOut() {
        val days = listOf(Dated("2026-01-01", 1.0), Dated("2026-01-02", 2.0), Dated("2026-01-03", 3.0))
        assertEquals(days.drop(1), days.between("2026-01-01", "2026-01-03"))
    }
}
