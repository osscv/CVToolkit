package cv.toolkit.device

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceFactsTest {
    @Test
    fun makerIsNamedOnce() {
        assertEquals("Google Pixel 9", deviceName("Google", "Pixel 9"))
        assertEquals("Xiaomi 14", deviceName("Xiaomi", "xiaomi 14"))
        assertEquals("Samsung SM-S921B", deviceName("samsung", "SM-S921B"))
    }

    @Test
    fun cpuInfoKeepsTheFilledLines() {
        val info = cpuInfo("processor\t: 0\nBogoMIPS\t: 38.40\n\nHardware\t: Qualcomm: SM8550\nSerial\t:\n")
        assertEquals("Qualcomm: SM8550", info["Hardware"])
        assertEquals(null, info["Serial"])
    }

    @Test
    fun vulkanVersionIsUnpacked() {
        assertEquals("1.3.0", vulkanVersion((1 shl 22) or (3 shl 12)))
        assertEquals("1.1.128", vulkanVersion((1 shl 22) or (1 shl 12) or 128))
    }

    @Test
    fun spaceNeverDividesByZero() {
        assertEquals(0, Space(0, 0).usedPercent)
        assertEquals(75, Space(400, 100).usedPercent)
        assertEquals(0L, Space(100, 200).used)
    }
}
