package com.khorchika.app

import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.Category
import com.khorchika.app.data.Fact
import com.khorchika.app.data.Frequency
import com.khorchika.app.data.RecurringRule
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.TxType
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/*
 * The part of the app that looks out for the user's savings. It works only from what was recorded,
 * on the phone, and always speaks of what can be kept, never of what may still be spent.
 */

const val TREND_MONTHS = 6
private const val USUAL_MONTHS = 3
private const val FREQUENT_DAYS = 30L
private const val FREQUENT_COUNT = 8

/**
 * One category's everyday spending against its own usual, the average of up to three months before.
 * While a month is running both sides stop at the same day. Bills are left out: one paid a few days
 * later than last month would look like a saving.
 */
data class Trend(
    val category: Category,
    /** Six months, oldest first; the last is the month shown. */
    val months: List<Long>,
    val current: Long,
    val usual: Long,
    /** The usual for a whole month. */
    val usualFull: Long,
    /** How many full months in a row it has gone up. */
    val risingFor: Int,
) {
    val change: Long get() = current - usual
}

/** Months before [month] that were recorded from their start, newest first. */
private fun recordedMonths(facts: List<Fact>, month: YearMonth): List<YearMonth> {
    val first = facts.firstOrNull()?.epochDay ?: return emptyList()
    return generateSequence(month.minusMonths(1)) { it.minusMonths(1) }
        .takeWhile { first <= it.atDay(1).plusDays(Range.MONTH.startGrace).toEpochDay() }.toList()
}

private fun List<Fact>.inMonth(month: YearMonth, lastDay: Int = 31) =
    within(month.atDay(1), month.atDay(minOf(lastDay, month.lengthOfMonth())))

/** Empty until there is a full month to compare with. Biggest changes first. */
fun trends(facts: List<Fact>, categories: List<Category>, month: YearMonth, today: LocalDate): List<Trend> {
    val recorded = recordedMonths(facts, month)
    val before = recorded.take(USUAL_MONTHS).ifEmpty { return emptyList() }
    val lastDay = if (month == YearMonth.from(today)) today.dayOfMonth else 31
    val everyday = facts.filter { !it.income && !it.recurring }.groupBy { it.categoryId }
    return categories.mapNotNull { category ->
        val own = everyday[category.id] ?: return@mapNotNull null
        fun spent(m: YearMonth, day: Int = 31) = own.inMonth(m, day).sumOf { it.amount }
        val rising = recorded.takeWhile { it.minusMonths(1) in recorded && spent(it) > spent(it.minusMonths(1)) }.size
        Trend(
            category = category,
            months = (TREND_MONTHS - 1 downTo 0).map { back -> month.minusMonths(back.toLong()).let { spent(it, if (back == 0) lastDay else 31) } },
            current = spent(month, lastDay),
            // Whole units: an average has no meaningful decimals.
            usual = before.sumOf { spent(it, lastDay) } / before.size / 100 * 100,
            usualFull = before.sumOf { spent(it) } / before.size / 100 * 100,
            risingFor = rising,
        ).takeIf { it.current > 0 || it.usual > 0 }
    }.sortedByDescending { abs(it.change) }
}

enum class TipKind { MOVE, LIMIT, RISING, FREQUENT, REPEATING }

/** One concrete way to keep more. [keeps] is for the rest of this month, or for every month if [monthly]. */
data class Tip(
    val kind: TipKind,
    val title: String,
    val detail: String,
    val keeps: Long,
    val monthly: Boolean,
    val category: Category? = null,
    val ruleId: Long? = null,
)

/** This month's saving. [projected] is what will have been kept by its end; null when it is too early to say. */
data class SavingPlan(val goal: Long?, val soFar: Long, val projected: Long?, val expectedIncome: Long, val daysLeft: Int, val perDay: Long = 0) {
    /** How far the projection falls short of the goal, or of breaking even when there is none. */
    val gap: Long get() = projected?.let { ((goal ?: 0) - it).coerceAtLeast(0) } ?: 0

    /** What to cut from each remaining day to close [gap]; null when that is more than anyone could, given [perDay] spent now. */
    val easePerDay: Long? get() = if (daysLeft == 0) null else (gap / daysLeft).takeIf { it * 5 <= perDay * 3 }
}

data class Overview(
    val everyday: Long,
    val savings: Long,
    /** Kept since the month began: income minus spending. */
    val monthChange: Long,
    /** The last three months of [money]. */
    val history: List<BalancePoint>,
    val plan: SavingPlan,
    val isHigh: Boolean,
    val tips: List<Tip>,
    /** Full months in a row that ended with money kept. */
    val streak: Int,
    val noSpendDays: Int,
    /** How long all the money would last at the usual spending, in tenths of a month; null without a usual. */
    val cushion: Long?,
) {
    val money: Long get() = everyday + savings
}

