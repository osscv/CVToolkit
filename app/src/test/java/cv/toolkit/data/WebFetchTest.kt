package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebFetchTest {
    @Test
    fun addressesGetASensibleScheme() {
        assertEquals("https://example.com/", parseWebUrl(" example.com ").toString())
        assertEquals("https://example.com:8443/a?b=c", parseWebUrl("example.com:8443/a?b=c").toString())
        assertEquals("http://192.168.1.1/", parseWebUrl("192.168.1.1").toString())
        assertEquals("http://localhost:8080/", parseWebUrl("localhost:8080").toString())
        assertEquals("http://example.com/", parseWebUrl("http://example.com").toString())
    }

    @Test
    fun thingsThatAreNotAddressesAreRefused() {
        for (text in listOf("", "hello", "two words.com", "ftp://example.com", "https://", "javascript:alert(1)")) assertNull(text, parseWebUrl(text))
    }

    @Test
    fun hostAndPortComeOutOfAnyForm() {
        assertEquals("example.com" to null, parseHostPort("example.com"))
        assertEquals("example.com" to 8443, parseHostPort("Example.com:8443"))
        assertEquals("example.com" to null, parseHostPort("https://user@example.com/path?x=1:2"))
        assertEquals("2001:db8::1" to 443, parseHostPort("[2001:db8::1]:443"))
        assertEquals("2001:db8::1" to null, parseHostPort("2001:db8::1"))
        assertEquals("xn--bcher-kva.example" to null, parseHostPort("bücher.example"))
        for (text in listOf("", "exa mple.com", "example.com:99999", "a..b", "https:///x")) assertNull(text, parseHostPort(text))
    }

    @Test
    fun bodyTextUsesItsCharset() {
        assertEquals("é", WebBody(byteArrayOf(0xE9.toByte()), false, "text/html; charset=iso-8859-1").text)
        assertEquals("é", WebBody("é".toByteArray(), false, null).text)
        assertNull(WebBody(byteArrayOf(-119, 80, 78, 71, 0, 1), false, "image/png").text)
    }

    @Test
    fun missingReasonPhrasesAreFilledIn() {
        assertEquals("404 Not Found", statusText(404))
        assertEquals("404 Gone fishing", statusText(404, "Gone fishing"))
        assertEquals("299", statusText(299))
    }

    @Test
    fun distinguishedNamesKeepEscapedCommas() {
        val name = "CN=example.com,O=Example\\, Inc.,C=US"
        assertEquals("example.com", nameIn(name, "CN"))
        assertEquals("Example, Inc.", nameIn(name, "O"))
        assertNull(nameIn(name, "OU"))
    }
}
