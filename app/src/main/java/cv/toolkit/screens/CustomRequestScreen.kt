package cv.toolkit.screens

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.BAD_URL
import cv.toolkit.data.CodecException
import cv.toolkit.data.HttpAnswer
import cv.toolkit.data.HttpDraft
import cv.toolkit.data.NamedValue
import cv.toolkit.data.allowsBody
import cv.toolkit.data.buildCurl
import cv.toolkit.data.describeWebError
import cv.toolkit.data.guessContentType
import cv.toolkit.data.headerProblem
import cv.toolkit.data.named
import cv.toolkit.data.parseCurl
import cv.toolkit.data.parseHeaderLines
import cv.toolkit.data.parseWebUrl
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.data.sendHttp
import cv.toolkit.data.withDefault
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.copyText
import java.io.IOException

private val methods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "COPY", "LINK")

private enum class RequestImport { CURL, HEADERS }

@Composable
fun CustomRequestScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val run = rememberToolRun()
    var method by rememberSaveable { mutableStateOf("GET") }
    var address by rememberTextInput()
    var headers by rememberSaveable(stateSaver = namedValuesSaver) { mutableStateOf(emptyList<NamedValue>()) }
    var body by rememberTextInput()
    var follow by rememberSaveable { mutableStateOf(true) }
    var importing by remember { mutableStateOf<RequestImport?>(null) }
    var addressError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf<HttpAnswer?>(null) }
    var sentMethod by remember { mutableStateOf("") }

    fun draft(): HttpDraft? {
        val url = parseWebUrl(address)
        addressError = if (url != null) null else if (address.isBlank()) "Enter the address to send it to." else BAD_URL
        if (url == null) return null
        val sentBody = if (allowsBody(method)) body else ""
        return HttpDraft(
            method = method,
            url = url.toString(),
            headers = if (sentBody.isEmpty()) headers else headers.withDefault("Content-Type", guessContentType(sentBody)),
            body = sentBody,
            followRedirects = follow,
        )
    }

    fun send() {
        val draft = draft() ?: return
        val url = parseWebUrl(draft.url) ?: return
        gate(url.host) { granted ->
            answer = null
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) run.start {
                try {
                    val received = sendHttp(url, draft)
                    sentMethod = draft.method
                    answer = received
                } catch (e: IOException) {
                    problem = describeWebError(e)
                } catch (e: IllegalArgumentException) {
                    problem = describeWebError(e)
                }
            }
        }
    }

    fun useCurl(command: String): String? = try {
        val draft = parseCurl(command)
        method = draft.method
        address = draft.url
        headers = draft.headers
        body = draft.body
        follow = draft.followRedirects
        addressError = null
        answer = null
        problem = if (draft.checkCertificate) null else "The command skips the certificate check (-k). This tool always checks it; use API Tester to turn it off."
        null
    } catch (e: CodecException) {
        e.message
    }

    ToolPage(
        title = stringResource(R.string.custom_request_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(answer != null) { answer?.let { answerReport(sentMethod, it) }.orEmpty() }
            MoreMenu(
                listOf(
                    MenuAction("Import cURL") { importing = RequestImport.CURL },
                    MenuAction("Copy as cURL") { draft()?.let { context.copyText(buildCurl(it)) } },
                ),
            )
        },
    ) {
        SectionCard {
            SelectField("Method", methods, method, { method = it })
            PasteField(
                value = address,
                onValueChange = {
                    address = it
                    addressError = null
                },
                label = "Web address",
                placeholder = "https://api.example.com/users",
                singleLine = true,
                error = addressError,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
            if (allowsBody(method)) {
                PasteField(
                    value = body,
                    onValueChange = { body = it },
                    label = "Body",
                    placeholder = "{\"name\": \"example\"}",
                    mono = true,
                    hint = if (body.isEmpty() || headers.named("Content-Type") != null) null else "Sent as ${guessContentType(body)}",
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
            }
            SwitchRow("Follow redirects", follow, { follow = it })
            RunButton("Send", run.isRunning, ::send, run::stop)
        }
        SectionCard(title = "Headers") {
            NamedValueList(
                items = headers,
                onChange = { headers = it },
                noun = "header",
                suggestedNames = headerNames,
                suggestedValues = ::headerValues,
                problem = ::headerProblem,
                moreActions = {
                    ActionButton("Paste", { importing = RequestImport.HEADERS }, Modifier.weight(1f), ActionTone.SECONDARY, Icons.Filled.ContentPaste)
                },
            )
        }
        problem?.let { ErrorCard(it) }
        answer?.let { AnswerCards(it) }
    }

    when (importing) {
        RequestImport.CURL -> ImportTextDialog(
            title = "Import cURL",
            label = "Command",
            placeholder = "curl https://example.com",
            onImport = ::useCurl,
            onDismiss = { importing = null },
        )
        RequestImport.HEADERS -> ImportTextDialog(
            title = "Paste headers",
            label = "One per line",
            placeholder = "Accept: application/json",
            onImport = { text ->
                val pasted = parseHeaderLines(text)
                headers = headers + pasted
                if (pasted.isEmpty()) "No headers found. Write them as Name: value." else null
            },
            onDismiss = { importing = null },
        )
        null -> Unit
    }
}
