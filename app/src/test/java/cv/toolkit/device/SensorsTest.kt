package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorsTest {
    @Test
    fun aPhoneOnATableIsStillWhateverItsPosition() {
        assertEquals("Still", sensorWord(SensorKind.ACCELEROMETER, listOf(0f, 0f, 9.8f), 0f))
        assertEquals("Still", sensorWord(SensorKind.ACCELEROMETER, listOf(6.9f, 6.9f, 0f), 0f))
        assertEquals("Moving", sensorWord(SensorKind.ACCELEROMETER, listOf(0f, 5f, 12f), 0f))
    }

    @Test
    fun positionFollowsGravity() {
        assertEquals("Lying face up", positionWord(listOf(0.1f, 0.2f, 9.8f)))
        assertEquals("Lying face down", positionWord(listOf(0.1f, 0.2f, -9.8f)))
        assertEquals("Upright", positionWord(listOf(0f, 9.8f, 1f)))
        assertEquals("On its side", positionWord(listOf(-9.8f, 0f, 1f)))
        assertNull(positionWord(listOf(1f)))
    }

    @Test
    fun proximityWorksForSensorsWithTwoValues() {
        assertTrue(isNear(0f, 5f))
        assertFalse(isNear(5f, 5f))
        assertFalse(isNear(8f, 8f))
        assertTrue(isNear(0f, 1f))
        assertFalse(isNear(1f, 1f))
    }
}
