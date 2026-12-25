package cv.toolkit.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.data.BAD_URL
import cv.toolkit.data.CodecException
import cv.toolkit.data.PageVisit
import cv.toolkit.data.RobotsDecision
import cv.toolkit.data.RobotsFile
import cv.toolkit.data.RobotsGroup
import cv.toolkit.data.await
import cv.toolkit.data.check
import cv.toolkit.data.describeWebError
import cv.toolkit.data.loadSitemap
import cv.toolkit.data.parseRobots
import cv.toolkit.data.parseWebUrl
import cv.toolkit.data.readBody
import cv.toolkit.data.rememberLocalNetworkGate
import cv.toolkit.data.robotsRuleAsPath
import cv.toolkit.data.statusText
import cv.toolkit.data.visitDifferences
import cv.toolkit.data.visitPage
import cv.toolkit.data.webBots
import cv.toolkit.data.webClient
import cv.toolkit.navigation.Screen
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.ActionTone
import cv.toolkit.ui.components.AppCard
import cv.toolkit.ui.components.AppFilterChip
import cv.toolkit.ui.components.AppTextField
import cv.toolkit.ui.components.ChipSelector
import cv.toolkit.ui.components.ErrorCard
import cv.toolkit.ui.components.HostField
import cv.toolkit.ui.components.HostHistory
import cv.toolkit.ui.components.ListRow
import cv.toolkit.ui.components.LocalHostToolLauncher
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.ProgressBar
import cv.toolkit.ui.components.RowDivider
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SectionTitle
import cv.toolkit.ui.components.SwitchRow
import cv.toolkit.ui.components.rememberHostInput
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.IOException

private class RobotsAnswer(val url: String, val code: Int, val text: String, val millis: Long, val isWebPage: Boolean) {
    val isFound: Boolean get() = code in 200..299 && !isWebPage
}

/** Kept while another tool is open, so that coming back from a sitemap doesn't mean starting over. */
private val robotsAnswerSaver = listSaver<RobotsAnswer?, Any>(
    save = { if (it == null || it.text.length > 60_000) emptyList() else listOf(it.url, it.code, it.text, it.millis, it.isWebPage) },
    restore = { if (it.isEmpty()) null else RobotsAnswer(it[0] as String, it[1] as Int, it[2] as String, it[3] as Long, it[4] as Boolean) },
)

/** Google stops reading after this much. */
private const val ROBOTS_LIMIT = 500 * 1024

private enum class RobotsTab(val label: String) { RULES("Rules"), VISIT("Live test") }

private val commonPaths = listOf("/", "/api", "/admin", "/wp-admin", "/sitemap.xml", "/login", "/search")

private suspend fun fetchRobots(site: HttpUrl): RobotsAnswer {
    val url = site.newBuilder().encodedPath("/robots.txt").query(null).fragment(null).build()
    val start = System.nanoTime()
    return webClient.await(Request.Builder().url(url).header("User-Agent", "CVToolkit/1.0").build()) { response ->
        val text = if (response.isSuccessful) response.readBody(ROBOTS_LIMIT).text.orEmpty() else ""
        RobotsAnswer(
            url = response.request.url.toString(),
            code = response.code,
            text = text,
            millis = (System.nanoTime() - start) / 1_000_000,
            isWebPage = text.trimStart().take(200).let { it.startsWith("<!doctype", ignoreCase = true) || it.startsWith("<html", ignoreCase = true) },
        )
    }
}

