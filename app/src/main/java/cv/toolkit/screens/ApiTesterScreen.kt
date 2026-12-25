package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.google.gson.Gson
import cv.toolkit.R
import cv.toolkit.data.ApiAuth
import cv.toolkit.data.ApiBody
import cv.toolkit.data.ApiCollection
import cv.toolkit.data.BAD_URL
import cv.toolkit.data.CodecException
import cv.toolkit.data.HttpAnswer
import cv.toolkit.data.HttpDraft
import cv.toolkit.data.NamedValue
import cv.toolkit.data.SavedApiRequest
import cv.toolkit.data.allowsBody
import cv.toolkit.data.buildCurl
import cv.toolkit.data.describeWebError
import cv.toolkit.data.headerProblem
import cv.toolkit.data.parseJson
import cv.toolkit.data.parseWebUrl
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.data.sendHttp
import cv.toolkit.data.toDraft
import cv.toolkit.data.toLists
import cv.toolkit.data.toPairs
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppSlider
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.EmptyState
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SearchField
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectField
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.copyText
import cv.toolkit.ui.theme.MonoText
import java.io.IOException
import kotlin.math.roundToInt

private val apiMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS", "COPY", "LINK", "PURGE")

private enum class ApiTab(val label: String) { PARAMS("Params"), HEADERS("Headers"), AUTH("Auth"), BODY("Body") }

private enum class ApiDialog { SAVE, SAVED, CURL, SETTINGS, PRESETS, NEW_PRESET }

private val builtInPresets = listOf(
    "Content-Type" to "application/json",
    "Content-Type" to "application/x-www-form-urlencoded",
    "Content-Type" to "text/xml",
    "Content-Type" to "multipart/form-data",
    "Accept" to "application/json",
    "Accept" to "*/*",
    "Authorization" to "Bearer ",
    "Cache-Control" to "no-cache",
    "User-Agent" to "CVToolkit/1.0",
    "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
    "X-Requested-With" to "XMLHttpRequest",
    "Origin" to "https://",
    "Referer" to "https://",
    "X-Forwarded-For" to "",
    "X-Custom-Header" to "",
)

private val apiRequestSaver = Saver<SavedApiRequest, String>(
    // A very long body would make Android close the app when it saves the page.
    save = { Gson().toJson(if (it.body.length > 60_000) it.copy(body = "") else it) },
    restore = { Gson().fromJson(it, SavedApiRequest::class.java) },
)

