package com.khorchika.app

import com.khorchika.app.data.Category
import com.khorchika.app.data.Fact
import com.khorchika.app.data.RecurringRule
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.occurrencesUntil
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/** [startGrace] is how many days in the first record may come for a period to count as fully recorded. */
enum class Range(val label: String, val unit: String, val startGrace: Long) {
    MONTH("Month", "month", 5), YEAR("Year", "year", 31), ALL("All time", "all time", 0);

    /** [ALL] depends on what was recorded, so [insights] works that one out. */
    fun spanOf(date: LocalDate): DateSpan = when (this) {
        ALL -> DateSpan(date, date)
        MONTH -> YearMonth.from(date).let { DateSpan(it.atDay(1), it.atEndOfMonth()) }
        YEAR -> DateSpan(date.withDayOfYear(1), LocalDate.of(date.year, 12, 31))
    }

    fun before(date: LocalDate): LocalDate = if (this == MONTH) date.minusMonths(1) else date.minusYears(1)
}

/** [slot] is the category's fixed chart colour, or null when it is drawn as part of "Other". */
data class CategoryShare(val category: Category, val amount: Long, val previous: Long, val slot: Int?)

data class BalancePoint(val date: LocalDate, val balance: Long)

data class Insights(
    val range: Range,
    val span: DateSpan,
    val totals: Totals,
    /** The period before, cut at the same day while this one is still running, so the two compare fairly. Zero when it wasn't fully recorded. */
    val previous: Totals,
    val isRunning: Boolean,
    val categories: List<CategoryShare>,
    /** Running total of spending per day, up to today. Only for months. */
    val spending: List<Long>,
    val previousSpending: List<Long>,
    /** Spent on each day of the month. Only for months. */
    val daily: List<Long>,
    /** The year's twelve months, or the six up to the month shown. */
    val months: List<MonthTotals>,
    /** All money in all accounts over time. */
    val money: List<BalancePoint>,
    /** Where spending is heading by the end of the month; null when it is too early to say. */
    val forecast: Long?,
    /** Income so far plus what is still expected; what [forecast] is measured against. */
    val expectedIncome: Long,
    /** Each category against its own usual. Only for months. */
    val trends: List<Trend>,
)

private const val COLOUR_SLOTS = 8
const val FORECAST_FROM_DAY = 5

private fun List<Fact>.totals() = Totals(filter { it.income }.sumOf { it.amount }, filter { !it.income }.sumOf { it.amount })
fun List<Fact>.within(from: LocalDate, to: LocalDate) = filter { it.epochDay in from.toEpochDay()..to.toEpochDay() }

/** [facts] is everything ever recorded; [moneyNow] is the balance of all accounts at the end of [today]. */
fun insights(
    range: Range,
    date: LocalDate,
    facts: List<Fact>,
    categories: List<Category>,
    rules: List<RecurringRule>,
    moneyNow: Long,
    today: LocalDate,
): Insights {
    val isAll = range == Range.ALL
    val span = if (isAll) {
        DateSpan(minOf(facts.firstOrNull()?.let { LocalDate.ofEpochDay(it.epochDay) } ?: today, today), today)
    } else {
        range.spanOf(date)
    }
    val isRunning = today in span.start..span.end
    val current = facts.within(span.start, span.end)
    val before = range.spanOf(range.before(span.start))
    // A period from before records began, or that they began partway through, would make any comparison wrong.
    val recorded = !isAll && facts.firstOrNull()?.let { it.epochDay <= before.start.plusDays(range.startGrace).toEpochDay() } ?: false
    val previous = if (!recorded) emptyList() else facts.within(before.start, if (isRunning) range.before(today) else before.end)

    // Slots follow spending over all time, so a category keeps its colour from one period to the next.
    val slots = facts.filter { !it.income }.groupBy { it.categoryId }.mapValues { (_, list) -> list.sumOf { it.amount } }
        .entries.sortedByDescending { it.value }.take(COLOUR_SLOTS).mapIndexed { slot, it -> it.key to slot }.toMap()
    val byId = categories.associateBy { it.id }
    val spentBefore = previous.filter { !it.income }.groupBy { it.categoryId }.mapValues { (_, list) -> list.sumOf { it.amount } }
    val shares = current.filter { !it.income }.groupBy { it.categoryId }.mapNotNull { (id, list) ->
        byId[id]?.let { CategoryShare(it, list.sumOf { f -> f.amount }, spentBefore[id] ?: 0, slots[id]) }
    }.sortedByDescending { it.amount }

    val totals = current.totals()
    val isMonth = range == Range.MONTH
    val daily = if (isMonth) current.perDay(span) else emptyList()
    val elapsed = if (isRunning) today.dayOfMonth else daily.size
    val month = YearMonth.from(span.end)
    return Insights(
        range = range,
        span = span,
        totals = totals,
        previous = previous.totals(),
        isRunning = isRunning,
        categories = shares,
        spending = if (span.start > today) emptyList() else daily.runningTotal().take(elapsed),
        previousSpending = if (isMonth) facts.within(before.start, before.end).perDay(before).runningTotal() else emptyList(),
        daily = daily,
        months = (if (isMonth) TREND_MONTHS else 12).let { count ->
            (count - 1 downTo 0).map { back ->
                val m = month.minusMonths(back.toLong())
                MonthTotals(m, facts.within(m.atDay(1), m.atEndOfMonth()).totals())
            }
        },
        money = moneyOverTime(facts, span, moneyNow, today),
        forecast = if (isMonth && isRunning && today.dayOfMonth >= FORECAST_FROM_DAY && today < span.end) {
            forecast(current, rules, span, today)
        } else {
            null
        },
        expectedIncome = totals.income + if (isMonth && isRunning) comingIncome(rules, span, today) else 0,
        trends = if (isMonth && span.start <= today) trends(facts, categories, month, today) else emptyList(),
    )
}

