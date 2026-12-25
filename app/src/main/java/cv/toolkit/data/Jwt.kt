package cv.toolkit.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive

/** Times are in milliseconds, like everywhere else in the app; a JWT stores seconds. */
data class JwtToken(
    val header: String,
    val payload: String,
    val signature: String,
    val algorithm: String?,
    val issuer: String?,
    val subject: String?,
    val audience: String?,
    val id: String?,
    val expiresAt: Long?,
    val issuedAt: Long?,
    val notBefore: Long?,
)

/** Reads a token as pasted, also with "Bearer", quotes or line breaks around it. The signature isn't checked. */
fun parseJwt(text: String): JwtToken {
    val token = text.trim().trim('"', '\'')
        .replace(Regex("^(Authorization:\\s*)?Bearer\\s+", RegexOption.IGNORE_CASE), "")
        .filterNot { it.isWhitespace() }
    if (token.isEmpty()) throw CodecException("There is no token here.")
    val parts = token.split('.')
    if (parts.size == 5) throw CodecException("This token is encrypted (JWE). It can't be read without the key.")
    if (parts.size != 3) {
        throw CodecException("A JWT has three parts separated by dots, and this has ${if (parts.size == 1) "only one" else parts.size}.")
    }
    val header = jwtPart(parts[0], "header")
    val payload = jwtPart(parts[1], "payload")
    val headerObject = jwtObject(header)
    val claims = jwtObject(payload)
    return JwtToken(
        header = header,
        payload = payload,
        signature = parts[2],
        algorithm = headerObject.claim("alg"),
        issuer = claims.claim("iss"),
        subject = claims.claim("sub"),
        audience = claims.claim("aud"),
        id = claims.claim("jti"),
        expiresAt = claims.time("exp"),
        issuedAt = claims.time("iat"),
        notBefore = claims.time("nbf"),
    )
}

private fun jwtPart(part: String, name: String): String = try {
    parseJson(decodeUtf8(base64Decode(part))).format(2).text
} catch (_: CodecException) {
    throw CodecException("The $name of this token isn't readable. Check that the whole token was copied.")
}

private fun jwtObject(json: String): JsonObject =
    JsonParser.parseString(json) as? JsonObject ?: throw CodecException("The contents of this token aren't a JSON object.")

private fun JsonObject.claim(name: String): String? = when (val value: JsonElement? = get(name)) {
    is JsonPrimitive -> value.asString
    is JsonArray -> value.joinToString(", ") { if (it is JsonPrimitive) it.asString else it.toString() }
    is JsonObject -> value.toString()
    else -> null
}?.takeIf { it.isNotEmpty() }

private fun JsonObject.time(name: String): Long? {
    val number = (get(name) as? JsonPrimitive)?.asString?.toDoubleOrNull()?.takeIf { it > 0 && it < 1e15 } ?: return null
    // Some issuers write milliseconds by mistake. 1e11 seconds would be the year 5138.
    return (if (number > 1e11) number else number * 1000).toLong()
}
