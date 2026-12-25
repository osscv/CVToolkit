package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CdnEdgesTest {
    @Test
    fun cloudflareNamesItsLocationInTheTrace() {
        assertEquals(CdnEdge("KUL", "Kuala Lumpur, Malaysia"), cloudflareEdge("fl=1\nip=192.0.2.1\ncolo=KUL\nloc=MY\n"))
        assertNull(cloudflareEdge("<html>"))
    }

    @Test
    fun codesWithoutAKnownPlaceAreStillShown() {
        assertEquals(CdnEdge("ORD56-P14", "Chicago, USA"), airportEdge("ORD56-P14"))
        assertEquals(CdnEdge("XQZ", null), airportEdge("xqz"))
        assertNull(airportEdge(""))
    }

    @Test
    fun alibabaEdgeIsTheLastCache() {
        assertEquals(CdnEdge("MY8", "Malaysia"), alibabaEdge("ens-cache11.l2us26[10,0,ER], ens-cache4.my8[11,0]"))
        assertNull(alibabaEdge("1.1 varnish"))
    }

    @Test
    fun everyProviderHasRegionsWithTheirOwnHost() {
        for (provider in CloudProvider.entries) assertTrue(provider.name, provider.regions.isNotEmpty())
        assertEquals(cloudRegions.size, cloudRegions.map { it.host }.distinct().size)
        assertTrue(cloudRegions.all { '/' !in it.host && it.flag.length == 2 })
    }
}
