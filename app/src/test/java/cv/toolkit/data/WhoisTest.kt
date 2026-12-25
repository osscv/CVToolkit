package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhoisTest {
    private val verisign = """
           Domain Name: EXAMPLE.COM
           Registrar WHOIS Server: whois.registrar.example
           Updated Date: 2024-08-14T07:01:34Z
           Creation Date: 1995-08-14T04:00:00Z
           Registry Expiry Date: 2028-08-13T04:00:00Z
           Registrar: Example Registrar, Inc.
           Domain Status: clientDeleteProhibited https://icann.org/epp#clientDeleteProhibited
           Domain Status: clientTransferProhibited https://icann.org/epp#clientTransferProhibited
           Name Server: A.IANA-SERVERS.NET
           Name Server: B.IANA-SERVERS.NET
        >>> Last update of whois database: 2026-01-01T00:00:00Z <<<
    """.trimIndent()

    @Test
    fun readsGenericRegistries() {
        val record = parseWhois("example.com", verisign)
        assertTrue(record.isFound)
        assertEquals("Example Registrar, Inc.", record.registrar)
        assertEquals(listOf("a.iana-servers.net", "b.iana-servers.net"), record.nameServers)
        assertEquals(listOf("clientDeleteProhibited", "clientTransferProhibited"), record.statuses)
        assertEquals(808_372_800_000, record.created?.time)
        assertEquals("whois.registrar.example", referral(verisign, listOf("registrar whois server")))
    }

    @Test
    fun readsValuesOnTheNextLines() {
        val nominet = """
            Domain name:
                example.co.uk

            Registrar:
                Example Ltd t/a Example [Tag = EXAMPLE]
                URL: https://example.net

            Relevant dates:
                Registered on: 14-Feb-1999
                Expiry date:  14-Feb-2027

            Name servers:
                ns1.example.net  192.0.2.1
                ns2.example.net  2001:db8::2
        """.trimIndent()
        val record = parseWhois("example.co.uk", nominet)
        assertEquals("Example Ltd t/a Example [Tag = EXAMPLE]", record.registrar)
        assertEquals(listOf("ns1.example.net", "ns2.example.net"), record.nameServers)
        assertEquals(918_950_400_000, record.created?.time)
        assertNotNull(record.expires?.time)
    }

    @Test
    fun freeDomainsAreNotShownAsRegistered() {
        assertFalse(parseWhois("nope.com", "No match for domain \"NOPE.COM\".\n>>> Last update <<<").isFound)
        assertFalse(parseWhois("nope.de", "Domain: nope.de\nStatus: free").isFound)
    }

    @Test
    fun hiddenOwnersAreLeftOut() {
        val record = parseWhois("a.org", "Registrar: X\nRegistrant Organization: REDACTED FOR PRIVACY\nRegistrant Country: MY")
        assertNull(record.organization)
        assertEquals("MY", record.country)
    }

    @Test
    fun addressesUseTheSmallestBlock() {
        val arin = """
            # start
            CIDR:           8.0.0.0/9
            OrgName:        Big Carrier
            # end
            # start
            CIDR:           8.8.8.0/24
            NetName:        GOGL
            OrgName:        Google LLC
            RegDate:        2023-12-28
            # end
        """.trimIndent()
        val record = parseWhois("8.8.8.8", arin)
        assertTrue(record.isAddress && record.isFound)
        assertEquals("8.8.8.0/24", record.network)
        assertEquals("Google LLC", record.organization)
    }

    @Test
    fun datesInEveryKnownFormat() {
        val expected = parseWhoisDate("2026-03-12")
        for (text in listOf("2026-03-12T00:00:00Z", "2026-03-12 00:00:00", "2026/03/12", "2026.03.12", "12.03.2026", "12-Mar-2026", "12 Mar 2026", "20260312")) {
            assertEquals(text, expected, parseWhoisDate(text))
        }
        for (text in listOf("before Aug-1996", "2026031200", "2026-13-40", "")) assertNull(text, parseWhoisDate(text))
    }

    @Test
    fun registrableDomainDropsSubdomains() {
        assertEquals("example.com", registrableDomain("www.shop.example.com"))
        assertEquals("example.co.uk", registrableDomain("www.example.co.uk"))
        assertEquals("example.com.my", registrableDomain("example.com.my"))
        assertEquals("example.com", registrableDomain("example.com"))
    }
}
