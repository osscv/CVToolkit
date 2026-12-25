package cv.toolkit.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressTest {
    private fun subnet(address: String, prefix: Int) = Subnet(ipv4ToLong(address)!!, prefix)

    @Test
    fun findsTheHostInPastedText() {
        assertEquals("example.com", hostOf("https://me@example.com:8443/path?q=1"))
        assertEquals("example.com", hostOf(" example.com:80 "))
        assertEquals("1.1.1.1", hostOf("1.1.1.1/24"))
        assertEquals("2606:4700::1111", hostOf("[2606:4700::1111]:443"))
        assertEquals("fe80::1%wlan0", hostOf("fe80::1%wlan0"))
        assertEquals("", hostOf("  "))
    }

    @Test
    fun readsAddressesWithoutLookingThemUp() {
        assertEquals(3232235786L, ipv4ToLong("192.168.1.10"))
        assertEquals("192.168.1.10", longToIpv4(3232235786L))
        listOf("256.1.1.1", "1.1.1", "1.1.1.1.1", "a.b.c.d", "1..1.1", "").forEach { assertNull(it, ipv4ToLong(it)) }
        assertEquals(16, parseIpAddress("2001:db8::1")?.size)
        assertEquals(16, parseIpAddress("::")?.size)
        assertEquals(16, parseIpAddress("::ffff:192.168.1.1")?.size)
        listOf("example.com", "2001:db8::1::2", "1:2:3:4:5:6:7", "1:2:3:4:5:6:7:8:9", "::12345", "dead:beef")
            .forEach { assertNull(it, parseIpAddress(it)) }
    }

    @Test
    fun buildsReverseNames() {
        assertEquals("4.3.2.1.in-addr.arpa", reverseDnsName("1.2.3.4"))
        assertEquals(
            "1.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.0.8.b.d.0.1.0.0.2.ip6.arpa",
            reverseDnsName("2001:db8::1"),
        )
        assertNull(reverseDnsName("example.com"))
    }

    @Test
    fun knowsWhatAddressesAreFor() {
        assertEquals("Public", addressScope("8.8.8.8"))
        assertEquals("Private (10.0.0.0/8)", addressScope("10.1.2.3"))
        assertEquals("Shared by carriers (100.64.0.0/10)", addressScope("100.100.1.1"))
        assertEquals("Loopback", addressScope("::1"))
        assertEquals("Link-local", addressScope("fe80::1"))
        assertEquals("Private (fc00::/7)", addressScope("fd12::1"))
        assertEquals("Multicast", addressScope("ff02::1"))
        assertEquals("Documentation", addressScope("2001:db8::1"))
        assertEquals("Public", addressScope("2606:4700::1111"))
        assertNull(addressScope("example.com"))
    }

    @Test
    fun calculatesSubnets() {
        with(subnet("192.168.1.130", 26)) {
            assertEquals("192.168.1.128/26", cidr)
            assertEquals("192.168.1.191", longToIpv4(broadcast))
            assertEquals("192.168.1.129", longToIpv4(firstHost))
            assertEquals("192.168.1.190", longToIpv4(lastHost))
            assertEquals("255.255.255.192", longToIpv4(mask))
            assertEquals("0.0.0.63", longToIpv4(wildcard))
            assertEquals(62L, usableHosts)
            assertEquals("C", addressClass)
            assertTrue(ipv4ToLong("192.168.1.150")!! in this)
            assertFalse(ipv4ToLong("192.168.1.1")!! in this)
        }
    }

    @Test
    fun handlesTheSmallestAndLargestSubnets() {
        with(subnet("10.0.0.1", 0)) {
            assertEquals("0.0.0.0/0", cidr)
            assertEquals("0.0.0.0", longToIpv4(mask))
            assertEquals("255.255.255.255", longToIpv4(broadcast))
            assertEquals(4294967296L, totalAddresses)
        }
        with(subnet("10.0.0.1", 31)) {
            assertEquals(2L, usableHosts)
            assertEquals("10.0.0.0", longToIpv4(firstHost))
            assertEquals("10.0.0.1", longToIpv4(lastHost))
        }
        with(subnet("10.0.0.1", 32)) {
            assertEquals(1L, usableHosts)
            assertEquals(firstHost, lastHost)
        }
    }

    @Test
    fun convertsMasks() {
        assertEquals(24, maskToPrefix("255.255.255.0"))
        assertEquals(0, maskToPrefix("0.0.0.0"))
        assertNull(maskToPrefix("255.0.255.0"))
        assertNull(maskToPrefix("24"))
        assertEquals("11000000.10101000.00000001.00000000", ipv4ToBinary(ipv4ToLong("192.168.1.0")!!))
    }

    @Test
    fun scansTheOwnSubnetFirst() {
        assertEquals(254, scanAddresses(ipv4ToLong("192.168.1.7")!!, 24).size)
        val wide = scanAddresses(ipv4ToLong("10.0.5.7")!!, 16)
        assertEquals(65_534, wide.size)
        assertEquals("10.0.5.0", longToIpv4(wide.first()))
        assertEquals(65_534, scanAddresses(ipv4ToLong("10.0.5.7")!!, 8).size)
        assertEquals(16, widerPrefix(ipv4ToLong("10.0.5.7")!!, 24))
        assertNull(widerPrefix(ipv4ToLong("192.168.1.7")!!, 24))
        assertNull(widerPrefix(ipv4ToLong("10.0.5.7")!!, 16))
    }

    @Test
    fun readsPortLists() {
        assertEquals(listOf(22, 80, 8000, 8001, 8002), parsePorts("80, 22,8000-8002"))
        assertEquals(listOf(443), parsePorts("443,443"))
        listOf("", "0", "65536", "90-80", "1-2-3", "http").forEach { assertNull(it, parsePorts(it)) }
    }

    @Test
    fun readsAddressRanges() {
        assertEquals(50, ipv4Range("192.168.1.1", "50")!!.count())
        assertEquals(3, ipv4Range("192.168.1.255", "192.168.2.1")!!.count())
        assertNull(ipv4Range("192.168.1.9", "192.168.1.1"))
        assertNull(ipv4Range("router", "192.168.1.1"))
    }
}
