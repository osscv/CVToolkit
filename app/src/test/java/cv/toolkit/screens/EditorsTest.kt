package cv.toolkit.screens

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parts of the text and Markdown editors that work without a screen. */
class EditorsTest {
    private fun at(text: String, cursor: Int = text.length) = TextFieldValue(text, TextRange(cursor))

    private fun selected(text: String, from: Int = 0, to: Int = text.length) = TextFieldValue(text, TextRange(from, to))

    // ─── Files ──────────────────────────────────────────────────────────────

    private fun roundTrip(bytes: ByteArray): ByteArray {
        val read = decodeText(bytes)!!
        return encodeText(read.text, read.format).bytes
    }

    @Test
    fun savingKeepsEncodingAndLineBreaks() {
        val mark = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val windows = mark + "one\r\ntwo\r\n".toByteArray()
        assertEquals("one\ntwo\n", decodeText(windows)!!.text)
        assertArrayEquals(windows, roundTrip(windows))

        val latin = byteArrayOf('c'.code.toByte(), 0xE9.toByte())
        assertEquals("cé", decodeText(latin)!!.text)
        assertArrayEquals(latin, roundTrip(latin))

        val wide = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "héllo".toByteArray(Charsets.UTF_16LE)
        assertEquals("héllo", decodeText(wide)!!.text)
        assertArrayEquals(wide, roundTrip(wide))
    }

    @Test
    fun lettersTheOldEncodingLacksAreNotLost() {
        val format = decodeText(byteArrayOf(0xE9.toByte()))!!.format
        val saved = encodeText("é 中", format)
        assertEquals("é 中", String(saved.bytes))
        assertEquals(Charsets.UTF_8, saved.format.charset)
    }

    @Test
    fun picturesAreNotText() {
        assertNull(decodeText(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0)))
        assertEquals("", decodeText(ByteArray(0))!!.text)
    }

    // ─── Undo ───────────────────────────────────────────────────────────────

    @Test
    fun quickTypingIsOneStep() {
        val history = EditHistory()
        history.record(at(""), 0)
        history.record(at("a"), 100)
        history.record(at("ab"), 2000)
        assertEquals("ab", history.undo(at("abc"))?.text)
        assertEquals("", history.undo(at("ab"))?.text)
        assertFalse(history.canUndo)
        assertEquals("ab", history.redo(at(""))?.text)
        assertEquals("abc", history.redo(at("ab"))?.text)
        assertFalse(history.canRedo)
    }

    @Test
    fun aNewEditEndsRedoAndOldStepsAreDropped() {
        val history = EditHistory(maxSteps = 3)
        for (step in 0..5) history.record(at("$step"), step * 1000L)
        history.undo(at("6"))
        history.record(at("5"), 10_000)
        assertFalse(history.canRedo)
        assertEquals(listOf("5", "4", "3", null), List(4) { history.undo(at("x"))?.text })
    }

    // ─── Lines ──────────────────────────────────────────────────────────────

    @Test
    fun findsLines() {
        val starts = lineStarts("a\n\nbc")
        assertArrayEquals(intArrayOf(0, 2, 3), starts)
        assertEquals(listOf(0, 0, 1, 2, 2, 2), (0..5).map { lineAt(starts, it) })
    }

    @Test
    fun newLinesContinueTheOneBefore() {
        assertEquals(at("  a\n  "), continued(at("  a"), at("  a\n")))
        assertEquals(at("- a\n- "), continued(at("- a"), at("- a\n"), lists = true))
        assertEquals(at("9. a\n10. "), continued(at("9. a"), at("9. a\n"), lists = true))
        assertEquals(at("- [x] a\n- [ ] "), continued(at("- [x] a"), at("- [x] a\n"), lists = true))
        assertEquals("Enter in an empty item ends the list", at("- a\n"), continued(at("- a\n- "), at("- a\n- \n"), lists = true))
        assertEquals("Pasted text stays as it is", at("  a\nb\n"), continued(at("  a"), at("  a\nb\n")))
    }

    // ─── Find and replace ───────────────────────────────────────────────────

    @Test
    fun goesRoundTheMatches() {
        val found = findMatches("one two One", "one", ignoreCase = true)
        assertArrayEquals(intArrayOf(0, 8), found.starts)
        assertEquals(8, found.next(3))
        assertEquals(0, found.next(9))
        assertEquals(8, found.previous(0))
        assertNull(findMatches("one", "", ignoreCase = true).next(0))
        assertEquals(1, findMatches("one two One", "one", ignoreCase = false).starts.size)
    }

    @Test
    fun replacementsAreTakenLiterally() {
        val document = TextDocument()
        document.edit(at("price 5, 5"))
        document.search.query = "5"
        document.search.replacement = "\$1\\"
        assertEquals(2, document.search.replaceAll())
        assertEquals("price \$1\\, \$1\\", document.text)
        document.undo()
        assertEquals("price 5, 5", document.text)
    }

    @Test
    fun replaceMovesOnToTheNextMatch() {
        val document = TextDocument()
        document.edit(at("a b a", 0))
        document.search.query = "a"
        document.search.replacement = "xa"
        assertEquals("Nothing is replaced before a match is selected", 0, document.search.replace())
        assertEquals("a b a", document.text)
        assertEquals(5, document.search.replace())
        assertEquals("xa b a", document.text)
    }

    @Test
    fun knowsWhetherThereIsSomethingToSave() {
        val document = TextDocument()
        assertFalse(document.modified)
        document.edit(at("a"))
        assertTrue(document.modified)
        document.undo()
        assertFalse(document.modified)
    }

    // ─── Markdown buttons ───────────────────────────────────────────────────

    @Test
    fun stylesCanBeTakenBack() {
        val bold = selected("word").withMark("**")
        assertEquals(selected("**word**", 2, 6), bold)
        assertEquals(selected("word"), bold.withMark("**"))
        assertEquals("***word***", bold.withMark("*").text)
        assertEquals("**word**", bold.withMark("*").withMark("*").text)
        assertEquals(selected("word"), selected("**word**").withMark("**"))
        assertEquals(TextFieldValue("``", TextRange(1)), at("").withMark("`"))
    }

    @Test
    fun listsCoverTheSelectedLines() {
        val bullets = selected("a\nb").withLineMark(LineMark.BULLET)
        assertEquals("- a\n- b", bullets.text)
        val numbers = bullets.withLineMark(LineMark.NUMBER)
        assertEquals("1. a\n2. b", numbers.text)
        assertEquals("a\nb", numbers.withLineMark(LineMark.NUMBER).text)
        assertEquals("a\n> b", at("a\nb").withLineMark(LineMark.QUOTE).text)
        assertEquals(at("- "), at("").withLineMark(LineMark.BULLET))
    }

    @Test
    fun headingsReplaceEachOther() {
        assertEquals("## Title", at("# Title").withHeading(2).text)
        assertEquals("Title", at("## Title").withHeading(2).text)
    }

    @Test
    fun blocksGetEmptyLinesAroundThem() {
        assertEquals(TextFieldValue("a\n\n---\n", TextRange(6)), at("a").withBlock("---"))
        assertEquals("a\n\n---\n\nb", at("a\nb", 1).withBlock("---").text)
        assertEquals("```\ncode\n```\n", selected("code").withCodeBlock().text)
        assertEquals(selected("[site](https://)", 7, 15), selected("site").withAddress(picture = false))
        assertEquals(selected("[text](https://a.b)", 1, 5), selected("https://a.b").withAddress(picture = false))
    }
}
