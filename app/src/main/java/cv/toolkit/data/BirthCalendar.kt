package cv.toolkit.data

import com.google.gson.JsonParseException
import java.util.Locale

// ─── Days ───────────────────────────────────────────────────────────────────

/** A day in the calendar. (java.time needs Android 8, and the app supports 7.) */
data class CivilDay(val year: Int, val month: Int, val day: Int) {
    /** Days since 1 January 1970. */
    val epochDay: Int
        get() {
            // Counted in 400-year cycles of years that start in March, which puts the leap day last.
            val marchYear = if (month <= 2) year - 1 else year
            val cycle = marchYear.floorDiv(400)
            val yearOfCycle = marchYear - cycle * 400
            val dayOfYear = (153 * ((month + 9) % 12) + 2) / 5 + day - 1
            return cycle * 146_097 + yearOfCycle * 365 + yearOfCycle / 4 - yearOfCycle / 100 + dayOfYear - 719_468
        }

    /** 1 for Monday to 7 for Sunday. */
    val weekday: Int get() = (epochDay + 3).mod(7) + 1

    val dayOfYear: Int get() = epochDay - CivilDay(year, 1, 1).epochDay + 1

    val daysInYear: Int get() = if (isLeapYear(year)) 366 else 365

    /** Week number by ISO 8601, as printed in most calendars. The first week is the one with 4 January. */
    val isoWeek: Int
        get() {
            val week = (dayOfYear - weekday + 10) / 7
            return when {
                week < 1 -> CivilDay(year - 1, 12, 31).isoWeek
                week == 53 && CivilDay(year, 12, 31).weekday < 4 -> 1
                else -> week
            }
        }

    /** ISO text, "2000-03-12". */
    override fun toString(): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    companion object {
        fun parse(text: String): CivilDay? {
            val parts = text.take(10).split('-').map { it.toIntOrNull() ?: return null }
            if (parts.size != 3) return null
            val (year, month, day) = parts
            return if (month in 1..12 && day in 1..daysInMonth(year, month)) CivilDay(year, month, day) else null
        }

        fun ofEpochDay(epochDay: Int): CivilDay {
            val shifted = epochDay + 719_468
            val cycle = shifted.floorDiv(146_097)
            val dayOfCycle = shifted - cycle * 146_097
            val yearOfCycle = (dayOfCycle - dayOfCycle / 1_460 + dayOfCycle / 36_524 - dayOfCycle / 146_096) / 365
            val dayOfYear = dayOfCycle - (365 * yearOfCycle + yearOfCycle / 4 - yearOfCycle / 100)
            val marchMonth = (5 * dayOfYear + 2) / 153
            val month = if (marchMonth < 10) marchMonth + 3 else marchMonth - 9
            val year = yearOfCycle + cycle * 400 + if (month <= 2) 1 else 0
            return CivilDay(year, month, dayOfYear - (153 * marchMonth + 2) / 5 + 1)
        }
    }
}

fun isLeapYear(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

fun daysInMonth(year: Int, month: Int): Int = when (month) {
    2 -> if (isLeapYear(year)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

data class Age(val years: Int, val months: Int, val days: Int)

/** Age on [today], or null for someone not born yet. */
fun ageOn(today: CivilDay, born: CivilDay): Age? {
    if (born.epochDay > today.epochDay) return null
    val months = (today.year - born.year) * 12 + today.month - born.month - if (today.day < born.day) 1 else 0
    // The last monthly anniversary; someone born on the 31st has it on the last day of a shorter month.
    val index = born.year * 12 + born.month - 1 + months
    val year = index / 12
    val month = index % 12 + 1
    val anniversary = CivilDay(year, month, minOf(born.day, daysInMonth(year, month)))
    return Age(months / 12, months % 12, today.epochDay - anniversary.epochDay)
}

/** Days from [today] to the next birthday: 0 on the day itself. 29 February is kept on 1 March in other years. */
fun daysToBirthday(today: CivilDay, born: CivilDay): Int {
    fun birthdayIn(year: Int) =
        if (born.day > daysInMonth(year, born.month)) CivilDay(year, 3, 1) else CivilDay(year, born.month, born.day)
    val thisYear = birthdayIn(today.year).epochDay - today.epochDay
    return if (thisYear >= 0) thisYear else birthdayIn(today.year + 1).epochDay - today.epochDay
}

// ─── Births ─────────────────────────────────────────────────────────────────

/** Births in Malaysia for every single day of a period. */
class BirthCalendar(days: List<Pair<CivilDay, Int>>) {
    val first: CivilDay
    val last: CivilDay
    private val counts: IntArray

    init {
        if (days.isEmpty()) throw JsonParseException("No daily births")
        val byDay = days.associate { (day, births) -> day.epochDay to births }
        val from = byDay.keys.min()
        val to = byDay.keys.max()
        first = CivilDay.ofEpochDay(from)
        last = CivilDay.ofEpochDay(to)
        counts = IntArray(to - from + 1) { byDay[from + it] ?: MISSING }
    }

    /** Null for a day outside the data. */
    fun on(day: CivilDay): Int? = counts.getOrNull(day.epochDay - first.epochDay)?.takeIf { it != MISSING }

    /** Births on each day of [year] that has a figure. */
    fun inYear(year: Int): List<Int> {
        val from = CivilDay(year, 1, 1)
        return (0 until from.daysInYear).mapNotNull { on(CivilDay.ofEpochDay(from.epochDay + it)) }
    }

    /** The same day and month in every year that has it. */
    fun sameDay(month: Int, day: Int): List<Dated> = (first.year..last.year)
        .filter { day <= daysInMonth(it, month) }
        .mapNotNull { year ->
            val date = CivilDay(year, month, day)
            on(date)?.let { Dated(date.toString(), it.toDouble()) }
        }

    private companion object {
        const val MISSING = -1
    }
}
