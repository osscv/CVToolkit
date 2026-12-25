package cv.toolkit.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CiphersTest {
    @Test
    fun caesarWrapsAndReverses() {
        assertEquals("DEF abc 1", caesarShift("ABC xyz 1", 3))
        assertEquals("Uryyb", caesarShift("Hello", 13))
        for (shift in -60..60) assertEquals("Hello, Zebra! 中", caesarShift(caesarShift("Hello, Zebra! 中", shift), -shift))
    }

    @Test
    fun rot47IsItsOwnReverse() {
        assertEquals("w6==@P", rot47("Hello!"))
        assertEquals("Hello! ~ 中", rot47(rot47("Hello! ~ 中")))
    }

    @Test
    fun morseRoundTripsTheWholeTable() {
        for ((char, code) in morseTable) {
            assertEquals(code, textToMorse(char.toString()).text)
            assertEquals(char.toString(), morseToText(code).text)
        }
        assertEquals("... --- ... / .... ..", textToMorse("sos  hi").text)
        assertEquals("SOS HI", morseToText("... --- ... / .... ..").text)
    }

    @Test
    fun morseReadsOtherWaysOfWritingIt() {
        assertEquals("SOS HI", morseToText("··· −−− •••   …. ..").text)
        assertEquals("SOS HI", morseToText("... --- ...\n.... ..").text)
        assertEquals("SOS", morseToText("...  —–− ...").text)
    }

    @Test
    fun morseNamesWhatItCannotConvert() {
        assertEquals(MorseResult(".-", listOf("中", "😀")), textToMorse("A中😀"))
        assertEquals(MorseResult("AB", listOf("........")), morseToText(".- ........ -..."))
        assertEquals(emptyList<String>(), textToMorse("“It’s”").skipped)
        assertEquals("..--..", textToMorse("?").text)
    }
}
