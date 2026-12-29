package com.khorchika.app

import com.khorchika.app.data.Category
import com.khorchika.app.data.EntryWithCategory
import com.khorchika.app.data.Frequency
import com.khorchika.app.data.RecurringRule
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.RuleWithDetails
import com.khorchika.app.data.TxType
import com.khorchika.app.data.occurrencesUntil
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

data class DateSpan(val start: LocalDate, val end: LocalDate)

enum class BudgetPeriod(val label: String) {
    WEEK("Weekly"), MONTH("Monthly");

    /** The week or month containing [date]. */
    fun spanOf(date: LocalDate, weekStart: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek): DateSpan =
        when (this) {
            WEEK -> date.with(TemporalAdjusters.previousOrSame(weekStart)).let { DateSpan(it, it.plusDays(6)) }
            MONTH -> YearMonth.from(date).let { DateSpan(it.atDay(1), it.atEndOfMonth()) }
        }
}

fun Category.budget(period: BudgetPeriod): Long? = if (period == BudgetPeriod.WEEK) weeklyBudget else monthlyBudget

fun Category.withBudget(period: BudgetPeriod, amount: Long?): Category =
    if (period == BudgetPeriod.WEEK) copy(weeklyBudget = amount) else copy(monthlyBudget = amount)

/**
 * All budgets of one period together. [upcoming] is recurring spending in budgeted categories
 * that is still to come before the period ends; [daysLeft] includes today. [projected] is where spending
 * ends up if it goes on as it has, or null when it is too early to say.
 */
data class BudgetStatus(val budget: Long, val spent: Long, val upcoming: Long, val daysLeft: Int, val projected: Long?) {
    val left: Long get() = budget - spent
}

/** Null when no category has a budget for [period]. */
fun budgetStatus(
    categories: List<Category>,
    period: BudgetPeriod,
    span: DateSpan,
    entries: List<EntryWithCategory>,
    rules: List<RecurringRule>,
    today: LocalDate,
): BudgetStatus? {
    val budgets = categories.filter { it.type == TxType.EXPENSE }.mapNotNull { c -> c.budget(period)?.let { c.id to it } }.toMap()
    if (budgets.isEmpty()) return null
    val from = maxOf(today.plusDays(1), span.start).toEpochDay()
    val counted = entries.filter { it.date in span.start..span.end && it.category.id in budgets }
    val spent = counted.sumOf { it.entry.amount }
    val upcoming = rules.filter { it.active && it.kind == RuleKind.EXPENSE && it.categoryId in budgets }.sumOf { rule ->
            // A bill that is due but not confirmed as paid still has to come out of this budget.
            val unpaid = rule.confirm && today in span.start..span.end
            rule.amount * rule.occurrencesUntil(span.end.toEpochDay()).count { it >= from || unpaid }
        }
    val daysLeft = (ChronoUnit.DAYS.between(maxOf(today, span.start), span.end) + 1).coerceAtLeast(0).toInt()
    val gone = ChronoUnit.DAYS.between(span.start, today) + 1
    // Bills come when they come; only everyday spending has a pace.
    val everyday = counted.filter { it.entry.ruleId == null && it.date <= today }.sumOf { it.entry.amount }
    val later = counted.filter { it.entry.ruleId == null && it.date > today }.sumOf { it.entry.amount }
    return BudgetStatus(
        budget = budgets.values.sum(),
        spent = spent,
        upcoming = upcoming,
        daysLeft = daysLeft,
        projected = when {
            today > span.end -> spent
            gone < if (period == BudgetPeriod.WEEK) 3 else FORECAST_FROM_DAY -> null
            else -> spent - later + upcoming + maxOf(later, everyday * (daysLeft - 1) / gone)
        },
    )
}

/** [shortBy] is how far below zero the paying account would be after this, if nothing else changes. */
data class Upcoming(val item: RuleWithDetails, val date: LocalDate, val shortBy: Long)

/**
 * Recurring items after [today] through [until] in date order, with account balances carried forward.
 * Bills still waiting to be confirmed are included however old they are.
 */
