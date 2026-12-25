package cv.toolkit.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone
import java.util.UUID

/** Dates, timestamps, zones, UUIDs, stopwatch and Pomodoro timer. */
class TimeToolsTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val hour = 3_600_000L

    private fun day(year: Int, month: Int, day: Int) = epochDay(Ymd(year, month, day))

    // ─── Calendar days ──────────────────────────────────────────────────────

    @Test
    fun daysAndDatesMatch() {
        assertEquals(0L, day(1970, 1, 1))
        assertEquals(11017L, day(2000, 3, 1))
        for (epochDay in -200_000L..200_000L step 97) assertEquals(epochDay, epochDay(dateOf(epochDay)))
        assertEquals(4, isoWeekday(0))
        assertEquals(5, isoWeekday(day(2026, 12, 25)))
    }

    @Test
    fun monthsEndOnTheirLastDay() {
        assertEquals(day(2026, 2, 28), plusMonths(day(2026, 1, 31), 1))
        assertEquals(day(2024, 2, 29), plusMonths(day(2024, 3, 31), -1))
        assertEquals(DateSpan(0, 1, 1), spanBetween(day(2024, 1, 31), day(2024, 3, 1)))
        assertEquals(DateSpan(0, 11, 30), spanBetween(day(2000, 2, 29), day(2001, 2, 28)))
        assertEquals(DateSpan(26, 0, 0), spanBetween(day(2000, 12, 25), day(2026, 12, 25)))
    }

    @Test
    fun countsWorkdays() {
        assertEquals(5L, workdaysBetween(day(2026, 12, 21), day(2026, 12, 28)))
        assertEquals(1L, workdaysBetween(day(2026, 12, 25), day(2026, 12, 28)))
        assertEquals(0L, workdaysBetween(day(2026, 12, 26), day(2026, 12, 28)))
    }

    @Test
    fun birthdaysOnLeapDaysComeEveryYear() {
        assertEquals(day(2026, 3, 1), nextBirthday(day(2000, 2, 29), day(2026, 1, 1)))
        assertEquals(day(2028, 2, 29), nextBirthday(day(2000, 2, 29), day(2027, 3, 2)))
        assertEquals(day(2026, 12, 25), nextBirthday(day(1990, 12, 25), day(2026, 12, 25)))
        assertEquals(day(2027, 12, 24), nextBirthday(day(1990, 12, 24), day(2026, 12, 25)))
    }

    @Test
    fun addsAndSubtractsTime() {
        assertEquals(day(2026, 2, 28), shiftDate(day(2026, 1, 31), 0, 1, 0, 0, subtract = false))
        assertEquals(day(2025, 12, 17), shiftDate(day(2026, 12, 25), 1, 0, 1, 1, subtract = true))
        assertNull(shiftDate(day(2026, 1, 1), 9000, 0, 0, 0, subtract = false))
        assertEquals("1 year, 2 months", spanText(DateSpan(1, 2, 0)))
        assertEquals("0 days", spanText(DateSpan(0, 0, 0)))
    }

    // ─── Timestamps ─────────────────────────────────────────────────────────

    @Test
    fun tellsSecondsFromMilliseconds() {
        val moment = 1_700_000_000_000L
        assertEquals(ReadTimestamp(moment, "seconds"), readTimestamp("1700000000", inMillis = false))
        assertEquals(ReadTimestamp(moment, "milliseconds"), readTimestamp("1700000000000", inMillis = false))
        assertEquals(ReadTimestamp(1_700_000_000L, "milliseconds"), readTimestamp("1700000000", inMillis = true))
        assertEquals(ReadTimestamp(moment, "microseconds"), readTimestamp("1700000000000000", inMillis = false))
        assertEquals(ReadTimestamp(moment, "nanoseconds"), readTimestamp("1700000000000000000", inMillis = true))
        assertEquals(-1000L, readTimestamp("-1", inMillis = false)?.millis)
        assertNull(readTimestamp("yesterday", inMillis = false))
    }

    @Test
    fun readsDatesInSeveralFormats() {
        val christmas = day(2026, 12, 25) * 24 * hour
        for (text in listOf("2026-12-25", "2026/12/25", "25-12-2026", "12/25/2026", "25/12/2026")) assertEquals(text, christmas, parseDateText(text, utc))
        assertEquals(christmas + 10 * hour + hour / 2, parseDateText("2026-12-25T10:30:00Z", TimeZone.getTimeZone("Asia/Tokyo")))
        assertEquals(christmas + 2 * hour + hour / 2, parseDateText("2026-12-25 10:30 +08:00", utc))
        assertEquals(christmas + hour / 2, parseDateText("2026-12-25 12:30 AM", utc))
        assertEquals(christmas - 8 * hour, parseDateText("2026-12-25", TimeZone.getTimeZone("Asia/Kuala_Lumpur")))
        assertNull(parseDateText("2026-02-30", utc))
        assertNull(parseDateText("2026-12-25 25:00", utc))
    }

    // ─── World time ─────────────────────────────────────────────────────────

    @Test
    fun describesTimeDifferences() {
        assertEquals("Same time as you", zoneDifference(0))
        assertEquals("5 h 30 min ahead", zoneDifference((5.5 * hour).toInt()))
        assertEquals("1 h behind", zoneDifference(-hour.toInt()))
        assertEquals("UTC+5:45", utcOffset((5.75 * hour).toInt()))
        assertEquals("UTC", utcOffset(0))
    }

    @Test
    fun findsCitiesByNameOrCountry() {
        val zones = listOf("Asia/Kathmandu", "Asia/Tokyo", "Etc/UTC", "America/Argentina/Buenos_Aires")
        assertEquals(listOf("Kathmandu"), findCities("kathmandu", zones).map { it.city })
        assertEquals(listOf("Tokyo"), findCities("Japan", zones).map { it.city })
        assertEquals("America, Argentina", findCities("buenos aires", zones).single().country)
    }

    // ─── UUID ───────────────────────────────────────────────────────────────

    @Test
    fun uuidsFollowTheStandard() {
        val dns = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8")
        assertEquals("2ed6657d-e927-568b-95e1-2665a8aea6a2", uuidV5(dns, "www.example.com").toString())

        val byTime = uuidV1(1_700_000_000_000L, 3, 0x1234, 0x0123456789ABL)
        assertEquals(1, byTime.version())
        assertEquals(2, byTime.variant())
        assertEquals(0x01B21DD213814000L + 1_700_000_000_000L * 10_000 + 3, byTime.timestamp())
        assertEquals(0x1234, byTime.clockSequence())
        assertEquals(0x0123456789ABL, byTime.node())

        val ordered = uuidV7(1_700_000_000_000L, -1, -1)
        assertEquals(7, ordered.version())
        assertEquals(2, ordered.variant())
        assertEquals(1_700_000_000_000L, ordered.mostSignificantBits ushr 16)
    }

    @Test
    fun uuidStylesAreApplied() {
        val uuid = "2ed6657d-e927-568b-95e1-2665a8aea6a2"
        assertEquals("2ED6657D-E927-568B-95E1-2665A8AEA6A2", styledUuid(uuid, uppercase = true, noDashes = false))
        assertEquals("2ed6657de927568b95e12665a8aea6a2", styledUuid(uuid.uppercase(), uppercase = false, noDashes = true))
    }

    // ─── Stopwatch and timer ────────────────────────────────────────────────

    @Test
    fun stopwatchAddsUpItsRuns() {
        val paused = StopwatchState().started(1000).lapped(3000).paused(5000)
        assertEquals(4000L, paused.elapsed(999_999))
        val again = paused.started(10_000).lapped(11_000)
        assertEquals(6000L, again.elapsed(12_000))
        assertEquals(listOf(2000L, 3000L), listOf(again.lapTime(0), again.lapTime(1)))
        assertEquals("02:05.37", stopwatchText(125_379))
        assertEquals("1:02:05.37", stopwatchText(3_725_370))
    }

    @Test
    fun timerKeepsTimeWhileTheAppIsClosed() {
        val plan = PomodoroPlan()
        val focus = PomodoroState.of(PomodoroPhase.FOCUS, plan).started(0)
        assertEquals(1000L, focus.remaining(25 * 60_000L - 1000))
        assertEquals(focus, focus.caughtUp(25 * 60_000L - 1, plan))

        val rest = focus.caughtUp(60 * 60_000L, plan)
        assertEquals(PomodoroPhase.SHORT_BREAK, rest.phase)
        assertFalse(rest.running)
        assertEquals(1, rest.done)

        val automatic = plan.copy(startNext = true)
        val going = focus.caughtUp(26 * 60_000L, automatic)
        assertEquals(PomodoroPhase.SHORT_BREAK, going.phase)
        assertEquals(4 * 60_000L, going.remaining(26 * 60_000L))
        assertEquals(PomodoroPhase.FOCUS, focus.caughtUp(31 * 60_000L, automatic).phase)
    }

    @Test
    fun longBreakComesAfterTheLastRound() {
        val plan = PomodoroPlan(rounds = 2)
        var state = PomodoroState.of(PomodoroPhase.FOCUS, plan)
        val phases = List(4) {
            state = state.next(plan)
            state.phase
        }
        assertEquals(listOf(PomodoroPhase.SHORT_BREAK, PomodoroPhase.FOCUS, PomodoroPhase.LONG_BREAK, PomodoroPhase.FOCUS), phases)
        assertEquals(0, state.done)
    }

    @Test
    fun pausingKeepsTheTimeLeft() {
        val plan = PomodoroPlan()
        val paused = PomodoroState.of(PomodoroPhase.FOCUS, plan).started(0).paused(60_000)
        assertEquals(24 * 60_000L, paused.remaining(999_999_999))
        assertTrue(paused.reset(plan).untouched)
        assertEquals("25:00", countdownText(25 * 60_000L))
        assertEquals("00:01", countdownText(1))
        assertEquals("00:00", countdownText(0))
    }
}
