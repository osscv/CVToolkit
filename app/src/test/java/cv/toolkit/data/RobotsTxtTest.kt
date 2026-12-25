package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RobotsTxtTest {
    private val file = parseRobots(
        """
        # Comment
        User-agent: Googlebot
        User-agent: Bingbot   # both
        Disallow: /private
        Allow: /private/open
        Crawl-delay: 1.5

        User-agent: *
        Disallow: /search   # no results pages
        Disallow: /*.pdf$

        User-Agent: googlebot
        Disallow: /late
        Sitemap: https://example.com/sitemap.xml#x
        SITEMAP: https://example.com/news.xml
        """.trimIndent(),
    )

    @Test
    fun linesInARowShareTheirRules() {
        assertEquals(listOf("Googlebot", "Bingbot"), file.groups[0].agents)
        assertEquals("1.5", file.groups[0].crawlDelay)
        assertEquals(3, file.groups.size)
        assertEquals(listOf("https://example.com/sitemap.xml", "https://example.com/news.xml"), file.sitemaps)
    }

    @Test
    fun theLongestRuleWins() {
        assertFalse(file.check("Bingbot", "/private/a").isAllowed)
        assertTrue(file.check("Bingbot", "/private/open/a").isAllowed)
        assertTrue(file.check("Bingbot", "/search").isAllowed)
        val tie = parseRobots("User-agent: *\nDisallow: /page\nAllow: /page")
        assertTrue(tie.check("curl", "/page").isAllowed)
    }

    @Test
    fun groupsForTheSameBotAreCombined() {
        assertFalse(file.check("Googlebot", "/late/a").isAllowed)
        assertFalse(file.check("Googlebot", "/private").isAllowed)
        assertEquals("googlebot", file.check("Googlebot-News", "/late").agent)
        assertEquals("*", file.check("Googlebots", "/late").agent)
    }

    @Test
    fun rulesMatchFromTheStartOfThePath() {
        assertFalse(file.check("curl", "/search?q=1").isAllowed)
        assertFalse(file.check("curl", "/searching").isAllowed)
        assertTrue(file.check("curl", "/a/search").isAllowed)
        assertFalse(file.check("curl", "/a/b.pdf").isAllowed)
        assertTrue(file.check("curl", "/a/b.pdf?x").isAllowed)
    }

    @Test
    fun wildcardsAndSpecialCharacters() {
        assertTrue(matchesRobotsPath("/a*b*c", "/a11b22c33"))
        assertFalse(matchesRobotsPath("/a*b*c$", "/a11b22c33"))
        assertTrue(matchesRobotsPath("/a*c$", "/abcabc"))
        assertTrue(matchesRobotsPath("/x(1)+[a]?", "/x(1)+[a]?b"))
        assertTrue(matchesRobotsPath("/$", "/"))
        assertFalse(matchesRobotsPath("/$", "/a"))
        assertFalse(matchesRobotsPath("/ab*b$", "/ab"))
        val accents = parseRobots("User-agent: *\nDisallow: /caf\u00e9\nDisallow: /a%2fb")
        assertFalse(accents.check("curl", "/caf%c3%a9").isAllowed)
        assertFalse(accents.check("curl", "/a%2Fb").isAllowed)
    }

    @Test
    fun emptyFilesAndEmptyRulesAllowEverything() {
        assertEquals(RobotsDecision(true, null, null), parseRobots("").check("curl", "/"))
        val open = parseRobots("User-agent: *\nDisallow:")
        assertEquals(RobotsDecision(true, null, "*"), open.check("curl", "/a"))
        assertFalse(open.hasRules)
        assertTrue(parseRobots("User-agent: *\nDisallow: /").check("curl", "/robots.txt").isAllowed)
    }

    @Test
    fun onlyPlainRulesCanBeVisited() {
        assertEquals("/admin/", robotsRuleAsPath("/admin/*"))
        assertEquals("/end", robotsRuleAsPath("/end$"))
        assertNull(robotsRuleAsPath("/*.pdf$"))
    }

    @Test
    fun smallChangesBetweenVisitsAreNotCloaking() {
        val browser = PageVisit(200, "200 OK", 10, 50_000, "text/html", "https://a.com/")
        assertTrue(visitDifferences(browser.copy(size = 51_000, millis = 500), browser).isEmpty())
        assertEquals(listOf("a much shorter page"), visitDifferences(browser.copy(size = 9_000), browser))
        assertEquals(listOf("403 instead of 200"), visitDifferences(browser.copy(code = 403, size = 1), browser))
        assertEquals(listOf("no answer instead of 200"), visitDifferences(PageVisit(null, "Failed", 10), browser))
        assertTrue(visitDifferences(PageVisit(null, "Failed", 10), PageVisit(null, "Other", 10)).isEmpty())
    }
}
