package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class BatteryAndDisplayTest {
    @Test
    fun percentNeedsALevelAndAScale() {
        assertEquals(50, batteryPercent(100, 200))
        assertNull(batteryPercent(-1, 100))
        assertNull(batteryPercent(50, 0))
        assertNull(batteryPercent(null, null))
    }

    @Test
    fun currentIsMilliampsWhateverThePhoneReports() {
        assertEquals(450, toMilliamps(-450_000, isBusy = true))
        assertEquals(450, toMilliamps(450, isBusy = true))
        assertEquals(3, toMilliamps(3_200, isBusy = false))
        assertNull(toMilliamps(Int.MIN_VALUE, isBusy = true))
        assertNull(toMilliamps(0, isBusy = true))
        assertEquals(0, toMilliamps(0, isBusy = false))
    }

    @Test
    fun chargeAndVoltageUnits() {
        assertEquals(3_100, toMilliampHours(3_100_000))
        assertEquals(3_100, toMilliampHours(3_100))
        assertNull(toMilliampHours(Int.MIN_VALUE))
        assertEquals(4_000, toMillivolts(4))
        assertEquals(4_123, toMillivolts(4_123))
        assertNull(toMillivolts(0))
    }

    @Test
    fun fullChargeIsOnlyEstimatedFromEnoughCharge() {
        val reading = BatteryReading(
            50, BatteryState.DISCHARGING, "Good", true, "Battery", 30.0, 4_000, 500, null, "Li-ion", 2_000, null, null, null, null, null,
        )
        assertEquals(4_000, reading.fullChargeMah)
        assertEquals(2.0, reading.watts!!, 0.001)
        assertNull(reading.copy(percent = 5).fullChargeMah)
    }

    @Test
    fun aspectRatiosReadLikeOnTheBox() = withLocale(Locale.US) {
        assertEquals("20:9", aspectRatio(2400, 1080))
        assertEquals("19.5:9", aspectRatio(2340, 1080))
        assertEquals("16:9", aspectRatio(1920, 1080))
        assertEquals("16:10", aspectRatio(2560, 1600))
        assertEquals("4:3", aspectRatio(2048, 1536))
        assertEquals("–", aspectRatio(0, 0))
    }

    @Test
    fun durations() {
        assertEquals("5 min", durationText(5 * 60_000L))
        assertEquals("2 h 5 min", durationText(125 * 60_000L))
        assertEquals("1 day 1 h", durationText(25 * 3_600_000L))
    }

    @Test
    fun refreshRatesKeepTheirDecimals() = withLocale(Locale.US) {
        assertEquals("59.94\u00A0Hz", refreshRateText(59.94f))
        assertEquals("60\u00A0Hz", refreshRateText(60.000004f))
    }
}

internal fun withLocale(locale: Locale, block: () -> Unit) {
    val before = Locale.getDefault()
    Locale.setDefault(locale)
    try {
        block()
    } finally {
        Locale.setDefault(before)
    }
}
