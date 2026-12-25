package cv.toolkit.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.ui.components.SectionCard
import cv.toolkit.ui.components.Stat
import cv.toolkit.ui.components.StatGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ceil

@Composable
fun TextCounterScreen(navController: NavController) {
    var text by rememberTextInput()
    val counts by produceState(TextCounts(), text) {
        // Short texts count on every key; long ones wait for a pause in typing.
        if (text.length > 5000) delay(200)
        value = withContext(Dispatchers.Default) { textCounts(text) }
    }
    val details = detailRows(counts)

    ToolPage(
        stringResource(R.string.text_counter_title),
        { navController.popBackStack() },
        actions = {
            ShareResultAction(counts.characters > 0) {
                resultReport("Text count", listOf("Words" to number(counts.words), "Characters" to number(counts.characters)) + details)
            }
        },
    ) {
        SectionCard {
            PasteField(text, { text = it }, "Text", "Type or paste text here", minLines = 6, maxLines = 12)
        }
        StatGrid(
            listOf(
                Stat("Words", number(counts.words)),
                Stat("Characters", number(counts.characters)),
                Stat("Sentences", number(counts.sentences)),
                Stat("Paragraphs", number(counts.paragraphs)),
            ),
        )
        InfoRowsCard("Details", details)
    }
}

private fun detailRows(counts: TextCounts): List<Pair<String, String>> = listOf(
    "Characters without spaces" to number(counts.withoutSpaces),
    "Lines" to number(counts.lines),
    "Different words" to number(counts.differentWords),
    "Average word length" to if (counts.words == 0) "–" else String.format(Locale.US, "%.1f letters", counts.wordLength),
    "Reading time" to minutesText(counts.readingSeconds),
    "Speaking time" to minutesText(counts.speakingSeconds),
)

private fun number(value: Int) = String.format(Locale.US, "%,d", value)

/** "45 sec", "3 min 20 sec", "1 h 5 min". */
internal fun minutesText(seconds: Int): String = when {
    seconds == 0 -> "–"
    seconds < 60 -> "$seconds sec"
    seconds < 3600 -> "${seconds / 60} min" + if (seconds % 60 > 0) " ${seconds % 60} sec" else ""
    else -> "${seconds / 3600} h" + if (seconds % 3600 >= 60) " ${seconds % 3600 / 60} min" else ""
}

// ─── Counting ───────────────────────────────────────────────────────────────

internal data class TextCounts(
    val characters: Int = 0,
    val withoutSpaces: Int = 0,
    val words: Int = 0,
    val differentWords: Int = 0,
    val sentences: Int = 0,
    val paragraphs: Int = 0,
    val lines: Int = 0,
    val wordLength: Double = 0.0,
    val readingSeconds: Int = 0,
    val speakingSeconds: Int = 0,
)

private const val WORDS_READ_PER_MINUTE = 200.0
private const val WORDS_SPOKEN_PER_MINUTE = 130.0

// Chinese and Japanese are counted by character, and characters go by faster than words.
private const val SIGNS_READ_PER_MINUTE = 400.0
private const val SIGNS_SPOKEN_PER_MINUTE = 240.0

internal fun textCounts(text: String): TextCounts {
    if (text.isEmpty()) return TextCounts()
    val words = wordsOf(text)
    val signs = words.count { isSign(it.codePointAt(0)) }
    val spaced = words.size - signs
    val visible = visibleCharacters(text)
    return TextCounts(
        characters = visible.first,
        withoutSpaces = visible.second,
        words = words.size,
        differentWords = words.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }.size,
        sentences = countSentences(text),
        paragraphs = text.split(Regex("\\n[ \\t\\r]*\\n")).count { it.isNotBlank() },
        lines = text.count { it == '\n' } + 1,
        wordLength = if (words.isEmpty()) 0.0 else words.sumOf { word -> lettersIn(word) } / words.size.toDouble(),
        readingSeconds = ceil((spaced / WORDS_READ_PER_MINUTE + signs / SIGNS_READ_PER_MINUTE) * 60).toInt(),
        speakingSeconds = ceil((spaced / WORDS_SPOKEN_PER_MINUTE + signs / SIGNS_SPOKEN_PER_MINUTE) * 60).toInt(),
    )
}

