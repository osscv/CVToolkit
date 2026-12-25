package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationTest {
    @Test
    fun degreesMinutesAndSeconds() {
        assertEquals("3° 08′ 20.4″ N", degreesText(3.139003, isLatitude = true))
        assertEquals("101° 41′ 12.7″ E", degreesText(101.686855, isLatitude = false))
        assertEquals("33° 52′ 00.0″ S", degreesText(-33.8666666, isLatitude = true))
        assertEquals("4° 00′ 00.0″ W", degreesText(-3.99999999, isLatitude = false))
    }

    @Test
    fun coordinatesAlwaysUseAPoint() {
        assertEquals("3.139003, 101.686855", coordinatesText(3.139003, 101.686855))
    }

    @Test
    fun aRoughPositionDoesNotReplaceAnExactOne() {
        val second = 1_000_000_000L
        assertFalse(isBetterFix(5f, 0, 800f, 2 * second))
        assertTrue(isBetterFix(800f, 0, 5f, 2 * second))
        assertTrue(isBetterFix(5f, 0, 800f, 30 * second))
    }
}
