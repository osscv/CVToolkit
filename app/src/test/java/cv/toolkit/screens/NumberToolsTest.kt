package cv.toolkit.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Calculator, unit, number base, ratio, currency and IP address tools. */
class NumberToolsTest {
    // ─── Reading and writing numbers ────────────────────────────────────────

    @Test
    fun readsBothDecimalMarks() {
        assertEquals(1.5, parseDecimal("1.5")!!, 0.0)
        assertEquals(1.5, parseDecimal("1,5")!!, 0.0)
        assertEquals(1234.5, parseDecimal("1,234.5")!!, 0.0)
        assertEquals(1234.5, parseDecimal("1.234,5")!!, 0.0)
        assertEquals(1234.5, parseDecimal("1 234,5")!!, 0.0)
        assertEquals(1234567.0, parseDecimal("1,234,567")!!, 0.0)
        assertEquals(-0.5, parseDecimal("\u2212.5")!!, 0.0)
        assertNull(parseDecimal(""))
        assertNull(parseDecimal("-"))
        assertNull(parseDecimal("12 apples"))
    }

    @Test
    fun writesNumbersWithoutNoise() {
        assertEquals("0.3", formatDecimal(0.1 + 0.2))
        assertEquals("1,234,567.891", formatDecimal(1234567.891))
        assertEquals("1234.5", formatDecimal(1234.5, grouping = false))
        assertEquals("1,099,511,627,776", formatDecimal(1099511627776.0))
        assertEquals("1e21", formatDecimal(1e21))
        assertEquals("0", formatDecimal(-0.0))
    }

    // ─── Calculator ─────────────────────────────────────────────────────────

    private fun result(expression: String, degrees: Boolean = true) = evaluate(expression, degrees)

    @Test
    fun followsTheOrderOfOperations() {
        assertEquals(14.0, result("2+3×4"), 0.0)
        assertEquals(512.0, result("2^3^2"), 0.0)
        assertEquals(-4.0, result("-2^2"), 0.0)
        assertEquals(4.0, result("(-2)^2"), 0.0)
        assertEquals(9.0, result("6÷2(1+2)"), 0.0)
        assertEquals(120.0, result("5!"), 0.0)
        assertEquals(2 * Math.PI, result("2π"), 1e-12)
        assertEquals(1500.0, result("1.5E3"), 0.0)
    }

    @Test
    fun percentAddsAShareOfTheNumberBefore() {
        assertEquals(110.0, result("100+10%"), 1e-9)
        assertEquals(20.0, result("200×10%"), 1e-9)
        assertEquals(0.5, result("50%"), 0.0)
    }

    @Test
    fun usesDegreesOrRadians() {
        assertEquals(0.5, result("sin(30)"), 0.0)
        assertEquals(0.5, result("cos(60)"), 0.0)
        assertEquals(1.0, result("tan(45)"), 1e-12)
        assertEquals(0.0, result("sin(π)", degrees = false), 0.0)
        assertEquals(1.0, result("sin(π÷2)", degrees = false), 1e-12)
    }

    @Test
    fun refusesWhatHasNoResult() {
        for (expression in listOf("1÷0", "171!", "2.5!", "√(-4)", "ln(0)", "tan(90)", "1.2.3")) {
            assertThrows(expression, CalcException::class.java) { result(expression) }
        }
        assertTrue(assertThrows(CalcException::class.java) { result("2+") }.unfinished)
    }

    @Test
    fun keysKeepTheExpressionSensible() {
        assertEquals("5×", appendKey("5+", "×"))
        assertEquals("5×-", appendKey("5×", "-"))
        assertEquals("5+", appendKey("5×-", "+"))
        assertEquals("1.5", appendKey("1.5", "."))
        assertEquals("0.", appendKey("", "."))
        assertEquals("5", appendKey("5", ")"))
        assertEquals("(5)", appendKey("(5", ")"))
        assertEquals("2+", dropLastKey("2+sin("))
    }

    @Test
    fun signTurnsOnlyTheLastNumber() {
        assertEquals("-5", toggleSign("5"))
        assertEquals("5", toggleSign("-5"))
        assertEquals("3+(-5)", toggleSign("3+5"))
        assertEquals("3+5", toggleSign("3+(-5)"))
    }

    @Test
    fun resultsCanBeTypedBackIn() {
        assertEquals("0.3", asInput(0.1 + 0.2))
        assertEquals("(-2)", asInput(-2.0))
        assertEquals(1e20, result(asInput(1e20)), 0.0)
        assertEquals(1e-9, result(asInput(1e-9)), 0.0)
    }

    // ─── Units ──────────────────────────────────────────────────────────────

    private fun convert(value: Double, from: String, to: String, measure: Measure): Double? =
        convertUnit(value, measure.units.first { it.symbol == from }, measure.units.first { it.symbol == to }, measure)

