package cv.toolkit.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanTest {
    @Test
    fun findsMakers() {
        assertEquals("TP-Link", macVendor("50:3e:aa:12:34:56"))
        assertEquals("VMware", macVendor("00-50-56-00-00-01"))
        assertNull(macVendor("FF:FF:FF:FF:FF:FF"))
        assertNull(macVendor(""))
    }

    @Test
    fun guessesDevicesFromNamesFirst() {
        assertEquals(DeviceType.SMART_TV, guessDeviceType("android-tv", null, emptySet()))
        assertEquals(DeviceType.PHONE, guessDeviceType("Annas-iPhone", "Apple", emptySet()))
        assertEquals(DeviceType.PRINTER, guessDeviceType(null, "HP", setOf(80, 9100)))
        assertEquals(DeviceType.NAS, guessDeviceType(null, "Synology", emptySet()))
        assertEquals(DeviceType.DEVICE, guessDeviceType("host-12", null, emptySet()))
    }

    @Test
    fun readsWebBanners() {
        val router = parseHttpBanner("HTTP/1.1 401 Unauthorized\nWWW-Authenticate: Basic realm=\"TP-LINK Archer C7\"")
        assertEquals(DeviceDetails(vendor = "TP-Link", model = "ARCHER C7"), router)
        assertEquals(DeviceDetails(name = "Living room"), parseHttpBanner("HTTP/1.1 401\nWWW-Authenticate: Basic realm=\"Living room\""))
        assertNull(parseHttpBanner("HTTP/1.1 200 OK\nServer: nginx"))
    }

    @Test
    fun readsUbiquitiAnswers() {
        fun field(type: Int, text: String) = byteArrayOf(type.toByte(), 0, text.length.toByte()) + text.toByteArray()
        val reply = byteArrayOf(1, 0, 0, 0) + field(0x0B, "Attic") + field(0x0C, "U6-Lite") + field(0x03, "6.5.28")
        assertEquals(
            DeviceDetails("Attic", "Ubiquiti", "U6-Lite (Wi-Fi 6 access point)", "6.5.28", DeviceType.ACCESS_POINT),
            parseUbiquitiReply(reply),
        )
        assertNull(parseUbiquitiReply(byteArrayOf(1, 0, 0, 0)))
        // A length that runs past the end of the packet.
        assertNull(parseUbiquitiReply(byteArrayOf(1, 0, 0, 0, 0x0B, 0, 50, 65)))
    }

    @Test
    fun searchesDevices() {
        val device = LanDevice("192.168.1.20", name = "Kitchen", vendor = "Sonos", type = DeviceType.MEDIA_PLAYER)
        assertTrue(device.matches("sonos"))
        assertTrue(device.matches("1.20"))
        assertEquals(false, device.matches("printer"))
        assertEquals("Sonos media player", device.copy(name = null).title)
        assertEquals("Unknown device", LanDevice("192.168.1.21").title)
    }

    @Test
    fun knowsWifiChannels() {
        assertEquals(1, wifiChannel(2412))
        assertEquals(13, wifiChannel(2472))
        assertEquals(14, wifiChannel(2484))
        assertEquals(36, wifiChannel(5180))
        assertEquals(165, wifiChannel(5825))
        assertEquals(1, wifiChannel(5955))
        assertEquals(WifiBand.GHZ_6, wifiBand(5955))
        assertEquals(0, wifiChannel(900))
    }

    @Test
    fun knowsWifiSecurity() {
        assertEquals("WPA2", wifiSecurity("[WPA2-PSK-CCMP][ESS]"))
        assertEquals("WPA2 and WPA3", wifiSecurity("[RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals("WPA3", wifiSecurity("[RSN-SAE-CCMP][ESS]"))
        assertEquals("WPA, outdated", wifiSecurity("[WPA-PSK-TKIP][ESS]"))
        assertEquals("WPA Enterprise", wifiSecurity("[WPA2-EAP-CCMP][ESS]"))
        assertEquals("Open", wifiSecurity("[ESS]"))
    }

    @Test
    fun findsTheQuietestChannel() {
        fun network(frequency: Int, level: Int) = WifiNetwork("n", "$frequency$level", level, frequency, "")
        val networks = listOf(network(2412, -40), network(2437, -85), network(2442, -80), network(2462, -50))
        assertEquals(6, quietestChannel(networks, WifiBand.GHZ_2))
        assertEquals(listOf(1 to 1, 6 to 1, 7 to 1, 11 to 1), channelUse(networks, WifiBand.GHZ_2))
        assertNull(quietestChannel(networks, WifiBand.GHZ_6))
    }

    @Test
    fun measuresSpeedInMegabits() {
        assertEquals(80.0, megabits(10_000_000, 1_000), 1e-9)
        assertEquals(0.0, megabits(10, 0), 0.0)
        assertEquals(100, speedScale(84.0))
        assertEquals(10, speedScale(0.0))
        assertEquals("84.2", speedFigure(84.2))
        assertEquals("1,234", speedFigure(1234.4))
    }
}
