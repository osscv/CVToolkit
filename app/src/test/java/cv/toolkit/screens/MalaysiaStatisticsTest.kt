package cv.toolkit.screens

import androidx.compose.ui.graphics.Color
import cv.toolkit.data.Dated
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MalaysiaStatisticsTest {
    private fun months(from: Int, to: Int) =
        (from..to).flatMap { year -> (1..12).map { Dated("%04d-%02d-01".format(year, it), year + it / 100.0) } }

    private fun line(points: List<Dated>, label: String = "a") = RangeSeries(label, Color.Black, points)

    // ─── Ranges ───

    @Test
    fun offersOnlyRangesThatHideSomething() {
        val all = listOf(HistoryRange.ONE_YEAR, HistoryRange.FIVE_YEARS, HistoryRange.TEN_YEARS, HistoryRange.ALL)
        assertEquals(listOf(HistoryRange.ONE_YEAR, HistoryRange.ALL), usableRanges(all, listOf(line(months(2024, 2026)))))
        assertTrue(usableRanges(all, listOf(line(emptyList()))).isEmpty())
    }

    @Test
    fun cutsToTheRangeCountedFromTheLatestPoint() {
        val cut = inRange(listOf(line(months(2020, 2026))), HistoryRange.ONE_YEAR).single().points
        assertEquals("2025-12-01", cut.first().date)
        assertEquals("2026-12-01", cut.last().date)
        assertEquals(13, cut.size)
    }

    @Test
    fun dropsPointsTheLongestSeriesHasNoDateFor() {
        val long = line(listOf(Dated("2026-01-01", 1.0), Dated("2026-02-01", 2.0), Dated("2026-04-01", 4.0)))
        val short = line(listOf(Dated("2026-03-01", 3.0), Dated("2026-04-01", 5.0)), "b")
        val cut = inRange(listOf(long, short), HistoryRange.ALL)
        assertEquals(listOf("2026-04-01"), cut[1].points.map { it.date })
    }

    // ─── Fuel ───

    @Test
    fun fuelPricesLeaveOutTheWeeklyChangeRows() {
        fun row(date: String, ron95: Double, kind: String) = FuelWeek(date, ron95, null, null, kind)
        val rows = listOf(row("2026-12-24", 0.0, "change_weekly"), row("2026-12-24", 3.37, "level"), row("2026-12-17", 3.42, "level"))
        assertEquals(listOf(3.42, 3.37), priceSeries(fuelPrices(rows), FuelWeek::ron95).map { it.value })
        assertTrue(priceSeries(fuelPrices(rows), FuelWeek::budi95).isEmpty())
    }

    @Test
    fun writesRinggit() {
        assertEquals("RM 3.70", ringgit(3.7))
        assertEquals("–", ringgit(null))
        assertEquals("-RM 0.05", ringgitChange(-0.05))
        assertEquals("+RM 0.10", ringgitChange(0.1))
        assertEquals("No change", ringgitChange(0.0))
    }

    // ─── Prices ───

    @Test
    fun joinsIndexAndInflationByMonth() {
        val joined = cpiMonths(
            index = listOf(CpiIndexRow("2026-11-01", "overall", 137.6), CpiIndexRow("2026-10-01", "overall", 137.7), CpiIndexRow("2026-11-01", "01", 150.0)),
            inflation = listOf(InflationRow("2026-11-01", "overall", 1.9, -0.1)),
            division = "overall",
        )
        assertEquals(CpiMonth("2026-10-01", null, null, 137.7), joined[0])
        assertEquals(CpiMonth("2026-11-01", 1.9, -0.1, 137.6), joined[1])
    }

    // ─── Exchange rates ───

    @Test
    fun monthlyAveragesUseTheUnitOfTheDailyRates() {
        val rows = listOf<Map<String, Any?>>(
            mapOf("date" to "2026-11-01", "thb" to 0.121, "idr" to 0.0002, "xdr" to 5.5188),
            mapOf("date" to "2026-10-01", "thb" to 0.1214, "idr" to 0.0003, "xdr" to null),
        )
        val baht = monthlyAverages(rows, "THB", 100)
        assertEquals("2026-10-01", baht.first().date)
        assertEquals(12.1, baht.last().value, 1e-9)
        assertEquals(1, monthlyAverages(rows, "SDR", 1).size)
        assertTrue("four decimals say nothing about the rupiah", monthlyAverages(rows, "IDR", 100).isEmpty())
    }

    @Test
    fun scalesSmallPricesUp() {
        assertEquals(1, readableScale(4.1565))
        assertEquals(100, readableScale(0.6223))
        assertEquals(100, readableScale(0.0226))
        assertEquals(1, readableScale(0.0))
        assertEquals("4.1565", exchangeRateText(4.1565))
        assertEquals("12.24", exchangeRateText(12.2421))
    }

    // ─── EPF and interest ───

    @Test
    fun tellsWhenARateWasPaid() {
        val rates = listOf(8.0, 8.5, 8.5, 8.0, 6.0).mapIndexed { i, rate -> Dated("${1982 + i}-01-01", rate) }
        assertEquals("1983 to 1984", yearsWith(rates, 8.5))
        assertEquals("2 times, last in 1985", yearsWith(rates, 8.0))
        assertEquals("1986", yearsWith(rates, 6.0))
    }

    @Test
    fun keepsCommercialRatesOldestFirst() {
        val rates = commercialRates(
            listOf(
                BankRateRow("commercial", "2026-06-01", "sr", 0.65),
                BankRateRow("investment", "2026-06-01", "alr", 6.64),
                BankRateRow("commercial", "2026-05-01", "sr", 0.68),
                BankRateRow("commercial", "2026-04-01", "sr", null),
            ),
        )
        assertEquals(setOf("sr"), rates.keys)
        assertEquals(listOf(0.68, 0.65), rates.getValue("sr").map { it.value })
    }

    @Test
    fun findsTheLastPolicyMove() {
        val decisions = listOf(
            PolicyDecision("2025-05-08", 0.0, 3.0), PolicyDecision("2025-07-09", -0.25, 2.75), PolicyDecision("2026-11-05", 0.0, 2.75),
        )
        assertEquals("2025-07-09", lastMove(decisions)?.date)
    }

    // ─── Transport ───

    @Test
    fun skipsDaysAServiceDidNotReport() {
        val rows = listOf<Map<String, Any?>>(
            mapOf("date" to "2026-11-30", "rail_ets" to 16996.0, "bus_rkn" to 0.0, "rail_lrt_shah_alam" to 36080.0),
            mapOf("date" to "2025-11-30", "rail_ets" to 9000.0, "bus_rkn" to 2020.0, "rail_lrt_shah_alam" to null),
        )
        assertEquals(listOf(Dated("2025-11-30", 2020.0)), dailyTrips(rows, "bus_rkn"))
        assertEquals(listOf(11020.0, 53076.0), dailyTrips(rows, "all").map { it.value })
    }

    @Test
    fun averagesWholeWeeksCountedFromTheEnd() {
        val days = (1..16).map { Dated("2026-11-%02d".format(it), it.toDouble()) }
        assertEquals(listOf(Dated("2026-11-09", 6.0), Dated("2026-11-16", 13.0)), weeklyAverages(days))
    }

    @Test
    fun registrationsMissingFromAMonthAreZero() {
        fun row(date: String, type: String, fuel: String, count: Double) = RegistrationRow(date, fuel, type, count)
        val rows = listOf(
            row("2026-11-01", "bus", "electric", 23.0), row("2026-11-01", "all_types", "all_fuels", 138531.0),
            row("2026-10-01", "all_types", "all_fuels", 151807.0),
            row("2026-09-01", "bus", "electric", 5.0),
        )
        assertEquals(listOf(Dated("2026-10-01", 0.0), Dated("2026-11-01", 23.0)), monthlyRegistrations(rows, "bus", "electric"))
        assertTrue(monthlyRegistrations(rows, "bus", "hybrid").isEmpty())
    }

    // ─── Electricity ───

    @Test
    fun readsTheSectorsTheDatasetReallyHas() {
        val sectors = electricityBySector(
            listOf(ElectricityRow("2026-06-01", "local_domestic", 4032.44), ElectricityRow("2026-05-01", "local_domestic", 4233.0), ElectricityRow("2026-06-01", null, 1.0)),
        )
        assertEquals(setOf("local_domestic"), sectors.keys)
        assertEquals(4.03244, sectors.getValue("local_domestic").last().value, 1e-9)
    }
}
