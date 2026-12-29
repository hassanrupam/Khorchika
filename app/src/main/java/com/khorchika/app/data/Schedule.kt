package com.khorchika.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Frequency(val label: String, private val unit: ChronoUnit) {
    WEEKLY("Weekly", ChronoUnit.WEEKS),
    MONTHLY("Monthly", ChronoUnit.MONTHS),
    YEARLY("Yearly", ChronoUnit.YEARS);

    /**
     * First occurrence strictly after [day]. Always counted from [anchor], so a rule for the 31st
     * falls on 28 February and then returns to 31 March.
     */
    fun nextAfter(anchor: Long, day: Long): Long {
        val start = LocalDate.ofEpochDay(anchor)
        var n = unit.between(start, LocalDate.ofEpochDay(day)).coerceAtLeast(0)
        while (start.plus(n, unit).toEpochDay() <= day) n++
        return start.plus(n, unit).toEpochDay()
    }
}

/** Dates from [RecurringRule.nextDay] through [until] on which the rule still has to happen. */
fun RecurringRule.occurrencesUntil(until: Long): List<Long> {
    val last = minOf(until, endDay ?: until)
    return generateSequence(nextDay) { frequency.nextAfter(anchorDay, it) }.takeWhile { it <= last }.toList()
}

/** The rule once everything through [day] is settled; null leaves it where it is. */
fun RecurringRule.movedPast(day: Long?): RecurringRule {
    val moved = if (day == null) this else copy(nextDay = frequency.nextAfter(anchorDay, day))
    return moved.copy(active = !moved.isFinished)
}
