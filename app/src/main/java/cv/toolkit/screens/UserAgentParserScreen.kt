package cv.toolkit.screens

import android.content.Context
import android.os.Build
import android.webkit.WebSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tablet
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.ClientKind
import cv.toolkit.data.UserAgent
import cv.toolkit.data.parseUserAgent
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionRow
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SelectSheet
import cv.toolkit.ui.components.TintedIcon

private val agentSamples = listOf(
    "Chrome (Windows)" to
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
    "Chrome (Android)" to
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
    "Safari (macOS)" to
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_2) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Safari/605.1.15",
    "Safari (iOS)" to
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_2 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.2 Mobile/15E148 Safari/604.1",
    "Firefox (Windows)" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:121.0) Gecko/20100101 Firefox/121.0",
    "Edge (Windows)" to
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 Edg/120.0.0.0",
    "Samsung Browser" to
        "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/23.0 Chrome/115.0.0.0 Mobile Safari/537.36",
    "Opera (Windows)" to
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36 OPR/106.0.0.0",
    "Googlebot" to "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)",
    "Bingbot" to "Mozilla/5.0 (compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm)",
    "curl" to "curl/8.4.0",
    "Postman" to "PostmanRuntime/7.36.0",
)

private val ClientKind.icon: ImageVector
    get() = when (this) {
        ClientKind.COMPUTER -> Icons.Filled.Computer
        ClientKind.PHONE -> Icons.Filled.PhoneAndroid
        ClientKind.TABLET -> Icons.Filled.Tablet
        ClientKind.TV -> Icons.Filled.Tv
        ClientKind.CONSOLE -> Icons.Filled.SportsEsports
        ClientKind.BOT -> Icons.Filled.SmartToy
        ClientKind.TOOL -> Icons.Filled.Terminal
        ClientKind.UNKNOWN -> Icons.Filled.Devices
    }

/** What this phone's browser component calls itself. Phones without one can't say. */
private fun deviceUserAgent(context: Context): String = try {
    WebSettings.getDefaultUserAgent(context)
} catch (_: RuntimeException) {
    "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}; ${Build.MODEL}) AppleWebKit/537.36"
}

@Composable
fun UserAgentParserScreen(navController: NavController) {
    val context = LocalContext.current
    var text by rememberTextInput()
    var choosing by remember { mutableStateOf(false) }
    val agent = remember(text) { if (text.isBlank()) null else parseUserAgent(text) }

    ToolPage(
        title = stringResource(R.string.user_agent_parser_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(agent != null) { agent?.let { resultReport("User agent", agentRows(it) + ("Text" to text.trim())) }.orEmpty() }
        },
    ) {
        SectionCard {
            PasteField(
                value = text,
                onValueChange = { text = it },
                label = "User agent",
                placeholder = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) …",
                mono = true,
                minLines = 3,
                maxLines = 8,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
            ActionRow {
                ActionButton("Examples", { choosing = true }, Modifier.weight(1f), ActionTone.SECONDARY)
                ActionButton("This phone", { text = deviceUserAgent(context) }, Modifier.weight(1f), ActionTone.SECONDARY)
            }
        }
        agent?.let { AgentCards(it) }
    }

    if (choosing) {
        SelectSheet(
            title = "Examples",
            options = agentSamples,
            selected = agentSamples.firstOrNull { it.second == text },
            onSelect = { text = it.second },
            onDismiss = { choosing = false },
            optionLabel = { it.first },
        )
    }
}

@Composable
private fun AgentCards(agent: UserAgent) {
    val name = listOfNotNull(agent.name ?: agent.device ?: "Unknown browser", agent.version?.substringBefore('.')).joinToString(" ")
    val system = listOfNotNull(agent.system, agent.systemVersion).joinToString(" ")
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TintedIcon(agent.kind.icon, MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleLarge)
                Text(
                    if (system.isEmpty()) agent.kind.label else "${agent.kind.label} with $system",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        agent.note?.let { HintText(it) }
    }
    InfoRowsCard("Details", agentRows(agent))
}

private fun agentRows(agent: UserAgent): List<Pair<String, String?>> = listOf(
    "Browser" to agent.name,
    "Version" to agent.version,
    "Engine" to listOfNotNull(agent.engine, agent.engineVersion).joinToString(" "),
    "System" to listOfNotNull(agent.system, agent.systemVersion).joinToString(" "),
    "Device" to agent.device,
    "Type" to agent.kind.label,
    "Mobile" to if (agent.isMobile) "Yes" else "No",
    "Automated" to if (agent.kind == ClientKind.BOT || agent.kind == ClientKind.TOOL) "Yes" else "No",
)
