package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UserAgentsTest {
    private val chrome = "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0"

    private fun check(text: String, kind: ClientKind, name: String?, version: String?, system: String?, systemVersion: String?, engine: String?) {
        val agent = parseUserAgent(text)
        assertEquals(text, listOf(kind, name, version, system, systemVersion, engine), listOf(agent.kind, agent.name, agent.version, agent.system, agent.systemVersion, agent.engine))
    }

    @Test
    fun desktopBrowsers() {
        val windows = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"
        check("$windows $chrome Safari/537.36", ClientKind.COMPUTER, "Chrome", "120.0.0.0", "Windows", "10 or 11", "Blink")
        check("$windows $chrome Safari/537.36 Edg/120.0.1.0", ClientKind.COMPUTER, "Microsoft Edge", "120.0.1.0", "Windows", "10 or 11", "Blink")
        check("$windows $chrome Safari/537.36 OPR/106.0.0.0", ClientKind.COMPUTER, "Opera", "106.0.0.0", "Windows", "10 or 11", "Blink")
        check("Mozilla/5.0 (Windows NT 6.1; rv:121.0) Gecko/20100101 Firefox/121.0", ClientKind.COMPUTER, "Firefox", "121.0", "Windows", "7", "Gecko")
        check("Mozilla/5.0 (Windows NT 6.1; Trident/7.0; rv:11.0) like Gecko", ClientKind.COMPUTER, "Internet Explorer", "11.0", "Windows", "7", "Trident")
        check(
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_2) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Safari/605.1.15",
            ClientKind.COMPUTER, "Safari", "17.2", "macOS", "14.2", "WebKit",
        )
        check("Mozilla/5.0 (X11; CrOS x86_64 14541.0.0) $chrome Safari/537.36", ClientKind.COMPUTER, "Chrome", "120.0.0.0", "ChromeOS", null, "Blink")
        check("Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:121.0) Gecko/20100101 Firefox/121.0", ClientKind.COMPUTER, "Firefox", "121.0", "Ubuntu", null, "Gecko")
    }

    @Test
    fun phonesAndTablets() {
        val iphone = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko)"
        check("$iphone Version/17.2 Mobile/15E148 Safari/604.1", ClientKind.PHONE, "Safari", "17.2", "iOS", "17.2", "WebKit")
        check("$iphone CriOS/120.0.1.1 Mobile/15E148 Safari/604.1", ClientKind.PHONE, "Chrome", "120.0.1.1", "iOS", "17.2", "WebKit")
        check("Mozilla/5.0 (Linux; Android 14; SM-S918B) $chrome Mobile Safari/537.36 EdgA/120.0.2.2", ClientKind.PHONE, "Microsoft Edge", "120.0.2.2", "Android", "14", "Blink")
        check("Mozilla/5.0 (Linux; Android 13; SM-X700) $chrome Safari/537.36", ClientKind.TABLET, "Chrome", "120.0.0.0", "Android", "13", "Blink")
        check("Mozilla/5.0 (Android 14; Mobile; rv:121.0) Gecko/121.0 Firefox/121.0", ClientKind.PHONE, "Firefox", "121.0", "Android", "14", "Gecko")
    }

    @Test
    fun botsAndToolsAreToldApart() {
        check("Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)", ClientKind.BOT, "Googlebot", "2.1", null, null, null)
        check("Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm)", ClientKind.BOT, "bingbot", "2.0", null, null, null)
        check("curl/8.4.0", ClientKind.TOOL, "curl", "8.4.0", null, null, null)
        check("PostmanRuntime/7.36.0", ClientKind.TOOL, "Postman", "7.36.0", null, null, null)
        assertEquals(ClientKind.PHONE, parseUserAgent("Mozilla/5.0 (Linux; Android 12; CUBOT P60) $chrome Mobile Safari/537.36").kind)
        check("", ClientKind.UNKNOWN, null, null, null, null, null)
    }

    @Test
    fun modelsComeWithTheirBrand() {
        fun device(details: String) = parseUserAgent("Mozilla/5.0 (Linux; Android 14; $details) $chrome Mobile Safari/537.36").device
        assertEquals("Samsung SM-S918B", device("SM-S918B Build/UP1A.231005.007; wv"))
        assertEquals("Google Pixel 8", device("Pixel 8"))
        assertEquals("CUBOT P60", device("en-US; CUBOT P60"))
        assertNull(device("K"))
        assertNotNull(parseUserAgent("Mozilla/5.0 (Linux; Android 10; K) $chrome Mobile Safari/537.36").note)
    }
}