private fun comingIncome(rules: List<RecurringRule>, span: DateSpan, today: LocalDate): Long =
    rules.filter { it.active && it.kind == RuleKind.INCOME }.sumOf { rule ->
        rule.amount * rule.occurrencesUntil(span.end.toEpochDay()).count { rule.confirm || it > today.toEpochDay() }
    }

private fun List<Fact>.perDay(span: DateSpan): List<Long> {
    val byDay = filter { !it.income }.groupBy { it.epochDay }
    return (span.start.toEpochDay()..span.end.toEpochDay()).map { day -> byDay[day].orEmpty().sumOf { it.amount } }
}

private fun List<Long>.runningTotal(): List<Long> = runningFold(0L, Long::plus).drop(1)

/** Everyday spending carries on at its pace so far; bills are added as they are, not spread out. */
private fun forecast(current: List<Fact>, rules: List<RecurringRule>, span: DateSpan, today: LocalDate): Long {
    val spent = current.filter { !it.income }
    val everyday = spent.filter { !it.recurring && it.epochDay <= today.toEpochDay() }.sumOf { it.amount }
    val later = spent.filter { !it.recurring && it.epochDay > today.toEpochDay() }.sumOf { it.amount }
    val paidBills = spent.filter { it.recurring }.sumOf { it.amount }
    val comingBills = rules.filter { it.active && it.kind == RuleKind.EXPENSE }.sumOf { rule ->
        rule.amount * rule.occurrencesUntil(span.end.toEpochDay()).count { rule.confirm || it > today.toEpochDay() }
    }
    val daysLeft = ChronoUnit.DAYS.between(today, span.end)
    return paidBills + comingBills + everyday + maxOf(later, everyday * daysLeft / today.dayOfMonth)
}

/** Works back from what the accounts hold now. Empty before the first record. */
fun moneyOverTime(facts: List<Fact>, span: DateSpan, moneyNow: Long, today: LocalDate): List<BalancePoint> {
    val past = facts.filter { it.epochDay <= today.toEpochDay() }
    val first = past.firstOrNull()?.let { LocalDate.ofEpochDay(it.epochDay - 1) } ?: return emptyList()
    val from = maxOf(first, span.start)
    val to = minOf(today, span.end)
    if (from >= to) return emptyList()
    val step = if (ChronoUnit.DAYS.between(from, to) > 62) 7L else 1L
    val days = generateSequence(from) { it.plusDays(step) }.takeWhile { it < to }.toList() + to
    var next = past.size - 1
    var balance = moneyNow
    return days.asReversed().map { day ->
        while (next >= 0 && past[next].epochDay > day.toEpochDay()) {
            val fact = past[next--]
            balance -= if (fact.income) fact.amount else -fact.amount
        }
        BalancePoint(day, balance)
    }.asReversed()
}

