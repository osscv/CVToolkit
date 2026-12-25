package cv.toolkit.screens

import android.text.format.DateUtils
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.CodecException
import cv.toolkit.data.JwtToken
import cv.toolkit.data.parseJwt
import cv.toolkit.ui.components.OutputCard
import cv.toolkit.ui.components.SectionCard
import kotlinx.coroutines.delay

@Composable
fun JwtDecoderScreen(navController: NavController) {
    var input by rememberTextInput()
    // A token is small enough to decode while typing.
    val result = remember(input) { if (input.isBlank()) null else runCatching { parseJwt(input) } }
    val token = result?.getOrNull()

    ToolPage(
        title = stringResource(R.string.jwt_decoder_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(token != null) {
                resultReport("Decoded JWT", token?.let { claimRows(it) + listOf("Header" to it.header, "Payload" to it.payload) }.orEmpty())
            }
        },
    ) {
        SectionCard {
            PasteField(
                value = input,
                onValueChange = { input = it },
                label = "Token",
                placeholder = "eyJhbGciOi…",
                mono = true,
                error = result?.exceptionOrNull()?.let { (it as? CodecException)?.message ?: "This token can't be read." },
                hint = "Decoded on this phone. The token isn't sent anywhere.",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            )
        }
        if (token != null) {
            TokenVerdict(token)
            InfoRowsCard("Claims", claimRows(token))
            OutputCard(token.payload, title = "Payload")
            OutputCard(token.header, title = "Header")
            if (token.signature.isNotEmpty()) OutputCard(token.signature, title = "Signature", maxHeight = 120.dp)
        }
    }
}

@Composable
private fun TokenVerdict(token: JwtToken) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(5_000)
            value = System.currentTimeMillis()
        }
    }
    val unsigned = token.algorithm.equals("none", ignoreCase = true) || token.signature.isEmpty()
    val note = if (unsigned) "It has no signature, so anyone could have written it." else "The signature isn't checked: that needs the issuer's key."
    val expires = token.expiresAt
    val starts = token.notBefore
    when {
        expires != null && expires <= now -> VerdictCard(CheckLevel.BAD, "Expired", "It ended ${relative(expires, now)}. $note")
        starts != null && starts > now -> VerdictCard(CheckLevel.WARNING, "Not valid yet", "It starts ${relative(starts, now)}. $note")
        expires != null -> VerdictCard(
            if (unsigned) CheckLevel.WARNING else CheckLevel.GOOD,
            "Not expired",
            "It ends ${relative(expires, now)}. $note",
        )
        else -> VerdictCard(CheckLevel.INFO, "No expiry date", note)
    }
}

private fun relative(time: Long, now: Long): String =
    DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar { it.lowercase() }

private fun claimRows(token: JwtToken): List<Pair<String, String?>> = listOf(
    "Issuer" to token.issuer,
    "Subject" to token.subject,
    "Audience" to token.audience,
    "Expires" to token.expiresAt?.let(::dayTimeText),
    "Issued" to token.issuedAt?.let(::dayTimeText),
    "Valid from" to token.notBefore?.let(::dayTimeText),
    "Token ID" to token.id,
    "Algorithm" to token.algorithm,
)
