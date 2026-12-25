package cv.toolkit.screens

import cv.toolkit.data.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.random.Random

/** Case converter, counter, diff, lorem ipsum, typing test and notes. */
class TextToolsTest {
    // ─── Letter case ────────────────────────────────────────────────────────

    private fun convert(text: String, case: TextCase) = convertCase(text, case, Locale.ENGLISH)

    @Test
    fun changesTheCaseOfSentences() {
        assertEquals("The Quick Brown Fox Doesn't Stop", convert("the QUICK brown fox doesn't stop", TextCase.TITLE))
        assertEquals("Hello world. How are you? I am fine.", convert("HELLO WORLD. HOW ARE YOU? i AM FINE.", TextCase.SENTENCE))
        assertEquals("Fruit, e.g. apples, is fine.", convert("fruit, E.G. APPLES, is fine.", TextCase.SENTENCE))
        assertEquals("hElLo WoRlD", convert("Hello World", TextCase.ALTERNATING))
    }

    @Test
    fun changesTheCaseOfNames() {
        for (name in listOf("XMLHttpRequest", "xml_http request", "xml-http-request", "XML_HTTP_REQUEST")) {
            assertEquals("xmlHttpRequest", convert(name, TextCase.CAMEL))
            assertEquals("XmlHttpRequest", convert(name, TextCase.PASCAL))
            assertEquals("xml_http_request", convert(name, TextCase.SNAKE))
            assertEquals("xml-http-request", convert(name, TextCase.KEBAB))
            assertEquals("XML_HTTP_REQUEST", convert(name, TextCase.CONSTANT))
        }
        assertEquals("first_name\nlast_name", convert("First name\nlastName", TextCase.SNAKE))
    }

    // ─── Counting ───────────────────────────────────────────────────────────

    @Test
    fun countsWordsAndSentences() {
        val counts = textCounts("Hello world. It's 3.14!")
        assertEquals(4, counts.words)
        assertEquals(2, counts.sentences)
        assertEquals(23, counts.characters)
        assertEquals(20, counts.withoutSpaces)
        assertEquals(1, counts.lines)
        assertEquals(TextCounts(), textCounts(""))
    }

    @Test
    fun wordsAreNotSplitByTheirPunctuation() {
        assertEquals(listOf("A", "well-known", "trick", "isn't", "it"), wordsOf("A well-known trick – isn't it?"))
        assertEquals(4, wordsOf("你好世界").size)
        assertEquals(2, countSentences("Dr. Smith arrived. He sat down."))
        assertEquals("3 min 20 sec", minutesText(200))
    }

    // ─── Diff ───────────────────────────────────────────────────────────────

    private fun diff(old: String, new: String, ignoreCase: Boolean = false, ignoreSpaces: Boolean = false) =
        diffLines(linesOf(old), linesOf(new), ignoreCase, ignoreSpaces)

    private fun signs(rows: List<DiffRow>) = rows.joinToString("") {
        when (it.kind) {
            DiffKind.SAME -> "="
            DiffKind.REMOVED -> "-"
            DiffKind.ADDED -> "+"
        }
    }

    @Test
    fun findsTheShortestDifference() {
        val rows = diff("a\nb\nc", "a\nx\nc")
        assertEquals("=-+=", signs(rows))
        assertEquals(listOf(1, 2, null, 3), rows.map { it.oldLine })
        assertEquals(listOf(1, null, 2, 3), rows.map { it.newLine })
        assertEquals("", signs(diff("", "")))
        assertEquals("++", signs(diff("", "a\nb")))
        assertEquals("==", signs(diff("A  b\nc", "a B\nC", ignoreCase = true, ignoreSpaces = true)))
    }

    @Test
    fun differencesRebuildBothTexts() {
        val random = Random(7)
        repeat(300) {
            val old = List(random.nextInt(0, 30)) { "${random.nextInt(4)}" }
            val new = List(random.nextInt(0, 30)) { "${random.nextInt(4)}" }
            val rows = diffLines(old, new)
            assertEquals(old, rows.filter { it.kind != DiffKind.ADDED }.map { it.text })
            assertEquals(new, rows.filter { it.kind != DiffKind.REMOVED }.map { it.text })
        }
    }

