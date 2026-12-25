package cv.toolkit.data

import com.google.gson.Gson
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiRequestsTest {
    private val address = "https://api.example.com/users#top".toHttpUrl()

    @Test
    fun parametersAndKeysGoIntoTheAddress() {
        val draft = SavedApiRequest(
            params = listOf(listOf("page", "2"), listOf("", "ignored")),
            authType = "apikey", authKeyName = "key", authKeyValue = "a b", authKeyIn = "query",
        ).toDraft(address)
        assertEquals("https://api.example.com/users?page=2&key=a%20b#top", draft.url)
        assertTrue(draft.headers.isEmpty())
    }

    @Test
    fun signInReplacesAHeaderTypedByHand() {
        val draft = SavedApiRequest(headers = listOf(listOf("authorization", "old")), authType = "bearer", authToken = " token ").toDraft(address)
        assertEquals(listOf("Authorization" to "Bearer token"), draft.headers)
    }

    @Test
    fun bodyFollowsItsType() {
        fun sent(type: String, body: String, method: String = "POST") = SavedApiRequest(method = method, body = body, bodyType = type).toDraft(address)
        assertEquals("", sent("none", "left over").body)
        assertEquals("", sent("json", "{}", method = "GET").body)
        assertNull(sent("none", "left over").headers.named("Content-Type"))
        assertEquals("a=1&b=x+y", sent("form", "a=1\nb=x y").body)
        assertEquals("{\"query\":\"{ users { id } }\"}", sent("graphql", "{ users { id } }").body)
        assertEquals("{\"query\": \"{a}\"}", sent("graphql", "{\"query\": \"{a}\"}").body)
        assertEquals("text/xml", sent("xml", "<a/>").headers.named("content-type"))
        assertEquals("{}", sent("json", "{}", method = "DELETE").body)
    }

    @Test
    fun savesFromOlderVersionsStillOpen() {
        val saved = readSavedRequests("""[{"name":"Users","method":"GET","url":"example.com","headers":[["A","1"]]}, null]""").single()
        assertEquals("Users", saved.name)
        assertEquals(30, saved.timeout)
        assertEquals("json", saved.bodyType)
        assertTrue(saved.params.isEmpty())
        assertEquals(listOf(saved), readSavedRequests(Gson().toJson(listOf(saved))))
        for (broken in listOf(null, "", "{", "{}")) assertTrue(readSavedRequests(broken).isEmpty())
        assertEquals(listOf("X-Key" to ""), readPresets("""[["X-Key"], [], null]"""))
    }
}