fun upcoming(rules: List<RuleWithDetails>, balances: Map<Long, Long>, today: LocalDate, until: LocalDate): List<Upcoming> {
    val running = balances.toMutableMap()
    return rules.filter { it.rule.active }
        .flatMap { item -> item.rule.occurrencesUntil(until.toEpochDay()).map { item to it } }
        .filter { it.second > today.toEpochDay() || it.first.rule.confirm }
        // On the same day, money coming in is assumed to arrive first.
        .sortedWith(compareBy({ it.second }, { it.first.rule.kind != RuleKind.INCOME }))
        .map { (item, day) ->
            val rule = item.rule
            val change = if (rule.kind == RuleKind.INCOME) rule.amount else -rule.amount
            val after = (running[rule.accountId] ?: 0) + change
            running[rule.accountId] = after
            rule.toAccountId?.let { running[it] = (running[it] ?: 0) + rule.amount }
            Upcoming(item, LocalDate.ofEpochDay(day), if (change < 0) (-after).coerceAtLeast(0) else 0)
        }
}

const val HISTORY_MONTHS = 3

/**
 * Proposes budgets for expense categories that have none, from average spending over the full months
 * in [history], recurring bills, or failing those the budget set for the other period.
 */
fun suggestBudgets(
    categories: List<Category>,
    period: BudgetPeriod,
    history: List<EntryWithCategory>,
    rules: List<RecurringRule>,
    thisMonth: YearMonth,
): List<Pair<Category, Long>> {
    val full = history.filter { YearMonth.from(it.date) < thisMonth }
    val months = full.minOfOrNull { YearMonth.from(it.date) }?.until(thisMonth, ChronoUnit.MONTHS) ?: 1
    val bills = rules.filter { it.active && it.kind == RuleKind.EXPENSE }.groupBy { it.categoryId }

    return categories.filter { it.type == TxType.EXPENSE && it.budget(period) == null }.mapNotNull { category ->
        val own = bills[category.id].orEmpty()
        // A monthly bill such as rent would swamp whichever week it lands in.
        if (period == BudgetPeriod.WEEK && own.any { it.frequency != Frequency.WEEKLY }) return@mapNotNull null
        val average = full.filter { it.category.id == category.id }.sumOf { it.entry.amount } / months
        val billed = own.sumOf {
            when (it.frequency) {
                Frequency.WEEKLY -> it.amount * 52 / 12
                Frequency.MONTHLY -> it.amount
                Frequency.YEARLY -> it.amount / 12
            }
        }
        val monthly = maxOf(average, billed).takeIf { it > 0 }
            ?: if (period == BudgetPeriod.WEEK) category.monthlyBudget else category.weeklyBudget?.let { it * 52 / 12 }
        monthly?.let { category to roundUp(if (period == BudgetPeriod.WEEK) it * 12 / 52 else it) }
    }
}

/** Up to the next 100, or the next 10 for amounts below 1,000. */
private fun roundUp(minor: Long): Long {
    val step = if (minor >= 100_000) 10_000L else 1_000L
    return ((minor + step - 1) / step * step).coerceAtLeast(step)
}

/**
 * A payment waiting for the user to confirm it, from the day before it opens until it is confirmed.
 * [count] is above 1 when later dates have opened as well; the oldest is always settled first.
 */
data class DueBill(val item: RuleWithDetails, val opens: LocalDate, val count: Int, val shortBy: Long = 0) {
    val lastDay: LocalDate get() = opens.plusDays(item.rule.windowDays.toLong())
    fun daysLate(today: LocalDate): Int = ChronoUnit.DAYS.between(lastDay, today).toInt().coerceAtLeast(0)
}

private val dueFormat = DateTimeFormatter.ofPattern("d MMM")

/** Most urgent first. */
fun dueBills(rules: List<RuleWithDetails>, balances: Map<Long, Long>, today: LocalDate): List<DueBill> {
    val tomorrow = today.plusDays(1)
    return upcoming(rules.filter { it.rule.confirm }, balances, today, tomorrow)
        .groupBy { it.item.rule.id }.values
        .map { DueBill(it.first().item, it.first().date, it.size, it.first().shortBy) }
        .sortedBy { it.lastDay }
}

/** What a bill's state is called in the app and in its reminder. */
fun DueBill.status(today: LocalDate): String {
    val by = lastDay.format(dueFormat)
    return when {
        lastDay < today -> "Overdue since $by"
        lastDay == today && opens < today -> "Last day to pay is today"
        lastDay == today -> "Due today"
        opens > today -> if (opens == lastDay) "Due tomorrow" else "Pay from tomorrow, by $by"
        else -> "Pay by $by"
    }
}