/** Characters as people see them, with and without spaces: an emoji or é is one, however it is stored. */
private fun visibleCharacters(text: String): Pair<Int, Int> {
    val breaks = BreakIterator.getCharacterInstance(Locale.ROOT)
    breaks.setText(text)
    var all = 0
    var solid = 0
    var start = breaks.first()
    var end = breaks.next()
    while (end != BreakIterator.DONE) {
        all++
        if (!text[start].isWhitespace()) solid++
        start = end
        end = breaks.next()
    }
    return all to solid
}

/** Chinese characters and Japanese kana, which are written without spaces between words. */
private fun isSign(codePoint: Int): Boolean =
    Character.isIdeographic(codePoint) || codePoint in 0x3041..0x30FF && Character.isLetter(codePoint)

private fun lettersIn(word: String): Int {
    var count = 0
    var at = 0
    while (at < word.length) {
        val codePoint = word.codePointAt(at)
        if (Character.isLetterOrDigit(codePoint)) count++
        at += Character.charCount(codePoint)
    }
    return count
}

/**
 * Words without the punctuation around them. "well-known" and "don't" are one word each,
 * a lone dash is none, and every Chinese or Japanese character counts as one.
 */
internal fun wordsOf(text: String): List<String> {
    val words = ArrayList<String>()
    var start = -1
    var end = -1

    fun finish() {
        if (start >= 0) words += text.substring(start, end)
        start = -1
    }

    var at = 0
    while (at < text.length) {
        val codePoint = text.codePointAt(at)
        val next = at + Character.charCount(codePoint)
        when {
            isSign(codePoint) -> {
                finish()
                words += text.substring(at, next)
            }
            Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) -> finish()
            Character.isLetterOrDigit(codePoint) || (start >= 0 && Character.getType(codePoint) == Character.NON_SPACING_MARK.toInt()) -> {
                if (start < 0) start = at
                end = next
            }
        }
        at = next
    }
    finish()
    return words
}

private val abbreviations = setOf("mr", "mrs", "ms", "dr", "prof", "st", "vs", "e.g", "i.e", "fig")
private const val CLOSING_MARKS = "\"'”’)]»"

/** A sentence ends at . ! ? before a space, or at a blank line. The points in 3.14 and "e.g. this" don't count. */
internal fun countSentences(text: String): Int {
    var sentences = 0
    var hasWords = false
    var at = 0
    while (at < text.length) {
        val char = text[at]
        when {
            char in "。！？" -> {
                if (hasWords) sentences++
                hasWords = false
            }
            char in ".!?…" -> {
                var after = at + 1
                while (after < text.length && (text[after] in ".!?…" || text[after] in CLOSING_MARKS)) after++
                if (hasWords && endsSentence(text, at, after)) {
                    sentences++
                    hasWords = false
                }
                at = after - 1
            }
            char == '\n' && hasWords && blankLineAfter(text, at) -> {
                sentences++
                hasWords = false
            }
            char.isLetterOrDigit() || char.isSurrogate() -> hasWords = true
        }
        at++
    }
    return if (hasWords) sentences + 1 else sentences
}

/** True when the line after the break at [at] is empty. */
private fun blankLineAfter(text: String, at: Int): Boolean {
    var next = at + 1
    while (next < text.length && text[next] in " \t\r") next++
    return next < text.length && text[next] == '\n'
}

private fun endsSentence(text: String, mark: Int, after: Int): Boolean {
    if (after >= text.length) return true
    if (!text[after].isWhitespace()) return false
    if (text[mark] != '.' || after != mark + 1) return true
    var start = mark
    while (start > 0 && !text[start - 1].isWhitespace() && text[start - 1] != '(') start--
    val word = text.substring(start, mark).lowercase(Locale.ROOT)
    if (word in abbreviations) return false
    // "approx. five" goes on in lower case, so the point only shortened the word.
    var next = after
    while (next < text.length && text[next].isWhitespace()) next++
    return next >= text.length || !text[next].isLowerCase()
}
