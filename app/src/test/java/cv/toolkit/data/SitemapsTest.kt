package cv.toolkit.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class SitemapsTest {
    private fun parse(text: String) = parseSitemap(text.toByteArray())

    @Test
    fun pagesKeepTheirDetailsAndImagesAreLeftOut() {
        val sitemap = parse(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:image="http://www.google.com/schemas/sitemap-image/1.1">
              <url>
                <image:image><image:loc>https://example.com/a.png</image:loc></image:image>
                <loc> https://example.com/?a=1&amp;b=2 </loc>
                <lastmod>2026-03-12</lastmod><changefreq>daily</changefreq><priority>0.8</priority>
              </url>
              <url><loc>https://example.com/你好</loc></url>
            </urlset>
            """.trimIndent(),
        )
        assertEquals(false, sitemap.isIndex)
        assertNull(sitemap.problem)
        assertEquals(
            listOf(SitemapEntry("https://example.com/?a=1&b=2", "2026-03-12", "daily", "0.8"), SitemapEntry("https://example.com/你好")),
            sitemap.entries,
        )
    }

    @Test
    fun indexesAndPrefixedNamesAreRead() {
        val index = parse("<sm:sitemapindex xmlns:sm=\"http://www.sitemaps.org/schemas/sitemap/0.9\"><sm:sitemap><sm:loc>https://a.com/1.xml.gz</sm:loc></sm:sitemap></sm:sitemapindex>")
        assertTrue(index.isIndex)
        assertEquals("https://a.com/1.xml.gz", index.entries.single().url)
    }

    @Test
    fun brokenFilesKeepWhatWasRead() {
        val sitemap = parse("<urlset><url><loc>https://a.com/1</loc></url>\n<url><loc>https://a.com/2</oops>")
        assertEquals(listOf("https://a.com/1"), sitemap.entries.map { it.url })
        assertNotNull(sitemap.problem)
    }

    @Test
    fun otherFilesAreRefused() {
        for (text in listOf("<html><body>Hi</body></html>", "<rss><channel/></rss>", "not a sitemap", "<!DOCTYPE x [<!ENTITY a \"b\">]><urlset/>")) {
            assertThrows(text, CodecException::class.java) { parse(text) }
        }
    }

    @Test
    fun plainListsOfAddressesAreSitemapsToo() {
        assertEquals(2, parse("\uFEFFhttps://a.com/1\nhttps://a.com/2\n\nhttps://a.com/1\n").entries.size)
    }

    @Test
    fun packedFilesAreUnpacked() {
        val plain = "<urlset/>".toByteArray()
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(plain) } }.toByteArray()
        assertArrayEquals(plain, unpackGzip(packed, 100))
        assertArrayEquals(plain, unpackGzip(plain, 100))
        assertThrows(CodecException::class.java) { unpackGzip(packed, 3) }
        assertThrows(CodecException::class.java) { unpackGzip(packed.copyOf(12), 100) }
    }

    @Test
    fun datesAreRecognised() {
        assertEquals(parseWhoisDate("2026-03-12"), sitemapDate("2026-03-12T08:00:00+00:00"))
        assertNull(sitemapDate("2026"))
    }
}
