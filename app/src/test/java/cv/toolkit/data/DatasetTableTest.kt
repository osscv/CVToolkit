package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class DatasetTableTest {
    private fun table(columns: String, vararg rows: String) =
        RawTable(columns.split('|'), rows.map { row -> row.split('|') })

    private val births = table(
        "date|state|sex|births",
        "2023-01-01|Malaysia|both|455,761", "2023-01-01|Johor|both|60,000", "2023-01-01|Johor|male|31,000",
        "2024-01-01|Malaysia|both|414,918", "2024-01-01|Johor|both|55,000", "2024-01-01|Johor|male|28,000",
    )

    // ── Values ──

    @Test
    fun readsNumbersAsPublishersWriteThem() {
        assertEquals(1234.5, parseNumber("1,234.5")!!, 0.0)
        assertEquals(-12.0, parseNumber("(12)")!!, 0.0)
        assertEquals(12.5, parseNumber(" 12.5% ")!!, 0.0)
        assertEquals(500000.0, parseNumber("S$500,000")!!, 0.0)
        assertEquals(0.00012, parseNumber("1.2E-4")!!, 1e-12)
        listOf("", "1,2", "10-14", "2 rooms", "n/a", "NaN", "Infinity", "0x1F").forEach { assertNull(it, parseNumber(it)) }
    }

    // ── Column kinds ──

    @Test
    fun yearsAreDatesOnlyWhereTheColumnSaysSo() {
        val years = listOf("2019", "2020", "2021")
        assertEquals(ColumnKind.DATE, detectKind("year", years))
        assertEquals(ColumnKind.DATE, detectKind("Tahun", years))
        assertEquals(ColumnKind.NUMBER, detectKind("residents", years))
    }

    @Test
    fun identifiersAreNotMeasures() {
        assertEquals(ColumnKind.ID, detectKind("postal_code", listOf("310101", "560202")))
        assertEquals(ColumnKind.ID, detectKind("latitude", listOf("1.35", "1.36")))
        assertEquals(ColumnKind.ID, detectKind("STATISTIC", listOf("CPM01C01", "CPM01C01")))
        assertEquals(ColumnKind.ID, detectKind("Bil.", listOf("1", "2", "3")))
        assertEquals("counts up the rows", ColumnKind.ID, detectKind("Item", (1..20).map { "$it" }))
        assertEquals("leading zeros", ColumnKind.ID, detectKind("msc", listOf("0111", "0112", "0220")))
        assertEquals("a count, not a number plate", ColumnKind.NUMBER, detectKind("No. of births", listOf("520", "310", "480")))
    }

    @Test
    fun missingValuesDoNotHideWhatAColumnHolds() {
        assertEquals(ColumnKind.NUMBER, detectKind("rate", listOf("-", "3.4", "..", "3.1", "n.a.", "")))
        assertEquals(ColumnKind.TEXT, detectKind("remarks", listOf("", "-", "")))
    }

    @Test
    fun repeatedNamesAreCategoriesAndLongTextIsNot() {
        assertEquals(ColumnKind.CATEGORY, detectKind("state", listOf("Johor", "Kedah", "Johor")))
        assertEquals(ColumnKind.TEXT, detectKind("notes", List(3) { "A long remark number $it that nobody would want to pick from a list of filters" }))
    }

    @Test
    fun publisherTypesAreCheckedAgainstTheName() {
        val raw = table("year|block|price", "2020|12|500", "2021|14|520")
        val meta = mapOf(
            "year" to ColumnMeta(kind = ColumnKind.NUMBER),
            "block" to ColumnMeta(kind = ColumnKind.TEXT),
            "price" to ColumnMeta("Resale price", kind = ColumnKind.NUMBER, unit = "S$"),
        )
        val typed = typeColumns(raw, meta)
        assertEquals(listOf(ColumnKind.DATE, ColumnKind.CATEGORY, ColumnKind.NUMBER), typed.columns.map { it.kind })
        assertEquals("Resale price", typed.column("price")?.title)
        assertEquals("S$", typed.column("price")?.unit)
    }

    @Test
    fun columnNamesBecomeReadable() {
        assertEquals("Flat type", columnTitle("flat_type"))
        assertEquals("Statistic label", columnTitle("STATISTIC LABEL"))
        assertEquals("CPI", columnTitle("CPI"))
        assertEquals("Number of Births", columnTitle("Number of Births"))
    }

    // ── One column per year ──

    @Test
    fun yearColumnsBecomeRows() {
        val wide = table("DataSeries|2023|2024 (Jan-Nov)", "Total|10|12", "Males|na|7", "Males|2|3")
        val long = unpivot(wide)
        assertEquals(listOf("DataSeries", PERIOD_COLUMN, VALUE_COLUMN), long.columns)
        assertEquals(
            listOf(
                listOf("Total", "2023", "10"), listOf("Total", "2024 (Jan-Nov)", "12"),
                listOf("Males", "2024 (Jan-Nov)", "7"),
                listOf("Males (2)", "2023", "2"), listOf("Males (2)", "2024 (Jan-Nov)", "3"),
            ),
            long.rows,
        )
        assertSame("a long table stays as it is", births, unpivot(births))
    }

    // ── What to show first ──

    @Test
    fun picksTheMeasureTheDateAndTheOverallRows() {
        val typed = typeColumns(births)
        val choice = defaultChoice(typed)
        assertEquals("births", choice.value)
        assertEquals("date", choice.along)
        assertEquals(mapOf("state" to "Malaysia", "sex" to "both"), choice.filters)
        val series = buildSeries(typed, choice)
        assertEquals(listOf("2023", "2024"), series.map { it.label })
        assertEquals(listOf(455761.0, 414918.0), series.map { it.value })
    }

    @Test
    fun listsOfEventsAreCombinedInsteadOfFiltered() {
        val sales = typeColumns(
            RawTable(
                listOf("month", "town", "resale_price"),
                List(40) { listOf("2024-0${it % 2 + 1}", if (it % 4 < 2) "BEDOK" else "YISHUN", "${400_000 + it * 1000}") },
            ),
        )
        val choice = defaultChoice(sales)
        assertEquals(emptyMap<String, String>(), choice.filters)
        val series = buildSeries(sales, choice)
        assertEquals(listOf("Jan 2024", "Feb 2024"), series.map { it.label })
        assertEquals(20, series[0].rows)
        assertEquals(419_000.0, series[0].value, 0.001)
        assertEquals(8_380_000.0, buildSeries(sales, choice, Combine.TOTAL)[0].value, 0.001)
    }

    @Test
    fun withoutADateItRanksNames() {
        val typed = typeColumns(table("region|dengue_cases", "North|12", "South|40", "East|-", "West|7"))
        val series = buildSeries(typed, defaultChoice(typed))
        assertEquals(listOf("South", "North", "West"), series.map { it.label })
    }

    @Test
    fun totalsAreRecognised() {
        assertEquals("Both sexes", totalValue(listOf("Male", "Female", "Both sexes")))
        assertEquals("All items", totalValue(listOf("Food", "All items")))
        assertNull(totalValue(listOf("Food", "Clothing")))
    }

    // ── Figures ──

    @Test
    fun statisticsSkipWhatIsMissing() {
        val typed = typeColumns(table("year|rate", "2021|3.0", "2022|-", "2023|5.0", "2024|1.0"))
        val series = buildSeries(typed, defaultChoice(typed))
        val stats = seriesStats(series)!!
        assertEquals(3, series.size)
        assertEquals(3.0, stats.average, 1e-9)
        assertEquals("2024", stats.min.label)
        assertEquals("2023", stats.max.label)
        assertNull(seriesStats(emptyList()))
    }

    @Test
    fun comparesNamesAtTheLatestDateWithoutTheTotal() {
        val typed = typeColumns(
            table("year|state|rate", "2023|Overall|3", "2023|Johor|4", "2023|Kedah|2", "2024|Overall|5", "2024|Johor|6", "2024|Kedah|8"),
        )
        val (period, points) = compareAtLatest(typed, ViewChoice("rate", "year", mapOf("state" to "Overall")), "state")!!
        assertEquals("2024", period.label())
        assertEquals(listOf("Kedah" to 8.0, "Johor" to 6.0), points.map { it.label to it.value })
    }

    @Test
    fun codedValuesGetTheirNames() {
        val typed = typeColumns(table("group|value", "p1|4", "p2|6"), names = mapOf("p1" to "Food", "p2" to "Transport"))
        assertEquals(listOf("Transport", "Food"), buildSeries(typed, ViewChoice("value", "group")).map { it.label })
    }

    @Test
    fun thinningKeepsTheLastPoint() {
        val thinned = thin((1..1000).toList(), 100)
        assertEquals(100, thinned.size)
        assertEquals(1000, thinned.last())
        assertEquals(listOf(1, 2), thin(listOf(1, 2), 100))
    }

    // ── Names, totals and order ──

    private fun points(vararg entries: Pair<String, Double>) = entries.map { SeriesPoint(it.first, it.second, 1) }

    @Test
    fun machineNamesBecomeReadable() {
        assertEquals("All fuels", readableValue("all_fuels"))
        assertEquals("Petrol", readableValue("petrol"))
        assertEquals("p0", readableValue("p0"))
        assertEquals("Johor Bahru", readableValue("Johor Bahru"))
        assertEquals("all_types", totalValue(listOf("car", "all_types", "motorcycle")))
    }

    @Test
    fun aTotalIsNotRankedAmongItsParts() {
        val (total, parts) = splitTotal(points("Total" to 10.0, "Bus" to 6.0, "Rail" to 4.0))
        assertEquals("Total", total?.label)
        assertEquals(listOf("Bus", "Rail"), parts.map { it.label })
        assertEquals("Malaysia", splitTotal(points("Malaysia" to 10.0, "Johor" to 6.0, "Kedah" to 4.0)).first?.label)
        // Here Singapore is one country of several.
        assertNull(splitTotal(points("Singapore" to 6.0, "Thailand" to 70.0, "Brunei" to 0.5)).first)
        assertNull(splitTotal(points("Total" to 10.0)).first)
    }

    @Test
    fun monthsAndAgesKeepTheirOwnOrder() {
        fun order(vararg names: String) = inNaturalOrder(names.map { SeriesPoint(it, 1.0, 1) })?.map { it.label }
        assertEquals(listOf("January", "March", "May"), order("May", "January", "March"))
        assertEquals(listOf("Mon", "Wed", "Sun"), order("Sun", "Mon", "Wed"))
        assertEquals(listOf("Under 15", "15-24", "25-54", "85 and over"), order("25-54", "85 and over", "Under 15", "15-24"))
        assertNull(order("Johor", "Kedah", "Perak"))
        assertNull(order("Marina", "Mayfair", "Junction"))
    }
}