    @Test(timeout = 20_000)
    fun longTextsAreQuick() {
        val old = List(50_000) { "line $it" }
        val new = old.mapIndexed { index, line -> if (index % 100 == 0) "changed $index" else line }
        assertEquals(500, diffLines(old, new).count { it.kind == DiffKind.ADDED })
    }

    // ─── Lorem ipsum ────────────────────────────────────────────────────────

    @Test
    fun makesAsMuchTextAsAsked() {
        assertEquals(3, loremIpsum(LoremUnit.PARAGRAPHS, 3, true, Random(1)).size)
        val words = loremIpsum(LoremUnit.WORDS, 40, true, Random(1)).single()
        assertEquals(40, words.split(" ").size)
        assertTrue(words.startsWith("Lorem ipsum dolor"))
        assertEquals("Lorem ipsum", loremIpsum(LoremUnit.WORDS, 2, true, Random(1)).single())
        assertEquals(5, countSentences(loremIpsum(LoremUnit.SENTENCES, 5, false, Random(1)).single()))
    }

    // ─── Typing test ────────────────────────────────────────────────────────

    @Test
    fun correctedMistakesStillCount() {
        val run = listOf("a", "ax", "a", "ab", "abc").fold(TypingRun("abc")) { state, typed -> state.typedTo(typed) }
        assertEquals(3, run.correct)
        assertEquals(1, run.misses)
        assertEquals(75, run.accuracy)
    }

    @Test
    fun everyCharacterOfAnEntryIsChecked() {
        val run = TypingRun("hello").typedTo("hxllo and more")
        assertEquals("hxllo", run.typed)
        assertEquals(4, run.hits)
        assertEquals(1, run.misses)
        assertEquals(100, TypingRun("a\nb").typedTo("a b").accuracy)
    }

    @Test
    fun speedCountsFiveCharactersAsAWord() {
        assertEquals(50, wordsPerMinute(250, 60_000))
        assertEquals(100, wordsPerMinute(250, 30_000))
        assertEquals(0, wordsPerMinute(5, 100))
    }

    @Test
    fun typingTextsHaveTheRightLength() {
        for (level in TypingLevel.entries) {
            val words = typingText(TypingMode.WORDS, level, Random(3)).split(" ")
            assertEquals(50, words.toSet().size)
            assertEquals(level.ordinal + 1, typingText(TypingMode.PARAGRAPHS, level, Random(3)).lines().size)
        }
        val all = easyWords + mediumWords + hardWords
        assertEquals(all.size, all.toSet().size)
        assertTrue((sentenceBank + paragraphBank).all { text -> text.isNotBlank() && text.all { it in ' '..'~' } })
    }

    // ─── Notes ──────────────────────────────────────────────────────────────

    private val shopping = Note(1, "Shopping", "Milk\nBread", updated = 10)
    private val untitled = Note(2, "", "\nCall the bank\nabout the card", updated = 30)
    private val pinned = Note(3, "Door code", "1234", updated = 5, pinned = true)

    @Test
    fun findsAndSortsNotes() {
        val notes = listOf(shopping, untitled, pinned)
        assertEquals(listOf(pinned, untitled, shopping), findNotes(notes, ""))
        assertEquals(listOf(shopping), findNotes(notes, "shop MILK"))
        assertEquals(emptyList<Note>(), findNotes(notes, "milk card"))
    }

    @Test
    fun notesWithoutTitleUseTheirFirstLine() {
        assertEquals("Shopping", headingOf(shopping))
        assertEquals("Milk Bread", previewOf(shopping))
        assertEquals("Call the bank", headingOf(untitled))
        assertEquals("about the card", previewOf(untitled))
        assertEquals("Untitled", headingOf(Note(4, " ", "", 0)))
    }
}