@Composable
fun ApiTesterScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val run = rememberToolRun()
    val collection = remember { ApiCollection(context) }
    var request by rememberSaveable(stateSaver = apiRequestSaver) { mutableStateOf(SavedApiRequest()) }
    var tab by rememberSaveable { mutableStateOf(ApiTab.PARAMS) }
    var dialog by remember { mutableStateOf<ApiDialog?>(null) }
    var addressError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var answer by remember { mutableStateOf<HttpAnswer?>(null) }
    var sentMethod by remember { mutableStateOf("") }

    fun draft(): HttpDraft? {
        val url = parseWebUrl(request.url)
        addressError = if (url != null) null else if (request.url.isBlank()) "Enter the address to send it to." else BAD_URL
        return url?.let { request.toDraft(it) }
    }

    fun send() {
        val draft = draft() ?: return
        val url = parseWebUrl(draft.url) ?: return
        val timeout = request.timeout.coerceIn(1, 300)
        gate(url.host) { granted ->
            answer = null
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) run.start {
                try {
                    val received = sendHttp(url, draft, timeout)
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

    fun open(saved: SavedApiRequest) {
        run.stop()
        request = saved
        addressError = null
        problem = null
        answer = null
        dialog = null
    }

    ToolPage(
        title = stringResource(R.string.api_tester_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(answer != null) { answer?.let { answerReport(sentMethod, it) }.orEmpty() }
            IconButton(onClick = { dialog = ApiDialog.SAVED }) { Icon(Icons.Filled.Bookmarks, "Saved requests") }
            MoreMenu(
                listOf(
                    MenuAction("Save request") { dialog = ApiDialog.SAVE },
                    MenuAction("Show as cURL") { if (draft() != null) dialog = ApiDialog.CURL },
                    MenuAction("Settings") { dialog = ApiDialog.SETTINGS },
                    MenuAction("Start over") { open(SavedApiRequest()) },
                ),
            )
        },
    ) {
        SectionCard {
            SelectField("Method", apiMethods, request.method, { request = request.copy(method = it) })
            PasteField(
                value = request.url,
                onValueChange = {
                    request = request.copy(url = it)
                    addressError = null
                },
                label = "Web address",
                placeholder = "https://api.example.com/v1/users",
                singleLine = true,
                error = addressError,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
            PillTabs(ApiTab.entries, tab, { tab = it }, label = { it.label })
            when (tab) {
                ApiTab.PARAMS -> NamedValueList(request.params.toPairs(), { request = request.copy(params = it.toLists()) }, "parameter")
                ApiTab.HEADERS -> NamedValueList(
                    items = request.headers.toPairs(),
                    onChange = { request = request.copy(headers = it.toLists()) },
                    noun = "header",
                    suggestedNames = headerNames,
                    suggestedValues = ::headerValues,
                    problem = ::headerProblem,
                    moreActions = { ActionButton("Presets", { dialog = ApiDialog.PRESETS }, Modifier.weight(1f), ActionTone.SECONDARY) },
                )
                ApiTab.AUTH -> SignInFields(request) { request = it }
                ApiTab.BODY -> BodyFields(request) { request = it }
            }
            summary(request)?.let { HintText(it) }
            RunButton("Send", run.isRunning, ::send, run::stop)
        }
        problem?.let { ErrorCard(it) }
        answer?.let { AnswerCards(it) }
    }

    val close = { dialog = null }
    when (dialog) {
        ApiDialog.SAVE -> SaveRequestDialog(request, collection, close)
        ApiDialog.SAVED -> SavedRequestsSheet(collection, ::open, close)
        ApiDialog.CURL -> CurlDialog(remember { parseWebUrl(request.url)?.let { buildCurl(request.toDraft(it)) }.orEmpty() }, close)
        ApiDialog.SETTINGS -> RequestSettingsDialog(request, { request = it }, close)
        ApiDialog.PRESETS -> PresetsSheet(
            collection = collection,
            onPick = {
                request = request.copy(headers = request.headers.plusElement(listOf(it.first, it.second)))
                dialog = null
            },
            onNew = { dialog = ApiDialog.NEW_PRESET },
            onDismiss = close,
        )
        ApiDialog.NEW_PRESET -> NamedValueDialog(
            title = "New preset",
            initial = "" to "",
            onSave = {
                collection.presets += it
                dialog = ApiDialog.PRESETS
            },
            onDismiss = close,
            suggestedNames = headerNames,
            suggestedValues = ::headerValues,
            problem = ::headerProblem,
        )
        null -> Unit
    }
}

/** What will go along with the address, because the tabs show only one part at a time. */
private fun summary(request: SavedApiRequest): String? {
    fun count(number: Int, noun: String) = when (number) {
        0 -> null
        1 -> "1 $noun"
        else -> "$number ${noun}s"
    }
    val parts = listOfNotNull(
        count(request.params.toPairs().size, "parameter"),
        count(request.headers.toPairs().size, "header"),
        when (request.auth) {
            ApiAuth.NONE -> null
            ApiAuth.API_KEY -> "API key"
            else -> request.auth.label.lowercase()
        },
        if (allowsBody(request.method) && request.bodyKind != ApiBody.NONE && request.body.isNotBlank()) "${request.bodyKind.label} body" else null,
    )
    return if (parts.isEmpty()) null else "Sends " + parts.joinToString(", ")
}

@Composable
private fun SignInFields(request: SavedApiRequest, onChange: (SavedApiRequest) -> Unit) {
    SelectField("Sign in with", ApiAuth.entries, request.auth, { onChange(request.copy(authType = it.id)) }, optionLabel = { it.label })
    when (request.auth) {
        ApiAuth.NONE -> Unit
        ApiAuth.BEARER -> SecretField("Token", request.authToken, "Sent as Authorization: Bearer") { onChange(request.copy(authToken = it)) }
        ApiAuth.BASIC -> {
            PlainField("User name", request.authUser) { onChange(request.copy(authUser = it)) }
            SecretField("Password", request.authPass) { onChange(request.copy(authPass = it)) }
        }
        ApiAuth.API_KEY -> {
            PlainField("Key name", request.authKeyName, "X-API-Key") { onChange(request.copy(authKeyName = it)) }
            SecretField("Key", request.authKeyValue) { onChange(request.copy(authKeyValue = it)) }
            PillTabs(
                listOf("header", "query"),
                request.authKeyIn,
                { onChange(request.copy(authKeyIn = it)) },
                label = { if (it == "query") "In the address" else "In a header" },
            )
        }
    }
}

@Composable
private fun PlainField(label: String, value: String, placeholder: String? = null, onChange: (String) -> Unit) {
    AppTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
    )
}

@Composable
private fun SecretField(label: String, value: String, hint: String? = null, onChange: (String) -> Unit) {
    var visible by remember { mutableStateOf(false) }
    AppTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (visible) "Hide" else "Show", Modifier.size(20.dp))
            }
        },
        supportingText = hint?.let { { Text(it) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    )
}