    @Test
    fun convertsTemperaturesWithTheirOffsets() {
        assertEquals(212.0, convert(100.0, "°C", "°F", Measure.TEMPERATURE)!!, 0.0)
        assertEquals(0.0, convert(32.0, "°F", "°C", Measure.TEMPERATURE)!!, 0.0)
        assertEquals(-40.0, convert(-40.0, "°F", "°C", Measure.TEMPERATURE)!!, 0.0)
        assertEquals(-273.15, convert(0.0, "K", "°C", Measure.TEMPERATURE)!!, 1e-9)
        assertNull(convert(-300.0, "°C", "K", Measure.TEMPERATURE))
        assertNull(convert(-300.0, "°C", "°C", Measure.TEMPERATURE))
    }

    @Test
    fun convertsByFactor() {
        assertEquals(1.609344, convert(1.0, "mi", "km", Measure.LENGTH)!!, 1e-12)
        assertEquals(1024.0, convert(1.0, "TB", "GB", Measure.DATA)!!, 0.0)
        assertEquals(8.0, convert(1.0, "B", "bit", Measure.DATA)!!, 0.0)
        assertEquals(16.0, convert(1.0, "lb", "oz", Measure.WEIGHT)!!, 1e-9)
        assertEquals(128.0, convert(1.0, "gal", "fl oz", Measure.VOLUME)!!, 1e-9)
    }

    // ─── Number bases ───────────────────────────────────────────────────────

    @Test
    fun readsNumbersInAnyBase() {
        assertEquals("255", parseInBase("0xFF", 16).toString())
        assertEquals("-255", parseInBase("-ff", 16).toString())
        assertEquals("10", parseInBase("1010", 2).toString())
        assertEquals("340282366920938463463374607431768211455", parseInBase("f".repeat(32), 16).toString())
        assertNull(parseInBase("12", 2))
        assertNull(parseInBase("", 10))
    }

    @Test
    fun groupsDigitsFromTheRight() {
        assertEquals("1,234,567", groupDigits("1234567", 3, ","))
        assertEquals("1111 1111", groupDigits("11111111", 4, " "))
        assertEquals("12", groupDigits("12", 3, ","))
    }

    // ─── Ratio, currency, random numbers ────────────────────────────────────

    @Test
    fun simplifiesRatios() {
        assertEquals(Ratio(16, 9), simplifyRatio(1920.0, 1080.0))
        assertEquals(Ratio(47, 20), simplifyRatio(2.35, 1.0))
        assertNull(simplifyRatio(0.0, 10.0))
        assertEquals("1080", sideText(1080.0))
        assertEquals("33.33", sideText(100 / 3.0))
    }

    @Test
    fun currenciesGoThroughTheDollar() {
        val perDollar = mapOf("USD" to 1.0, "EUR" to 0.5, "MYR" to 4.0)
        assertEquals(8.0, crossRate(perDollar, "EUR", "MYR")!!, 1e-12)
        assertEquals(0.25, crossRate(perDollar, "MYR", "USD")!!, 1e-12)
        assertNull(crossRate(perDollar, "EUR", "XXX"))
        assertEquals("1,234.50", moneyText(1234.5))
        assertEquals("0.001234", moneyText(0.0012341))
    }

    @Test
    fun randomNumbersStayInsideTheLimits() {
        fun values(low: Double, high: Double, count: Int, decimals: Boolean = false, different: Boolean = false) =
            (randomNumbers(low, high, count, decimals, different, Random(1)) as? RandomNumbers.Made)?.values

        assertEquals(listOf("7", "7", "7"), values(7.0, 7.0, 3))
        assertEquals(setOf("1", "2", "3", "4", "5"), values(1.0, 5.0, 5, different = true)!!.toSet())
        assertNull(values(1.0, 5.0, 6, different = true))
        assertNull(values(5.0, 1.0, 1))
        assertNull(values(0.2, 0.8, 1))
        assertTrue(values(0.1, 0.2, 200, decimals = true)!!.all { it.toDouble() in 0.1..0.2 })
    }

    // ─── IP addresses ───────────────────────────────────────────────────────

    @Test
    fun convertsAddressesBetweenFormats() {
        val address = parseIpv4("192.168.1.1", Ipv4Format.DECIMAL)!!
        assertEquals(3232235777L, address)
        for (format in Ipv4Format.entries) assertEquals(address, parseIpv4(formatIpv4(address, format), format))
        assertEquals(address, parseIpv4("C0A80101", Ipv4Format.HEX))
        assertNull(parseIpv4("256.1.1.1", Ipv4Format.DECIMAL))
        assertNull(parseIpv4("1.2.3", Ipv4Format.DECIMAL))
        assertNull(parseIpv4("4294967296", Ipv4Format.INTEGER))
    }

    @Test
    fun knowsSpecialAddresses() {
        fun kind(address: String) = ipv4Kind(parseIpv4(address, Ipv4Format.DECIMAL)!!).name
        assertEquals("Private (RFC 1918)", kind("172.31.0.1"))
        assertEquals("Public", kind("172.32.0.1"))
        assertEquals("Loopback", kind("127.0.0.1"))
        assertEquals("Carrier-grade NAT (RFC 6598)", kind("100.64.0.1"))
        assertEquals("Limited broadcast", kind("255.255.255.255"))
        assertEquals("Public", kind("8.8.8.8"))
    }
}
