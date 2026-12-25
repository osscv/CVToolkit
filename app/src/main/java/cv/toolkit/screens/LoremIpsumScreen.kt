package cv.toolkit.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.ActionButton
import cv.toolkit.ui.components.CopyButton
import cv.toolkit.ui.components.PillTabs
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

private const val CLASSIC_OPENING =
    "Lorem ipsum dolor sit amet, consectetur adipiscing elit, sed do eiusmod tempor incididunt ut labore et dolore magna aliqua."

private val LOREM_WORDS = listOf(
    // Classic Lorem Ipsum paragraph words
    "lorem", "ipsum", "dolor", "sit", "amet", "consectetur", "adipiscing", "elit",
    "sed", "do", "eiusmod", "tempor", "incididunt", "ut", "labore", "et", "dolore",
    "magna", "aliqua", "enim", "ad", "minim", "veniam", "quis", "nostrud",
    "exercitation", "ullamco", "laboris", "nisi", "aliquip", "ex", "ea", "commodo",
    "consequat", "duis", "aute", "irure", "in", "reprehenderit", "voluptate",
    "velit", "esse", "cillum", "fugiat", "nulla", "pariatur", "excepteur", "sint",
    "occaecat", "cupidatat", "non", "proident", "sunt", "culpa", "qui", "officia",
    "deserunt", "mollit", "anim", "id", "est", "laborum",
    // Additional Latin-esque words for variety
    "ac", "accumsan", "aliquet", "ante", "arcu", "at", "auctor", "augue",
    "bibendum", "blandit", "condimentum", "congue", "convallis",
    "cras", "curabitur", "cursus", "dapibus", "diam", "dictum", "dignissim",
    "donec", "efficitur", "egestas", "eleifend", "elementum", "euismod",
    "facilisi", "facilisis", "fames", "faucibus", "felis", "fermentum",
    "feugiat", "finibus", "fringilla", "fusce", "gravida", "habitant",
    "habitasse", "hac", "hendrerit", "iaculis", "imperdiet", "integer",
    "interdum", "justo", "lacinia", "lacus", "laoreet", "lectus", "leo",
    "libero", "ligula", "lobortis", "luctus", "maecenas", "massa",
    "mattis", "mauris", "maximus", "metus", "mi", "molestie", "morbi",
    "nam", "nec", "neque", "nibh", "nisl", "nullam", "nunc", "odio",
    "orci", "ornare", "pellentesque", "pharetra", "placerat", "platea",
    "porta", "porttitor", "posuere", "potenti", "praesent", "pretium",
    "primis", "proin", "pulvinar", "purus", "quam", "quisque", "rhoncus",
    "risus", "rutrum", "sagittis", "sapien", "scelerisque", "semper",
    "senectus", "sodales", "sollicitudin", "suscipit", "suspendisse",
    "tellus", "tempus", "tincidunt", "tortor", "tristique", "turpis",
    "ultrices", "ultricies", "urna", "varius", "vehicula", "vel",
    "vestibulum", "vitae", "vivamus", "viverra", "volutpat", "vulputate"
)

internal enum class LoremUnit(val label: String, val one: String) {
    PARAGRAPHS("Paragraphs", "paragraph"),
    SENTENCES("Sentences", "sentence"),
    WORDS("Words", "word"),
}

private const val MAX_LOREM = 999

@Composable
fun LoremIpsumScreen(navController: NavController) {
    val focus = LocalFocusManager.current
    var unit by rememberSaveable { mutableStateOf(LoremUnit.PARAGRAPHS) }
    var countInput by rememberSaveable { mutableStateOf("3") }
    var classicStart by rememberSaveable { mutableStateOf(true) }
    var checked by rememberSaveable { mutableStateOf(false) }
    // The text is made again from its seed, so a long one never has to be saved.
    var seed by rememberSaveable { mutableIntStateOf(Random.nextInt()) }
    var count by rememberSaveable { mutableIntStateOf(3) }
    var paragraphs by remember { mutableStateOf(emptyList<String>()) }

    LaunchedEffect(seed, unit, count, classicStart) {
        paragraphs = withContext(Dispatchers.Default) { loremIpsum(unit, count, classicStart, Random(seed)) }
    }

    fun generate() {
        checked = true
        count = countIn(countInput, MAX_LOREM) ?: return
        focus.clearFocus()
        seed = Random.nextInt()
    }

    ListPage(
        stringResource(R.string.lorem_ipsum_title),
        { navController.popBackStack() },
        actions = { ShareResultAction(paragraphs.isNotEmpty()) { paragraphs.joinToString("\n\n") } },
    ) {
        section("input") {
            SectionCard {
                PillTabs(LoremUnit.entries, unit, { unit = it }) { it.label }
                CountField("How many ${unit.label.lowercase(Locale.ROOT)}", countInput, MAX_LOREM, checked, ::generate) { countInput = it }
                SwitchRow("Start with “Lorem ipsum dolor sit amet”", classicStart, { classicStart = it })
                ActionButton("Generate", ::generate, Modifier.fillMaxWidth())
            }
        }
        if (paragraphs.isNotEmpty()) {
            // Paragraphs are separate rows: 999 of them in one text would freeze the page.
            cardRows("text", paragraphs.withIndex().toList(), { it.index }, header = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(countOf(count, unit.one), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    CopyButton(paragraphs.joinToString("\n\n"), Modifier.offset(x = 12.dp), description = "Copy text")
                }
            }) { (_, paragraph) ->
                SelectionContainer {
                    Text(paragraph, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** The text as a list of paragraphs. The same [random] seed gives the same text. */
internal fun loremIpsum(unit: LoremUnit, count: Int, classicStart: Boolean, random: Random): List<String> {
    fun words(amount: Int): List<String> {
        val words = ArrayList<String>(amount)
        while (words.size < amount) {
            val word = LOREM_WORDS.random(random)
            // The same word twice in a row looks like a mistake.
            if (word != words.lastOrNull()) words.add(word)
        }
        return words
    }

    fun sentence(first: Boolean) =
        if (first && classicStart) CLASSIC_OPENING
        else words(random.nextInt(5, 16)).joinToString(" ").replaceFirstChar { it.uppercase(Locale.ROOT) } + "."

    return when (unit) {
        LoremUnit.PARAGRAPHS -> List(count) { index ->
            List(random.nextInt(4, 9)) { sentence(first = index == 0 && it == 0) }.joinToString(" ")
        }
        LoremUnit.SENTENCES -> listOf(List(count) { sentence(first = it == 0) }.joinToString(" "))
        LoremUnit.WORDS -> {
            val opening = if (classicStart) CLASSIC_OPENING.removeSuffix(".").split(" ").take(count) else emptyList()
            listOf((opening + words(count - opening.size)).joinToString(" "))
        }
    }
}