@Composable
fun RobotsTxtScreen(navController: NavController) {
    val context = LocalContext.current
    val gate = rememberLocalNetworkGate()
    val run = rememberToolRun()
    val host = rememberHostInput()
    var fieldError by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var answer by rememberSaveable(stateSaver = robotsAnswerSaver) { mutableStateOf<RobotsAnswer?>(null) }
    val file = remember(answer) { answer?.takeIf { it.isFound }?.let { parseRobots(it.text) } }
    var tab by rememberSaveable { mutableStateOf(RobotsTab.RULES) }
    val test = remember(answer) { VisitTest() }
    val testRun = rememberToolRun()

    fun start() {
        val url = parseWebUrl(host.text)
        if (url == null) {
            fieldError = if (host.text.isBlank()) "Enter the address of a website." else BAD_URL
            return
        }
        HostHistory.get(context).add(url.host)
        testRun.stop()
        gate(url.host) { granted ->
            answer = null
            problem = if (granted) null else LOCAL_NETWORK_DENIED
            if (granted) run.start {
                try {
                    answer = fetchRobots(url)
                } catch (e: IOException) {
                    problem = describeWebError(e)
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (host.startNow) start() }

    ToolPage(
        title = stringResource(R.string.robots_txt_title),
        onBack = { navController.popBackStack() },
        actions = {
            ShareResultAction(answer != null) {
                answer?.let { resultReport("robots.txt of ${it.url}", robotsRows(it, file)) + "\n\n" + it.text }.orEmpty().trimEnd()
            }
        },
    ) {
        SectionCard {
            HostField(
                value = host.text,
                onValueChange = {
                    host.text = it
                    fieldError = null
                },
                onGo = ::start,
                label = "Website",
                suggestions = listOf("google.com", "github.com", "wikipedia.org"),
                error = fieldError,
            )
            RunButton("Get robots.txt", run.isRunning, ::start, run::stop)
        }
        problem?.let { ErrorCard(it) }
        answer?.let { found ->
            RobotsVerdict(found, file)
            PillTabs(RobotsTab.entries, tab, { tab = it }, label = { it.label })
            when (tab) {
                RobotsTab.RULES -> RobotsRules(found, file)
                RobotsTab.VISIT -> LiveTest(found, file ?: RobotsFile(emptyList(), emptyList(), null), test, testRun)
            }
        }
    }
}

@Composable
private fun RobotsVerdict(answer: RobotsAnswer, file: RobotsFile?) {
    val blocked = file?.groups?.flatMap { it.rules }?.count { !it.isAllow && it.path.isNotEmpty() } ?: 0
    when {
        answer.code in 400..499 ->
            VerdictCard(CheckLevel.INFO, "No robots.txt", "The server answered ${statusText(answer.code)}, so bots may visit every page.")
        answer.code !in 200..299 ->
            VerdictCard(CheckLevel.BAD, "Server error", "The server answered ${statusText(answer.code)}. Search engines stop visiting the site while this lasts.")
        file == null -> VerdictCard(CheckLevel.WARNING, "Not a robots.txt", "The address gives a web page instead, so bots ignore it.")
        !file.hasRules -> VerdictCard(CheckLevel.GOOD, "Everything allowed", "The file is there, but it blocks nothing.")
        !file.check("*", "/").isAllowed ->
            VerdictCard(CheckLevel.WARNING, "Closed to most bots", "Bots without rules of their own may not even open the home page.")
        else -> VerdictCard(CheckLevel.GOOD, "Open to bots", if (blocked == 1) "One rule blocks part of the site." else "$blocked rules block parts of the site.")
    }
}

private fun robotsRows(answer: RobotsAnswer, file: RobotsFile?): List<Pair<String, String?>> {
    val rules = file?.groups.orEmpty().flatMap { it.rules }.filter { it.path.isNotEmpty() }
    return listOf(
        "Address" to answer.url,
        "Status" to statusText(answer.code),
        "Answered in" to "${answer.millis} ms",
        "Bots named" to file?.groups?.flatMap { it.agents }?.distinctBy { it.lowercase() }?.size?.toString(),
        "Blocking rules" to file?.let { "${rules.count { rule -> !rule.isAllow }}" },
        "Allowing rules" to file?.let { "${rules.count { rule -> rule.isAllow }}" },
        "Sitemaps" to file?.sitemaps?.size?.toString(),
        "Preferred host" to file?.host,
    )
}

// ─── Rules ──────────────────────────────────────────────────────────────────

@Composable
private fun RobotsRules(answer: RobotsAnswer, file: RobotsFile?) {
    InfoRowsCard("File", robotsRows(answer, file))
    if (file != null) {
        PathCheck(file)
        file.groups.forEach { GroupCard(it) }
        if (file.sitemaps.isNotEmpty()) SitemapLinks(file.sitemaps)
    }
    if (answer.text.isNotBlank()) RawTextCard("File text", answer.text)
}

/** Answers "may this bot open this page?" from the rules alone, without visiting the site. */
@Composable
private fun PathCheck(file: RobotsFile) {
    var path by rememberSaveable { mutableStateOf("/") }
    var bot by rememberSaveable { mutableStateOf("Googlebot") }
    val bots = remember(file) { (webBots.map { it.name } + file.groups.flatMap { it.agents }).filter { it != "*" }.distinctBy { it.lowercase() } }
    val decision = file.check(bot, pathOf(path))
    SectionCard(title = "Check a page") {
        AppTextField(
            value = path,
            onValueChange = { path = it.filterNot(Char::isWhitespace) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Path") },
            placeholder = { Text("/news/today.html") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        )
        ChipSelector(bots, bot, { bot = it })
        CheckRow(
            level = if (decision.isAllowed) CheckLevel.GOOD else CheckLevel.BAD,
            title = bot,
            detail = decision.reason(),
            status = decision.word(),
        )
    }
}

/** A full address is fine too; only its path counts. */
private fun pathOf(text: String): String {
    val url = if ("://" in text) text.toHttpUrlOrNull() else null
    return if (url != null) url.encodedPath + (url.encodedQuery?.let { "?$it" }.orEmpty()) else "/" + text.trimStart('/')
}

private fun RobotsDecision.word() = if (isAllowed) "Allowed" else "Blocked"

private fun RobotsDecision.reason(): String {
    val rule = rule
    return when {
        rule != null -> "${if (rule.isAllow) "Allow" else "Disallow"}: ${rule.path}"
        agent == null -> "The file has no rules for it"
        else -> "No rule matches"
    }
}

private const val FEW_RULES = 6

@Composable
private fun GroupCard(group: RobotsGroup) {
    var all by rememberSaveable { mutableStateOf(false) }
    val rules = group.rules
    SectionCard(title = group.agents.joinToString(", ") { if (it == "*") "All other bots" else it }) {
        Column {
            (if (all) rules else rules.take(FEW_RULES)).forEachIndexed { index, rule ->
                if (index > 0) RowDivider()
                val opens = rule.isAllow || rule.path.isEmpty()
                CheckRow(
                    level = if (opens) CheckLevel.GOOD else CheckLevel.BAD,
                    title = rule.path.ifEmpty { "Everything" },
                    detail = if (rule.isAllow) "Allow" else "Disallow",
                    status = if (opens) "Allowed" else "Blocked",
                )
            }
        }
        if (rules.isEmpty()) HintText("No rules, so everything is allowed.")
        group.crawlDelay?.let { HintText("Asks for a pause of $it s between visits.") }
        if (rules.size > FEW_RULES) {
            ActionButton(
                if (all) "Show fewer" else "Show all ${rules.size} rules",
                { all = !all },
                Modifier.fillMaxWidth(),
                ActionTone.SECONDARY,
            )
        }
    }
}

@Composable
private fun SitemapLinks(sitemaps: List<String>) {
    val open = LocalHostToolLauncher.current
    SectionTitle("Sitemaps")
    AppCard(Modifier.fillMaxWidth()) {
        sitemaps.take(50).forEach { url ->
            ListRow(url.substringAfter("://").substringAfter('/').ifEmpty { url }, onClick = { open(Screen.SitemapViewer, url) }, subtitle = url)
        }
    }
    if (sitemaps.size > 50) HintText("And ${sitemaps.size - 50} more in the file text.")
}

// ─── Live test ──────────────────────────────────────────────────────────────

private class VisitResult(
    val bot: String,
    val path: String,
    val visit: PageVisit,
    val decision: RobotsDecision?,
    val differences: List<String>,
    /** For sitemaps: what was in it, or why it isn't one. */
    val note: String? = null,
    val isValid: Boolean = true,
)

private enum class VisitFilter(val label: String) {
    ALL("All"), BLOCKED("Blocked by rules"), FAILED("Not reachable"), DIFFERENT("Different page");

    fun keeps(result: VisitResult) = when (this) {
        ALL -> true
        BLOCKED -> result.decision?.isAllowed == false
        FAILED -> !result.visit.isReachable || !result.isValid
        DIFFERENT -> result.differences.isNotEmpty()
    }
}

/** Settings and results of one site's test. Held by the page, so looking at the rules doesn't end it. */
private class VisitTest {
    var bots by mutableStateOf(webBots.toSet())
    var paths by mutableStateOf(listOf("/", "/api", "/admin"))
    var compare by mutableStateOf(true)
    var withSitemaps by mutableStateOf(true)
    val results = mutableStateListOf<VisitResult>()
    var done by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
}

@Composable
private fun LiveTest(answer: RobotsAnswer, file: RobotsFile, test: VisitTest, run: ToolRun) {
    val site = remember(answer) { answer.url.toHttpUrlOrNull() } ?: return
    var error by remember { mutableStateOf<String?>(null) }

    fun start() {
        error = when {
            test.bots.isEmpty() -> "Choose at least one bot."
            test.paths.isEmpty() -> "Choose at least one page."
            else -> null
        }
        if (error != null) return
        val chosen = webBots.filter { it in test.bots }
        val pages = test.paths
        val sitemaps = if (test.withSitemaps) file.sitemaps.take(10) else emptyList()
        val compares = test.compare
        test.results.clear()
        test.done = 0
        test.total = pages.size * (chosen.size + if (compares) 1 else 0) + sitemaps.size * chosen.size
        run.start {
            for (path in pages) {
                val url = site.resolve(path) ?: continue
                // One visit as a browser serves all bots: the page is the same for each comparison.
                val browser = if (compares) visitPage(url, null).also { test.done++ } else null
                for (bot in chosen) {
                    val visit = visitPage(url, bot)
                    test.results += VisitResult(bot.name, path, visit, file.check(bot.name, path), browser?.let { visitDifferences(visit, it) }.orEmpty())
                    test.done++
                }
            }
            for (address in sitemaps) {
                val url = address.toHttpUrlOrNull()
                val (note, isValid) = if (url == null) "Not a complete address" to false else sitemapNote(url)
                for (bot in chosen) {
                    if (url != null) {
                        val visit = visitPage(url, bot)
                        test.results += VisitResult(bot.name, url.encodedPath, visit, null, emptyList(), note, isValid)
                    }
                    test.done++
                }
            }
        }
    }

    SectionCard(title = "Visit as a bot") {
        HintText("Opens pages of the site under the name of each bot and shows what comes back.")
        ChipGroup("Bots", webBots, test.bots, { bot -> test.bots = if (bot in test.bots) test.bots - bot else test.bots + bot }) { it.name }
        PathChoice(file, test.paths) { test.paths = it }
        SwitchRow("Compare with a browser", test.compare, { test.compare = it }, subtitle = "Shows when a bot gets a different page")
        if (file.sitemaps.isNotEmpty()) SwitchRow("Check sitemaps too", test.withSitemaps, { test.withSitemaps = it })
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (run.isRunning) {
            RunButton("Start test", true, ::start, run::stop)
            ProgressBar(test.done.toFloat() / test.total.coerceAtLeast(1))
            HintText("${test.done} of ${test.total} visits")
        } else {
            ActionButton("Start test", ::start, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
    }
    if (test.results.isNotEmpty()) VisitResults(test.results)
}

private suspend fun sitemapNote(url: HttpUrl): Pair<String, Boolean> = try {
    val sitemap = loadSitemap(url).sitemap
    "${sitemap.entries.size} ${if (sitemap.isIndex) "sitemaps" else "pages"} listed" to true
} catch (e: CodecException) {
    e.message to false
} catch (e: IOException) {
    describeWebError(e) to false
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipGroup(title: String, options: List<T>, selected: Collection<T>, onToggle: (T) -> Unit, label: (T) -> String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { option -> AppFilterChip(option in selected, { onToggle(option) }, { Text(label(option)) }) }
        }
    }
}

@Composable
private fun PathChoice(file: RobotsFile, paths: List<String>, onChange: (List<String>) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    val fromRules = remember(file) { file.groups.flatMap { it.rules }.mapNotNull { robotsRuleAsPath(it.path) }.distinct() - commonPaths.toSet() }
    val fromSitemaps = remember(file) { file.sitemaps.mapNotNull { it.toHttpUrlOrNull()?.encodedPath }.distinct() - commonPaths.toSet() - fromRules.toSet() }
    val own = paths - commonPaths.toSet() - fromRules.toSet() - fromSitemaps.toSet()
    fun toggle(path: String) = onChange(if (path in paths) paths - path else paths + path)
    fun add() {
        if (typed.isBlank()) return
        val path = pathOf(typed)
        if (path !in paths) onChange(paths + path)
        typed = ""
    }
    ChipGroup("Pages", commonPaths + own, paths, ::toggle) { it }
    if (fromRules.isNotEmpty()) {
        ChipGroup("From the rules", (fromRules.take(10) + fromRules.filter { it in paths }).distinct(), paths, ::toggle) { it }
        if (fromRules.size > 10 && !paths.containsAll(fromRules)) {
            ActionButton("Add all ${fromRules.size} from the rules", { onChange((paths + fromRules).distinct()) }, Modifier.fillMaxWidth(), ActionTone.SECONDARY)
        }
    }
    if (fromSitemaps.isNotEmpty()) ChipGroup("Sitemap files", fromSitemaps.take(10), paths, ::toggle) { it }
    AppTextField(
        value = typed,
        onValueChange = { typed = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Another page") },
        placeholder = { Text("/custom/path") },
        trailingIcon = { IconButton(onClick = ::add) { Icon(Icons.Filled.Add, "Add page") } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { add() }),
    )
    if (paths.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HintText(countOf(paths.size, "page") + " chosen", Modifier.weight(1f))
            IconButton(onClick = { onChange(emptyList()) }) { Icon(Icons.Filled.Close, "Clear chosen pages", Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun VisitResults(results: List<VisitResult>) {
    var filter by rememberSaveable { mutableStateOf(VisitFilter.ALL) }
    val different = results.count(VisitFilter.DIFFERENT::keeps)
    val failed = results.count(VisitFilter.FAILED::keeps)
    val blocked = results.count(VisitFilter.BLOCKED::keeps)
    if (different > 0) {
        VerdictCard(CheckLevel.WARNING, "Bots are treated differently", "$different of ${results.size} visits got another page than a browser does.")
    } else {
        VerdictCard(
            if (failed == 0) CheckLevel.GOOD else CheckLevel.INFO,
            if (failed == 0) "Every page opened" else "${results.size - failed} of ${results.size} pages opened",
            if (blocked == 0) "The rules allow all of them." else "The rules ask bots to stay away from $blocked of them.",
        )
    }
    ChipSelector(VisitFilter.entries.filter { it == VisitFilter.ALL || results.any(it::keeps) }, filter, { filter = it }) { it.label }
    results.filter(filter::keeps).groupBy { it.path }.forEach { (path, visits) ->
        SectionCard(title = path) {
            Column {
                visits.forEachIndexed { index, result ->
                    if (index > 0) RowDivider()
                    VisitRow(result)
                }
            }
        }
    }
}

@Composable
private fun VisitRow(result: VisitResult) {
    val decision = result.decision
    val detail = listOfNotNull(
        if (result.visit.code == null) result.visit.status else "${result.visit.status}, ${result.visit.millis} ms",
        result.note,
        decision?.rule?.let { decision.reason() },
        result.differences.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Differs from a browser: "),
    ).joinToString("\n")
    val reached = result.visit.isReachable && result.isValid
    CheckRow(
        level = when {
            result.visit.code == null || !result.isValid -> CheckLevel.BAD
            result.differences.isNotEmpty() || !reached -> CheckLevel.WARNING
            decision?.isAllowed == false -> CheckLevel.INFO
            else -> CheckLevel.GOOD
        },
        title = result.bot,
        detail = detail,
        status = when {
            decision != null -> decision.word()
            reached -> "Valid"
            else -> "Not valid"
        },
    )
}