/** [month] is the running month's insights and [movedToSavings] what went into savings accounts during it. */
fun overview(
    month: Insights,
    facts: List<Fact>,
    rules: List<RecurringRule>,
    ruleNames: Map<Long, String>,
    categories: List<Category>,
    accounts: List<AccountBalance>,
    goal: Long?,
    movedToSavings: Long,
    currency: Currency,
    today: LocalDate,
): Overview {
    val (savings, everyday) = accounts.partition { it.account.kind.isSavings }.let { (a, b) -> a.sumOf { it.balance } to b.sumOf { it.balance } }
    val thisMonth = YearMonth.from(today)
    val past = facts.filter { it.epochDay <= today.toEpochDay() }
    val recorded = recordedMonths(facts, thisMonth)
    val usual = recorded.take(USUAL_MONTHS)
    fun List<Fact>.income() = filter { it.income }.sumOf { it.amount }
    fun List<Fact>.expense() = filter { !it.income }.sumOf { it.amount }
    val usualExpense = if (usual.isEmpty()) null else usual.sumOf { facts.inMonth(it).expense() } / usual.size

    val current = past.inMonth(thisMonth)
    val soFar = current.income() - current.expense()
    // Pay that isn't set up as recurring is still likely to come, so before it does the usual stands in.
    val expectedIncome = month.expectedIncome.takeIf { it > 0 }
        ?: if (usual.isEmpty()) 0 else usual.sumOf { facts.inMonth(it).income() } / usual.size
    val daysLeft = (thisMonth.lengthOfMonth() - today.dayOfMonth)
    val projected = when {
        expectedIncome == 0L -> null
        daysLeft == 0 -> expectedIncome - month.totals.expense
        else -> month.forecast?.let { expectedIncome - it }
    }
    val perDay = current.filter { !it.income && !it.recurring }.sumOf { it.amount } / today.dayOfMonth
    val plan = SavingPlan(goal, soFar, projected, expectedIncome, daysLeft, perDay)
    val aboveUsual = month.trends.sumOf { it.change }
    val usualEveryday = month.trends.sumOf { it.usual }
    val isHigh = plan.gap > 0 || (usualEveryday > 0 && today.dayOfMonth >= FORECAST_FROM_DAY && aboveUsual * 10 > usualEveryday)

    val firstDay = facts.firstOrNull()?.epochDay
    val spentOn = current.filter { !it.income && !it.recurring }.map { it.epochDay }.toSet()
    return Overview(
        everyday = everyday,
        savings = savings,
        monthChange = soFar,
        history = moneyOverTime(facts, DateSpan(today.minusMonths(3), today), everyday + savings, today),
        plan = plan,
        isHigh = isHigh,
        tips = tips(month, past, rules, ruleNames, categories, plan, movedToSavings, everyday, savings.takeIf { accounts.any { it.account.kind.isSavings } }, usualExpense, currency, today),
        streak = recorded.takeWhile { facts.inMonth(it).let { f -> f.income() > f.expense() } }.size,
        // Today isn't over yet, and days before the first record say nothing.
        noSpendDays = if (firstDay == null) 0
        else (maxOf(firstDay, thisMonth.atDay(1).toEpochDay()) until today.toEpochDay()).count { it !in spentOn },
        cushion = usualExpense?.takeIf { it > 0 && everyday + savings > 0 }?.let { (everyday + savings) * 10 / it },
    )
}

