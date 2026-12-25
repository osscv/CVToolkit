package cv.toolkit.device

import cv.toolkit.screens.CheckLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class SecurityAuditTest {
    private val now = 1_798_156_800_000 // 25 Dec 2026

    @Test
    fun patchAgeDecidesTheLevel() {
        assertEquals(CheckLevel.GOOD, patchFinding("2026-11-05", now).level)
        assertEquals(CheckLevel.WARNING, patchFinding("2026-06-05", now).level)
        assertEquals("6 months old", patchFinding("2026-06-05", now).status)
        assertEquals(CheckLevel.BAD, patchFinding("2025-01-05", now).level)
        assertEquals(CheckLevel.INFO, patchFinding("", now).level)
        assertEquals(CheckLevel.INFO, patchFinding(null, now).level)
    }

    @Test
    fun testKeysAloneAreNoProofOfRoot() {
        assertEquals(CheckLevel.WARNING, rootFinding(null, false, "test-keys").level)
        assertEquals(CheckLevel.BAD, rootFinding("/sbin/su", false, "release-keys").level)
        assertEquals(CheckLevel.BAD, rootFinding(null, true, "release-keys").level)
        assertEquals(CheckLevel.GOOD, rootFinding(null, false, "release-keys").level)
    }

    @Test
    fun unknownAnswersAreNotCounted() {
        val audit = SecurityAudit(listOf(encryptionFinding(null), encryptionFinding(3), encryptionFinding(0)))
        assertEquals(2, audit.judged)
        assertEquals(1, audit.passed)
        assertEquals(1, audit.problems)
    }
}
