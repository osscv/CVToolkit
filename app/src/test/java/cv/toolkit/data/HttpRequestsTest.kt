package cv.toolkit.data

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class HttpRequestsTest {
    @Test
    fun wordsAreSplitLikeAShellDoes() {
        assertEquals(listOf("a", "b c", "d\"e", "it's", ""), splitShellWords("a 'b c' \"d\\\"e\" 'it'\\''s' ''"))
        assertEquals(listOf("curl", "-H", "x"), splitShellWords("curl \\\n  -H \\\r\n x"))
        assertEquals(listOf("line\nbreak 'é"), splitShellWords("$'line\\nbreak \\'\\u00e9'"))
        assertThrows(CodecException::class.java) { splitShellWords("curl 'open") }
    }

    @Test
    fun browserCommandIsImported() {
        val draft = parseCurl(
            """
            curl 'https://api.example.com/v1?a=1&b=2' \
              -X 'PATCH' \
              -H 'content-type: application/json' \
              -H "x-note: say \"hi\"" \
              --data-raw '{"name":"O'\''Neil"}' \
              --compressed
            """.trimIndent(),
        )
        assertEquals("PATCH", draft.method)
        assertEquals("https://api.example.com/v1?a=1&b=2", draft.url)
        assertEquals(listOf("content-type" to "application/json", "x-note" to "say \"hi\""), draft.headers)
        assertEquals("{\"name\":\"O'Neil\"}", draft.body)
    }

    @Test
    fun shortFlagsCanBeJoined() {
        val draft = parseCurl("curl -sSkLXPUT -u user:pass -d a=1 -d b=2 -o out.txt example.com")
        assertEquals("PUT", draft.method)
        assertEquals("a=1&b=2", draft.body)
        assertEquals("example.com", draft.url)
        assertEquals("Basic dXNlcjpwYXNz", draft.headers.named("authorization"))
        assertEquals(true, draft.followRedirects)
        assertEquals(false, draft.checkCertificate)
    }

    @Test
    fun methodFollowsFromTheOtherFlags() {
        assertEquals("GET", parseCurl("curl example.com").method)
        assertEquals("POST", parseCurl("curl example.com -d x").method)
        assertEquals("HEAD", parseCurl("curl -I example.com").method)
        val json = parseCurl("curl --json '{}' example.com")
        assertEquals("application/json", json.headers.named("Content-Type"))
        val query = parseCurl("curl -G example.com -d q=1 --data-urlencode 'name=a b'")
        assertEquals("example.com?q=1&name=a+b", query.url)
        assertEquals("GET", query.method)
    }

    @Test
    fun whatCannotBeImportedIsSaid() {
        for (command in listOf("", "wget example.com", "curl", "curl -d @file.json example.com", "curl -F a=@b example.com", "curl example.com -H")) {
            assertThrows(command, CodecException::class.java) { parseCurl(command) }
        }
    }

    @Test
    fun builtCommandsCanBeReadBack() {
        val draft = HttpDraft(
            method = "POST",
            url = "https://example.com/?q=it's",
            headers = listOf("Content-Type" to "application/json", "X-Empty" to ""),
            body = "{\"a\": \"line\nit's \\\"ok\\\" 你好\"}",
            followRedirects = true,
            checkCertificate = false,
        )
        assertEquals(draft, parseCurl(buildCurl(draft)))
        val get = HttpDraft(url = "https://example.com/", followRedirects = false)
        assertEquals(get, parseCurl(buildCurl(get)))
    }

    @Test
    fun parametersGoBeforeTheFragment() {
        val url = "https://example.com/a?x=1#part".toHttpUrl().withParams(listOf("q" to "a&b", "" to "skipped"))
        assertEquals("https://example.com/a?x=1&q=a%26b#part", url.toString())
    }

    @Test
    fun headersAreChecked() {
        assertNull(headerProblem("X-Api-Key", "abc 123"))
        for ((name, value) in listOf("" to "a", "Two words" to "a", "Naïve" to "a", "A" to "line\nbreak", "A" to "é")) assertNotNull(headerProblem(name, value))
        val pasted = ":authority: example.com\nAccept: */*\nnot a header\nReferer: https://example.com/a"
        assertEquals(listOf("Accept" to "*/*", "Referer" to "https://example.com/a"), parseHeaderLines(pasted))
    }

    @Test
    fun contentTypeIsGuessedFromTheBody() {
        assertEquals("application/json", guessContentType(" {\"a\":1}"))
        assertEquals("application/xml", guessContentType("<a/>"))
        assertEquals("application/x-www-form-urlencoded", guessContentType("a=1&b=2"))
        assertEquals("text/plain; charset=utf-8", guessContentType("hello there"))
        assertEquals("a=1&b+c=%26", formBody("a=1\n\nb c = &"))
    }
}