private fun tips(
    month: Insights,
    past: List<Fact>,
    rules: List<RecurringRule>,
    ruleNames: Map<Long, String>,
    categories: List<Category>,
    plan: SavingPlan,
    movedToSavings: Long,
    everyday: Long,
    savings: Long?,
    usualExpense: Long?,
    currency: Currency,
    today: LocalDate,
): List<Tip> {
    fun money(minor: Long) = currency.format(roughly(minor))
    val daysLeft = plan.daysLeft
    val days = if (daysLeft == 1) "the last day" else "the last $daysLeft days"
    // Below this an idea isn't worth anyone's attention.
    val notable = maxOf(5_000L, (usualExpense ?: month.totals.expense) / 200)
    val trends = month.trends.associateBy { it.category.id }
    val recent = past.filter { !it.income && !it.recurring && it.epochDay > today.toEpochDay() - FREQUENT_DAYS }.groupBy { it.categoryId }

    val perCategory = categories.filter { it.type == TxType.EXPENSE && !it.essential }.mapNotNull { category ->
        val name = category.name
        val own = past.filter { it.categoryId == category.id && it.epochDay >= today.withDayOfMonth(1).toEpochDay() }
        val spent = own.sumOf { it.amount }
        val pace = own.filter { !it.recurring }.sumOf { it.amount } * daysLeft / today.dayOfMonth
        val settled = today.dayOfMonth >= FORECAST_FROM_DAY && daysLeft > 0

        val over = category.monthlyBudget?.let { spent + pace - it } ?: 0
        val limit = category.monthlyBudget
        if (settled && limit != null && over > 0) {
            val keeps = minOf(over, pace)
            if (keeps >= notable) {
                return@mapNotNull if (spent >= limit) Tip(
                    TipKind.LIMIT, "Give $name a rest", "It's ${currency.format(spent - limit)} past the limit you set. Pause it for $days and it stops there.",
                    keeps, false, category,
                ) else Tip(
                    TipKind.LIMIT, "Ease off $name", "At this pace it passes your limit by about ${money(over)}. Slowing down now keeps you inside it.",
                    keeps, false, category,
                )
            }
        }
        val trend = trends[category.id]
        if (settled && trend != null && trend.usual > 0 && trend.change * 100 > trend.usual * 15) {
            val keeps = pace - (trend.usualFull - trend.usual).coerceAtLeast(0)
            if (keeps >= notable) {
                val rising = if (trend.risingFor >= 2) " It has also risen ${trend.risingFor} months in a row." else ""
                return@mapNotNull Tip(
                    TipKind.RISING, "Bring $name back to normal",
                    "It's ${currency.format(trend.change)} above your usual by now. Going back to normal for $days is enough.$rising",
                    keeps, false, category,
                )
            }
        }
        val buys = recent[category.id].orEmpty()
        val total = buys.sumOf { it.amount }
        if (buys.size >= FREQUENT_COUNT && total / 4 >= notable) {
            return@mapNotNull Tip(
                TipKind.FREQUENT, "Skip 1 in 4 on $name",
                "You paid for it ${buys.size} times in 30 days, about ${money(total / buys.size)} each. Over a year this adds up to ${money(total * 3)}.",
                total / 4, true, category,
            )
        }
        null
    }

    val repeating = rules.filter { it.active && it.kind == RuleKind.EXPENSE }.mapNotNull { rule ->
        val category = categories.find { it.id == rule.categoryId }?.takeIf { !it.essential } ?: return@mapNotNull null
        val yearly = when (rule.frequency) {
            Frequency.WEEKLY -> rule.amount * 52
            Frequency.MONTHLY -> rule.amount * 12
            Frequency.YEARLY -> rule.amount
        }
        Tip(
            TipKind.REPEATING, "Still using ${ruleNames[rule.id] ?: category.name}?",
            "It takes ${currency.format(yearly)} a year. If you'd hardly miss it, pause it.", yearly / 12, true, category, rule.id,
        )
    }.filter { it.keeps >= notable }.maxByOrNull { it.keeps }

    // Only what is left after everything still expected to go out, so moving it can't leave a bill unpaid.
    val stillToSpend = month.forecast?.let { it - month.totals.expense } ?: 0
    val toMove = plan.goal?.minus(movedToSavings) ?: 0
    val move = if (savings != null && plan.goal != null && toMove >= notable && month.forecast != null &&
        (plan.projected ?: 0) >= plan.goal && plan.soFar >= toMove && everyday - stillToSpend >= toMove
    ) {
        Tip(
            TipKind.MOVE, "Move ${currency.format(toMove)} to savings now",
            "You can spare it, even after what's still to pay this month. Money set aside is harder to spend.", toMove, false,
        )
    } else {
        null
    }
    return (listOfNotNull(move) + (perCategory + listOfNotNull(repeating)).sortedByDescending { it.keeps }).take(4)
}

/** Said while an expense is being entered, when there is still time to think again. Null when all is well. */
fun nudge(category: Category, amount: Long?, month: Insights, currency: Currency): String? {
    if (category.essential) return null
    val spent = month.categories.find { it.category.id == category.id }?.amount ?: 0
    val after = spent + (amount ?: 0)
    val limit = category.monthlyBudget
    if (limit != null && after > limit) {
        return if (spent > limit) "${category.name} is already ${currency.format(spent - limit)} past its limit this month. Can this wait?"
        else "This takes ${category.name} ${currency.format(after - limit)} past its limit this month. Can it wait?"
    }
    val trend = month.trends.find { it.category.id == category.id } ?: return null
    return if (trend.usual > 0 && trend.change * 100 > trend.usual * 15) {
        "${category.name} is already ${currency.format(trend.change)} above your usual this month."
    } else {
        null
    }
}

/** 10, 20 and 30% of [income] as goals to pick from, in round amounts. */
fun goalChoices(income: Long): List<Pair<Int, Long>> =
    listOf(10, 20, 30).map { it to roughly(income * it / 100) }.filter { it.second > 0 }