/** An estimate shouldn't look exact: down to a whole 100, or 10 for small amounts. */
fun roughly(minor: Long): Long = if (minor >= 100_000) minor / 10_000 * 10_000 else minor / 1_000 * 1_000

enum class Tone { GOOD, BAD, NEUTRAL }

data class Finding(val tone: Tone, val text: String)

private val findingDay = DateTimeFormatter.ofPattern("d MMMM")
fun YearMonth.monthName() = month.getDisplayName(TextStyle.FULL, Locale.getDefault())

/** The few things most worth knowing about a period, in plain words. */
fun findings(data: Insights, currency: Currency, today: LocalDate = LocalDate.now()): List<Finding> = buildList {
    val (totals, previous) = data.totals to data.previous
    val unit = data.range.unit
    val sameTime = if (data.isRunning) "by this time last $unit" else "in the $unit before"
    if (totals.expense == 0L) return@buildList

    if (previous.expense > 0) {
        val percent = abs(totals.expense - previous.expense) * 100 / previous.expense
        add(
            when {
                percent < 3 -> Finding(Tone.NEUTRAL, "You've spent about the same as $sameTime")
                // "800% more" says less than the amount it started from.
                percent > 200 -> Finding(Tone.BAD, "You spent only ${currency.format(previous.expense)} $sameTime")
                totals.expense < previous.expense -> Finding(Tone.GOOD, "You've spent $percent% less than $sameTime")
                else -> Finding(Tone.BAD, "You've spent $percent% more than $sameTime")
            },
        )
    }
    data.forecast?.let { forecast ->
        val income = data.expectedIncome
        val end = data.span.end.format(findingDay)
        if (income > 0) {
            val kept = income - forecast
            add(
                if (kept >= 0) Finding(Tone.GOOD, "At this pace you'll have kept about ${currency.format(roughly(kept))} by $end")
                else Finding(Tone.BAD, "At this pace spending passes your income by about ${currency.format(roughly(-kept))} by $end"),
            )
        }
    }
    if (totals.income > 0) {
        val kept = totals.balance * 100 / totals.income
        add(
            if (totals.balance >= 0) Finding(Tone.GOOD, "You've kept $kept% of what you earned")
            else Finding(Tone.BAD, "You've spent ${currency.format(-totals.balance)} more than you earned"),
        )
    }
    if (previous.expense > 0) {
        val notable = previous.expense / 50
        val rise = data.categories.maxByOrNull { it.amount - it.previous }
        if (rise != null && rise.amount - rise.previous > notable) {
            add(Finding(Tone.BAD, "${rise.category.name} went up the most, by ${currency.format(rise.amount - rise.previous)}"))
        }
        val fall = data.categories.minByOrNull { it.amount - it.previous }
        if (fall != null && fall.previous - fall.amount > notable) {
            add(Finding(Tone.GOOD, "${fall.category.name} is down by ${currency.format(fall.previous - fall.amount)}"))
        }
    }
    if (data.range != Range.MONTH) {
        // A month still running would win "best" just by not being over.
        val used = data.months.filter { it.totals.expense > 0 && !(data.isRunning && it.month.atEndOfMonth() >= today) }
        if (used.size > 1) {
            val top = used.maxBy { it.totals.expense }
            val best = used.filter { it.totals.income > 0 }.maxByOrNull { it.totals.balance }?.takeIf { it.totals.balance > 0 }
            if (best != null) {
                add(Finding(Tone.GOOD, "${best.month.monthName()} was your best month for saving: you kept ${currency.format(best.totals.balance)}"))
            }
            add(Finding(Tone.NEUTRAL, "${top.month.monthName()} was the most expensive month, at ${currency.format(top.totals.expense)}"))
        }
    } else if (data.daily.count { it > 0 } > 2) {
        val top = data.daily.indices.maxBy { data.daily[it] }
        val day = data.span.start.plusDays(top.toLong())
        add(Finding(Tone.NEUTRAL, "${day.format(findingDay)} was the most expensive day, at ${currency.format(data.daily[top])}"))
    }
}.take(4)
