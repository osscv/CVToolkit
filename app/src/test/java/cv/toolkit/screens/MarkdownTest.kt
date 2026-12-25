package cv.toolkit.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun check(markdown: String, html: String) = assertEquals(html, markdownHtml(markdown).trimEnd())

    @Test
    fun headings() {
        check("# Title", "<h1>Title</h1>")
        check("###### Small **bold** ##", "<h6>Small <strong>bold</strong></h6>")
        check("#hashtag", "<p>#hashtag</p>")
        check("####### seven", "<p>####### seven</p>")
    }

    @Test
    fun styles() {
        check("**bold** and *it* `a*b*`", "<p><strong>bold</strong> and <em>it</em> <code>a*b*</code></p>")
        check("***both*** ~~gone~~", "<p><strong><em>both</em></strong> <del>gone</del></p>")
        check("*a **b***", "<p><em>a <strong>b</strong></em></p>")
        check("snake_case_name, 2 * 3 * 4 and ~5", "<p>snake_case_name, 2 * 3 * 4 and ~5</p>")
        check("\\*no\\* **open", "<p>*no* **open</p>")
        check("``a`b``", "<p><code>a`b</code></p>")
    }

    @Test
    fun paragraphsAndBreaks() {
        check("a\nb\n\nc", "<p>a b</p>\n<p>c</p>")
        check("a  \nb", "<p>a<br>\nb</p>")
        check("a\r\n\r\n---", "<p>a</p>\n<hr>")
    }

    @Test
    fun links() {
        check("[a](https://e.com \"Title\")", "<p><a href=\"https://e.com\">a</a></p>")
        check("See https://e.com/x_y.", "<p>See <a href=\"https://e.com/x_y\">https://e.com/x_y</a>.</p>")
        check("<me@e.com>", "<p><a href=\"mailto:me@e.com\">me@e.com</a></p>")
        check("![Cat](cat.png)", "<p><img src=\"cat.png\" alt=\"Cat\"></p>")
        check("[b](a_(c)) [no link]", "<p><a href=\"a_(c)\">b</a> [no link]</p>")
    }

    @Test
    fun scriptsDoNotRun() {
        check("[x](javascript:alert(1))", "<p>x</p>")
        check("[x](<java\tscript:alert(1)>)", "<p>x</p>")
        check("<script>alert(\"1\")</script>", "<p>&lt;script&gt;alert(&quot;1&quot;)&lt;/script&gt;</p>")
        assertTrue("<title>a &lt;b&gt;</title>" in markdownPage("", "a <b>"))
    }

    @Test
    fun lists() {
        check("- a\n  - b\n- c", "<ul>\n<li>a<ul>\n<li>b</li>\n</ul>\n</li>\n<li>c</li>\n</ul>")
        check("3. x\n4. y", "<ol start=\"3\">\n<li>x</li>\n<li>y</li>\n</ol>")
        check("1. a\n  - b", "<ol>\n<li>a<ul>\n<li>b</li>\n</ul>\n</li>\n</ol>")
        check(
            "- [x] done\n- [ ] open",
            "<ul>\n<li><input type=\"checkbox\" checked disabled> done</li>\n<li><input type=\"checkbox\" disabled> open</li>\n</ul>",
        )
        check("- a\n\ntext", "<ul>\n<li>a</li>\n</ul>\n<p>text</p>")
        check("born in\n1999. a year", "<p>born in 1999. a year</p>")
    }

    @Test
    fun quotesAndCode() {
        check("> a\n> b", "<blockquote>\n<p>a b</p>\n</blockquote>")
        check("```kotlin\n# no\n\n<b>\n```\nafter", "<pre><code># no\n\n&lt;b&gt;\n</code></pre>\n<p>after</p>")
        check("```\nnever closed", "<pre><code>never closed\n</code></pre>")
    }

    @Test
    fun tables() {
        check(
            "| A | B |\n|---|--:|\n| 1 | a\\|b |\n| only one |",
            "<table>\n<tr><th>A</th><th style=\"text-align: right\">B</th></tr>\n" +
                "<tr><td>1</td><td style=\"text-align: right\">a|b</td></tr>\n" +
                "<tr><td>only one</td><td style=\"text-align: right\"></td></tr>\n</table>",
        )
        check("a | b", "<p>a | b</p>")
    }

    @Test(timeout = 20_000)
    fun oddInputEnds() {
        for (piece in listOf("*a ", "**a", "_a", "[", "[a](", "`a", "> ", "- ", "#", "| ", "~~", "<", "![", "```\n", "1. a\n   ")) {
            assertTrue(markdownHtml(piece.repeat(5000)).isNotEmpty())
        }
    }
}
