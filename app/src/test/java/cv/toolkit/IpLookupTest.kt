package cv.toolkit

import com.google.gson.JsonParser
import cv.toolkit.data.IpInfo
import cv.toolkit.data.OpenData
import cv.toolkit.network.IpLookupException
import cv.toolkit.network.isIpAddress
import cv.toolkit.network.parseShortAnswer
import cv.toolkit.screens.countryRows
import cv.toolkit.screens.formatOffset
import cv.toolkit.screens.localTime
import cv.toolkit.screens.networkRows
import cv.toolkit.screens.placeName
import cv.toolkit.screens.securitySignals
import cv.toolkit.ui.components.tilePosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IpLookupTest {
    @Test
    fun recognisesAddresses() {
        listOf("8.8.8.8", "255.255.255.255", "2001:4860:4860::8888", "::1", "::ffff:1.2.3.4").forEach { assertTrue(it, isIpAddress(it)) }
        listOf("google.com", "256.1.1.1", "1.2.3", "1.2.3.4.5", "", "host:80", "a.b.c.d").forEach { assertFalse(it, isIpAddress(it)) }
    }

    @Test
    fun readsFullAnswer() {
        val info = OpenData.gson.fromJson(
            """{"ip":"8.8.8.8","type":"IPv4","hostname":null,"company":{"name":"Google LLC","type":"isp","logo":"https://x/y"},
            "connection":{"asn":4294967295,"organization":"Google LLC","route":"8.8.8.0/24","type":"hosting"},
            "location":{"country":{"area":9629091.5,"code":"US","name":"United States","population":341784857},"region":{"code":"US-CA","name":"California"},"city":"Mountain View"},
            "security":{"is_vpn":false,"is_cloud_provider":true,"is_tor":null},"unknown_field":1}""",
            IpInfo::class.java,
        )
        assertEquals("Mountain View, California, United States", placeName(info))
        assertTrue(networkRows(info).contains("AS number" to "AS4294967295"))
        assertTrue(countryRows(info).contains("Population" to "341,784,857"))
        val signals = securitySignals(info).associate { it.label to it.detected }
        assertEquals(false, signals["VPN"])
        assertEquals(true, signals["Cloud or hosting"])
        assertNull("null means not checked", signals["Tor"])
        assertNull(signals["Proxy"])
    }

    @Test
    fun readsShortAnswer() {
        val json = JsonParser.parseString(
            """{"ip":"8.8.8.8","city":"Mountain View","region":"California","country":"United States","country_code":"US",
            "latitude":37.4,"longitude":-122.07,"timezone":"America/Los_Angeles","asn":"AS15169","org":"Google LLC",
            "security":{"vpn":false,"proxy":false,"tor":false,"hosting":true}}""",
        ).asJsonObject
        val info = parseShortAnswer(json, "8.8.8.8")
        assertEquals("IPv4", info.type)
        assertEquals(15169L, info.connection?.asn)
        assertEquals(37.4, info.location?.latitude!!, 0.0)
        assertEquals(true, info.security?.isCloudProvider)
        assertNull(info.security?.isThreat)
    }

    @Test
    fun explainsPrivateAddresses() {
        val json = JsonParser.parseString("""{"ip":"192.168.1.1","bogon":true,"note":"x"}""").asJsonObject
        val error = assertThrows(IpLookupException::class.java) { parseShortAnswer(json, "192.168.1.1") }
        assertTrue(error.message!!.contains("private"))
    }

    @Test
    fun formatsTimeAtTheAddress() {
        assertEquals("UTC−08:00", formatOffset(-28800))
        assertEquals("UTC+05:30", formatOffset(19800))
        assertEquals("Thu, 1 Jan 1970, 05:30:00", localTime(0, 19800))
    }

    @Test
    fun placesMapTiles() {
        val (x, y) = tilePosition(0.0, 0.0, 1)
        assertEquals(1.0, x, 1e-9)
        assertEquals(1.0, y, 1e-9)
        // Kuala Lumpur, checked against the OpenStreetMap tile numbering.
        val (kx, ky) = tilePosition(3.139, 101.6869, 9)
        assertEquals(400, kx.toInt())
        assertEquals(251, ky.toInt())
    }
}
