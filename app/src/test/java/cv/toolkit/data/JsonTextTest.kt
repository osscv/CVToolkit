package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTextTest {
    private fun problem(json: String): String = assertThrows(CodecException::class.java) { parseJson(json) }.message

    @Test
    fun formattingKeepsOrderNumbersAndEscapes() {
        val json = """{"z":1.0,"a":[1e6,{}, []],"url":"http:\/\/x\u4e2d \"q\\"}"""
        assertEquals(
            """
            {
              "z": 1.0,
              "a": [
                1e6,
                {},
                []
              ],
              "url": "http:\/\/x\u4e2d \"q\\"
            }
            """.trimIndent(),
            parseJson(json).format(2).text,
        )
    }

    @Test
    fun minifyUndoesFormat() {
        val json = """{"a":[true,false,null],"b":{"c":"x, y: z"}}"""
        assertEquals(json, parseJson(parseJson(json).format(4).text).minify().text)
    }

    @Test
    fun singleValuesAreValid() {
        for (json in listOf("1", "-0.5e-3", "\"\"", "null", " true ", "[]", "{}")) parseJson(json)
    }

    @Test
    fun spansCoverTheValues() {
        val output = parseJson("""{"a":[1,"b"]}""").format(2)
        assertEquals(listOf("\"a\"", "1", "\"b\""), output.spans.map { output.text.substring(it.start, it.end) })
    }

    @Test
    fun countsAndDepth() {
        val stats = parseJson("""{"a":{"b":[1,2,"x",true,null]}}""").stats
        assertEquals(JsonStats(objects = 2, arrays = 1, names = 2, strings = 1, numbers = 2, booleans = 1, nulls = 1, depth = 3), stats)
    }

    @Test
    fun repeatedNamesAreReportedPerObject() {
        assertEquals(listOf("id"), parseJson("""{"id":1,"id":2,"x":{"id":3}}""").duplicateNames)
    }

    @Test
    fun problemsNameThePlaceAndTheReason() {
        assertTrue(problem("{\n  \"a\": 1,\n}").startsWith("Line 3, column 1: Remove the comma"))
        assertTrue(problem("[1,2,]").contains("Remove the comma"))
        assertTrue(problem("{a:1}").contains("double quotes"))
        assertTrue(problem("{'a':1}").contains("double quotes"))
        assertTrue(problem("[1 2]").contains("comma"))
        assertTrue(problem("{\"a\" 1}").contains("colon"))
        assertTrue(problem("[1").contains("“]” is missing"))
        assertTrue(problem("[1]x").contains("after the end"))
        assertTrue(problem("[01]").contains("number"))
        assertTrue(problem("[1.]").contains("number"))
        assertTrue(problem("[\"a]").contains("closing quote"))
        assertTrue(problem("[\"\\x\"]").contains("backslash"))
        assertTrue(problem("[\"\\u12g4\"]").contains("four hex digits"))
        assertTrue(problem("[\"a\nb\"]").contains("Line breaks"))
        assertTrue(problem("[True]").contains("true, false or null"))
        assertTrue(problem("[1}").contains("“]”"))
        assertTrue(problem("  ").contains("no JSON"))
    }

    @Test
    fun deepNestingDoesNotOverflow() {
        val json = "[".repeat(20_000) + "]".repeat(20_000)
        assertEquals(json, parseJson(json).minify().text)
    }
}
