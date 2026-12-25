package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JwtTest {
    private fun token(header: String, payload: String, signature: String = "c2ln") =
        listOf(header, payload).joinToString(".") { base64Encode(it.toByteArray(), urlSafe = true, padding = false) } + "." + signature

    @Test
    fun readsClaimsOfAnyType() {
        val jwt = parseJwt(token("""{"alg":"HS256","typ":"JWT"}""", """{"sub":42,"aud":["a","b"],"exp":1700000000.5,"iat":"1600000000","name":"中"}"""))
        assertEquals("HS256", jwt.algorithm)
        assertEquals("42", jwt.subject)
        assertEquals("a, b", jwt.audience)
        assertEquals(1_700_000_000_500, jwt.expiresAt)
        assertEquals(1_600_000_000_000, jwt.issuedAt)
        assertNull(jwt.notBefore)
        assertTrue(jwt.payload.contains("\"name\": \"中\""))
    }

    @Test
    fun acceptsBearerPrefixAndLineBreaks() {
        val raw = token("""{"alg":"none"}""", """{"iss":"me"}""", signature = "")
        assertEquals("me", parseJwt("Authorization: Bearer ${raw.take(10)}\n${raw.drop(10)}").issuer)
    }

    @Test
    fun explainsWhatIsWrong() {
        assertTrue(assertThrows(CodecException::class.java) { parseJwt("abc") }.message.contains("only one"))
        assertTrue(assertThrows(CodecException::class.java) { parseJwt("a.b.c.d.e") }.message.contains("encrypted"))
        assertTrue(assertThrows(CodecException::class.java) { parseJwt("!!.e30.x") }.message.contains("header"))
        assertThrows(CodecException::class.java) { parseJwt(token("[]", "{}")) }
    }
}