@Composable
private fun BodyFields(request: SavedApiRequest, onChange: (SavedApiRequest) -> Unit) {
    if (!allowsBody(request.method)) {
        HintText("${request.method} requests have no body. Choose POST or another method to add one.")
        return
    }
    SelectField("Type", ApiBody.entries, request.bodyKind, { onChange(request.copy(bodyType = it.id)) }, optionLabel = { it.label })
    if (request.bodyKind == ApiBody.NONE) return
    val hint = remember(request.body, request.bodyKind) {
        when (request.bodyKind) {
            ApiBody.JSON -> jsonHint(request.body)
            ApiBody.FORM -> "One name=value per line"
            ApiBody.GRAPHQL -> "A query, or JSON with query and variables"
            else -> null
        }
    }
    PasteField(
        value = request.body,
        onValueChange = { onChange(request.copy(body = it)) },
        label = if (request.bodyKind == ApiBody.FORM) "Fields" else "Body",
        placeholder = when (request.bodyKind) {
            ApiBody.JSON -> "{\n  \"name\": \"example\"\n}"
            ApiBody.FORM -> "username=admin\nremember=true"
            ApiBody.GRAPHQL -> "query { users { id name } }"
            ApiBody.XML -> "<item id=\"1\">value</item>"
            else -> "Text to send"
        },
        mono = true,
        minLines = 6,
        maxLines = 14,
        hint = hint,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
    )
}

/** Broken JSON may be what someone wants to test, so this is a note and not an error. */
private fun jsonHint(body: String): String? {
    if (body.isBlank() || body.length > 60_000) return null
    return try {
        parseJson(body)
        "Valid JSON"
    } catch (e: CodecException) {
        "Not valid yet: ${e.message}"
    }
}

@Composable
private fun SaveRequestDialog(request: SavedApiRequest, collection: ApiCollection, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val saved = remember { collection.requests }
    var name by remember { mutableStateOf(request.name) }
    var error by remember { mutableStateOf<String?>(null) }
    val exists = saved.any { it.name == name.trim() }
    fun save() {
        if (name.isBlank()) {
            error = "Enter a name."
            return
        }
        val named = request.copy(name = name.trim())
        collection.requests = if (exists) saved.map { if (it.name == named.name) named else it } else saved + named
        context.toast("Request saved")
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save request") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Name") },
                    placeholder = { Text("Get users") },
                    supportingText = (error ?: if (exists) "Replaces the request with this name" else null)?.let { { Text(it) } },
                    isError = error != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                if (request.auth != ApiAuth.NONE) HintText("The sign-in details are saved with it, on this phone only.")
            }
        },
        confirmButton = { TextButton(onClick = ::save) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedRequestsSheet(collection: ApiCollection, onOpen: (SavedApiRequest) -> Unit, onDismiss: () -> Unit) {
    var saved by remember { mutableStateOf(collection.requests) }
    var query by remember { mutableStateOf("") }
    val shown = saved.filter { it.name.contains(query.trim(), ignoreCase = true) || it.url.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        SheetTitle("Saved requests")
        if (saved.isEmpty()) {
            EmptyState(Icons.Filled.Bookmarks, "Nothing saved yet", message = "Save a request from the menu to send it again later.")
        }
        if (saved.size > 12) SearchField(query, { query = it }, "Search by name or address", Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp))
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp)) {
            items(shown) { item ->
                ListRow(
                    title = item.name,
                    onClick = { onOpen(item) },
                    subtitle = "${item.method} ${item.url}",
                    trailing = {
                        IconButton(onClick = {
                            saved = saved - item
                            collection.requests = saved
                        }) { Icon(Icons.Filled.Delete, "Delete ${item.name}", Modifier.size(20.dp)) }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsSheet(collection: ApiCollection, onPick: (NamedValue) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit) {
    var own by remember { mutableStateOf(collection.presets) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        SheetTitle("Header presets")
        ActionButton("New preset", onNew, Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 8.dp), ActionTone.SECONDARY)
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp)) {
            if (own.isNotEmpty()) item { PresetHeading("Yours") }
            items(own) { preset ->
                ListRow(
                    title = preset.first,
                    onClick = { onPick(preset) },
                    subtitle = preset.second.ifBlank { "No value yet" },
                    trailing = {
                        IconButton(onClick = {
                            own = own - preset
                            collection.presets = own
                        }) { Icon(Icons.Filled.Close, "Remove ${preset.first}", Modifier.size(20.dp)) }
                    },
                )
            }
            item { PresetHeading("Common") }
            items(builtInPresets) { preset ->
                ListRow(preset.first, { onPick(preset) }, subtitle = preset.second.ifBlank { "No value yet" })
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun PresetHeading(text: String) {
    Text(
        text,
        Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CurlDialog(command: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("cURL command") },
        text = {
            SelectionContainer {
                Text(command, Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), style = MonoText.Body)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                context.copyText(command)
                onDismiss()
            }) { Text("Copy") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun RequestSettingsDialog(request: SavedApiRequest, onChange: (SavedApiRequest) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppSlider(
                    label = "Give up after",
                    value = request.timeout.toFloat().coerceIn(5f, 120f),
                    onValueChange = { onChange(request.copy(timeout = (it / 5).roundToInt() * 5)) },
                    valueText = "${request.timeout} s",
                    valueRange = 5f..120f,
                    steps = 22,
                )
                SwitchRow("Follow redirects", request.followRedirects, { onChange(request.copy(followRedirects = it)) })
                SwitchRow(
                    "Check certificates",
                    request.verifySSL,
                    { onChange(request.copy(verifySSL = it)) },
                    subtitle = "Turn off only for your own test servers",
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
