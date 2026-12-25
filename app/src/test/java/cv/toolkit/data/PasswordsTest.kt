package cv.toolkit.data

import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordsTest {
    private val random = SecureRandom()

    @Test
    fun everyChosenKindIsAlwaysPresent() {
        val all = PasswordSet.entries.toSet()
        repeat(500) {
            val password = generatePassword(4, all, excludeLookalikes = true, random)
            assertEquals(4, password.length)
            for (set in all) assertTrue("$password has no ${set.label}", password.any { it in set.characters })
            assertTrue(password.none { it in LOOKALIKE_CHARACTERS })
        }
    }

    @Test
    fun onlyChosenKindsAreUsed() {
        repeat(100) {
            assertTrue(generatePassword(64, setOf(PasswordSet.DIGITS), excludeLookalikes = false, random).all { it in '0'..'9' })
        }
    }

    @Test
    fun knownPatternsAreWeak() {
        assertEquals(PasswordRating.VERY_WEAK, analyzePassword("password123").rating)
        assertEquals(PasswordRating.VERY_WEAK, analyzePassword("P@ssw0rd").rating)
        assertTrue(analyzePassword("Dragon2024").rating <= PasswordRating.WEAK)
        assertTrue(analyzePassword("aaaaaaaaaaaa").rating <= PasswordRating.WEAK)
        assertTrue(analyzePassword("qwertyuiop[]").hasSequence)
        assertTrue(analyzePassword("x9876z").hasSequence)
        assertTrue(analyzePassword("abbbbc").hasRepeats)
    }

    @Test
    fun randomPasswordsAreStrong() {
        assertTrue(analyzePassword("vT9#mQ2x!Lw8Zr5@").rating >= PasswordRating.STRONG)
    }

    @Test
    fun countsWholeCharacters() {
        val report = analyzePassword("aB1 😀中")
        assertEquals(6, report.length)
        assertEquals(1, report.upper)
        assertEquals(1, report.lower)
        assertEquals(1, report.digits)
        assertEquals(1, report.spaces)
        assertEquals(2, report.symbols)
    }

    @Test
    fun crackTimeReadsNaturally() {
        assertEquals("less than a second", crackTimeText(0.0))
        assertEquals("about 1 minute", crackTimeText(61.0))
        assertEquals("about 3 hours", crackTimeText(3 * 3600.0))
        assertEquals("about 2 thousand years", crackTimeText(2_000 * 31_557_600.0))
        assertEquals("over a billion years", crackTimeText(Double.POSITIVE_INFINITY))
    }
}
