package com.khorchika.app

import com.khorchika.app.data.Account
import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.AccountKind
import com.khorchika.app.data.Category
import com.khorchika.app.data.Entry
import com.khorchika.app.data.EntryWithCategory
import com.khorchika.app.data.Fact
import com.khorchika.app.data.Frequency
import com.khorchika.app.data.RecurringRule
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.RuleWithDetails
import com.khorchika.app.data.Transfer
import com.khorchika.app.data.TransferWithAccounts
import com.khorchika.app.data.TxType
import com.khorchika.app.data.movedPast
import com.khorchika.app.data.occurrencesUntil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class LogicTest {
    private val food = Category(1, "Food", "🍛", TxType.EXPENSE)
    private val rent = Category(2, "Rent", "🏠", TxType.EXPENSE)
    private val salary = Category(3, "Salary", "💼", TxType.INCOME)

    private val cash = Account(1, "Cash", AccountKind.CASH)
    private val bank = Account(2, "Bank", AccountKind.BANK)
    private val dps = Account(3, "DPS", AccountKind.DPS)

    private fun entry(category: Category, amount: Long, date: String, note: String = "") =
        EntryWithCategory(Entry(0, amount, category.id, note, day(date), cash.id), category, cash)

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()

    @Test fun parsesValidAmounts() {
        assertEquals(125050L, parseAmount("1,250.50"))
        assertEquals(50L, parseAmount(".5"))
        assertEquals(1200L, parseAmount("12."))
        assertEquals(12050L, parseAmount("১২০.৫"))
        assertEquals(99999999999L, parseAmount("999999999.99"))
    }

    @Test fun rejectsInvalidAmounts() {
        listOf("", ".", "0", "0.00", "-5", "1.234", "1.2.3", "abc", "1e5", "1000000000").forEach {
            assertNull(it, parseAmount(it))
        }
    }

    @Test fun inputTextRoundTrips() {
        listOf(1L, 50L, 100L, 125050L, 99999999999L).forEach { assertEquals(it, parseAmount(amountToInput(it))) }
    }

    @Test fun formatsWithRegionalGrouping() {
        assertEquals("৳12,34,567.05", Currency.BDT.format(123456705))
        assertEquals("$1,234,567.05", Currency.USD.format(123456705))
        assertEquals("৳1,00,000", Currency.BDT.format(10000000))
        assertEquals("৳999", Currency.BDT.format(99900))
        assertEquals("−৳1,000", Currency.BDT.format(-100000))
        assertEquals("৳0", Currency.BDT.format(0))
    }

    @Test fun axisLabels() {
        assertEquals("৳1.5L", Currency.BDT.formatCompact(15000000))
        assertEquals("৳20K", Currency.BDT.formatCompact(2000000))
        assertEquals("$1M", Currency.USD.formatCompact(100000000))
        assertEquals("৳500", Currency.BDT.formatCompact(50000))
        listOf(0L to 1000L, 1000L to 1000L, 1001L to 2000L, 6500000L to 10000000L).forEach { (value, top) ->
            assertEquals(top, niceCeiling(value))
        }
    }

    @Test fun summarises() {
        val entries = listOf(
            entry(food, 100, "2026-01-31"),
            entry(food, 200, "2026-02-01"),
            entry(rent, 900, "2026-02-28"),
            entry(salary, 5000, "2026-02-10"),
        )
        assertEquals(Totals(5000, 1200), entries.totals())
        assertEquals(listOf(CategoryTotal(rent, 900), CategoryTotal(food, 300)), entries.expenseByCategory())

        val months = entries.monthlyTotals(YearMonth.of(2026, 2), 3)
        assertEquals(listOf(12, 1, 2), months.map { it.month.monthValue })
        assertEquals(listOf(Totals(), Totals(0, 100), Totals(5000, 1100)), months.map { it.totals })
    }

    @Test fun csvEscapesTextAndFormulas() {
        val csv = toCsv(listOf(
            entry(food, 12050, "2026-01-02", "tea, \"special\""),
            entry(salary, 100, "2026-01-03", "=SUM(A1)"),
        ), listOf(TransferWithAccounts(Transfer(0, 500, bank.id, dps.id, "", day("2026-01-02")), bank, dps)))
        assertEquals(
            "Date,Type,Category,Amount,Note,Account,To account\r\n" +
                "2026-01-02,Expense,Food,120.50,\"tea, \"\"special\"\"\",Cash,\r\n" +
                "2026-01-02,Transfer,,5,,Bank,DPS\r\n" +
                "2026-01-03,Income,Salary,1,'=SUM(A1),Cash,\r\n",
            csv,
        )
    }

    private fun rule(kind: RuleKind, amount: Long, next: String, category: Category? = null, id: Long = 0, end: String? = null) =
        RecurringRule(
            id, "", kind, amount, category?.id, bank.id, dps.id.takeIf { kind == RuleKind.TRANSFER },
            Frequency.MONTHLY, day(next), day(next), end?.let(::day),
        )

    @Test fun monthEndRulesReturnToTheirDay() {
        val dates = rule(RuleKind.EXPENSE, 100, "2027-01-31", rent).occurrencesUntil(day("2027-04-30"))
        assertEquals(listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30").map(::day), dates)
        assertEquals(day("2028-02-29"), Frequency.YEARLY.nextAfter(day("2024-02-29"), day("2027-02-28")))
        assertEquals(day("2027-01-08"), Frequency.WEEKLY.nextAfter(day("2027-01-01"), day("2027-01-01")))
    }

    @Test fun rulesStopAtTheirEndDate() {
        val deposits = rule(RuleKind.TRANSFER, 100, "2027-01-05", end = "2027-03-05")
        assertEquals(3, deposits.occurrencesUntil(day("2027-12-31")).size)
        assertEquals(0, deposits.occurrencesUntil(day("2027-01-04")).size)
    }

    @Test fun budgetPeriodsCoverTheDate() {
        val date = LocalDate.parse("2026-12-29") // a Tuesday
        val week = BudgetPeriod.WEEK.spanOf(date, DayOfWeek.SUNDAY)
        assertEquals(DateSpan(LocalDate.parse("2026-12-27"), LocalDate.parse("2027-01-02")), week)
        assertEquals(LocalDate.parse("2026-12-31"), BudgetPeriod.MONTH.spanOf(date).end)
    }

    @Test fun budgetSetsAsideComingBills() {
        val today = LocalDate.parse("2026-06-21")
        val span = BudgetPeriod.MONTH.spanOf(today)
        val categories = listOf(food.copy(monthlyBudget = 1_000_000), rent.copy(monthlyBudget = 2_000_000), salary)
        val entries = listOf(entry(food, 400_000, "2026-06-10"), entry(food, 999, "2026-05-31"), entry(salary, 5_000_000, "2026-06-01"))
        val rules = listOf(rule(RuleKind.EXPENSE, 2_000_000, "2026-06-25", rent), rule(RuleKind.INCOME, 1, "2026-06-25", salary))

        val status = budgetStatus(categories, BudgetPeriod.MONTH, span, entries, rules, today)!!
        assertEquals(BudgetStatus(3_000_000, 400_000, 2_000_000, 10, projected = 400_000 + 2_000_000 + 400_000L * 9 / 21), status)
        assertNull(budgetStatus(categories, BudgetPeriod.WEEK, span, entries, rules, today))
        assertEquals(0, budgetStatus(categories, BudgetPeriod.MONTH, span, entries, emptyList(), today.plusMonths(1))!!.daysLeft)
    }

    @Test fun upcomingWarnsWhenAnAccountRunsShort() {
        val today = LocalDate.parse("2026-06-01")
        val rules = listOf(
            RuleWithDetails(rule(RuleKind.TRANSFER, 300, "2026-06-10", id = 1), null, bank, dps),
            RuleWithDetails(rule(RuleKind.EXPENSE, 900, "2026-06-05", rent, id = 2), rent, bank, null),
            RuleWithDetails(rule(RuleKind.INCOME, 1000, "2026-06-05", salary, id = 3), salary, bank, null),
        )
        val next = upcoming(rules, mapOf(bank.id to 100L), today, today.plusDays(20))
        assertEquals(listOf(3L, 2L, 1L), next.map { it.item.rule.id })
        assertEquals(listOf(0L, 0L, 100L), next.map { it.shortBy })
    }

    @Test fun suggestsBudgetsFromHistoryAndBills() {
        val now = YearMonth.of(2026, 6)
        val history = listOf(entry(food, 500_000, "2026-04-10"), entry(food, 700_100, "2026-05-10"))
        val rules = listOf(rule(RuleKind.EXPENSE, 1_500_000, "2026-06-05", rent))
        val categories = listOf(food, rent, salary)
        assertEquals(
            listOf(food to 610_000L, rent to 1_500_000L),
            suggestBudgets(categories, BudgetPeriod.MONTH, history, rules, now),
        )
        // Monthly rent has no sensible weekly budget.
        assertEquals(listOf(food to 140_000L), suggestBudgets(categories, BudgetPeriod.WEEK, history, rules, now))
        assertEquals(emptyList<Any>(), suggestBudgets(categories, BudgetPeriod.MONTH, emptyList(), emptyList(), now))
    }

    @Test fun balancesMayBeZero() {
        assertEquals(0L, parseBalance("0"))
        assertEquals(0L, parseBalance("0.00"))
        assertEquals(150L, parseBalance("1.5"))
        listOf("", ".", "-5", "abc").forEach { assertNull(it, parseBalance(it)) }
    }

    private fun rentBill(opens: String, frequency: Frequency = Frequency.MONTHLY) = RuleWithDetails(
        rule(RuleKind.EXPENSE, 1_800_000, opens, rent, id = 7).copy(confirm = true, windowDays = 4, frequency = frequency), rent, bank, null,
    )

    @Test fun billsRemindFromTheDayBeforeUntilConfirmed() {
        val bill = rentBill("2027-01-01") // payable from the 1st to the 5th
        fun on(date: String) = LocalDate.parse(date).let { today ->
            dueBills(listOf(bill), mapOf(bank.id to 2_000_000L), today).singleOrNull()?.status(today)
        }
        assertNull(on("2026-12-30"))
        assertEquals("Pay from tomorrow, by 5 Jan", on("2026-12-31"))
        assertEquals("Pay by 5 Jan", on("2027-01-01"))
        assertEquals("Last day to pay is today", on("2027-01-05"))
        assertEquals("Overdue since 5 Jan", on("2027-01-06"))
        // Still there the next month, with that month's payment behind it.
        val today = LocalDate.parse("2027-02-03")
        val late = dueBills(listOf(bill), mapOf(bank.id to 2_000_000L), today).single()
        assertEquals(LocalDate.parse("2027-01-01"), late.opens)
        assertEquals(2, late.count)
        assertEquals(29, late.daysLate(today))
        // Confirming January leaves February waiting.
        val next = bill.copy(rule = bill.rule.movedPast(bill.rule.nextDay))
        assertEquals("Pay by 5 Feb", dueBills(listOf(next), emptyMap(), today).single().status(today))
        assertEquals(emptyList<Any>(), dueBills(listOf(bill.copy(rule = bill.rule.copy(active = false))), emptyMap(), today))
    }

    @Test fun unpaidBillsStillCountAgainstTheBudget() {
        val today = LocalDate.parse("2027-01-10")
        val categories = listOf(rent.copy(monthlyBudget = 2_000_000))
        fun coming(month: String) = budgetStatus(
            categories, BudgetPeriod.MONTH, BudgetPeriod.MONTH.spanOf(LocalDate.parse(month)), emptyList(),
            listOf(rentBill("2027-01-01").rule), today,
        )!!.upcoming
        assertEquals(1_800_000L, coming("2027-01-10"))
        assertEquals(1_800_000L, coming("2027-02-01"))
    }

    private fun fact(date: String, amount: Long, category: Category = food, recurring: Boolean = false) =
        Fact(day(date), amount, category.id, category.type == TxType.INCOME, recurring)

    @Test fun insightsCompareLikeWithLike() {
        val facts = listOf(
            fact("2027-01-03", 1000), fact("2027-01-25", 5000),
            fact("2027-02-02", 900), fact("2027-02-09", 600, rent), fact("2027-02-10", 9000, salary),
        )
        val today = LocalDate.parse("2027-02-10")
        val month = insights(Range.MONTH, today, facts, listOf(food, rent, salary), emptyList(), 20_000, today)
        assertEquals(Totals(9000, 1500), month.totals)
        assertEquals("only January up to the 10th", 1000L, month.previous.expense)
        assertEquals(10, month.spending.size)
        assertEquals(1500L, month.spending.last())
        assertEquals(6000L, month.previousSpending.last())
        assertEquals(1500L * 28 / 10, month.forecast)
        assertEquals(BalancePoint(LocalDate.parse("2027-02-01"), 12_500), month.money.first())
        assertEquals(20_000L, month.money.last().balance)
        assertEquals(listOf(food to 0, rent to 1), month.categories.map { it.category to it.slot })

        val past = insights(Range.MONTH, LocalDate.parse("2027-01-15"), facts, listOf(food, rent, salary), emptyList(), 20_000, today)
        assertEquals(31, past.spending.size)
        assertNull(past.forecast)
        assertEquals("a finished month ends where the next one starts", 12_500L, past.money.last().balance)

        val year = insights(Range.YEAR, today, facts, listOf(food, rent, salary), emptyList(), 20_000, today)
        assertEquals(12, year.months.size)
        assertEquals(Totals(9000, 7500), year.totals)
        assertEquals(20_000L - 9000 + 7500, year.money.first().balance)
    }

    @Test fun insightsWithoutDataStayQuiet() {
        val today = LocalDate.parse("2027-02-10")
        Range.entries.forEach {
            val empty = insights(it, today, emptyList(), listOf(food), emptyList(), 0, today)
            assertEquals(emptyList<Any>(), findings(empty, Currency.BDT))
            assertEquals(emptyList<Any>(), empty.money)
        }
        val future = insights(Range.MONTH, today.plusMonths(2), listOf(fact("2027-02-01", 5)), listOf(food), emptyList(), 0, today)
        assertEquals(emptyList<Any>(), future.spending)
        assertEquals(emptyList<Any>(), future.money)
    }

    @Test fun partlyRecordedPeriodsAreNotCompared() {
        val today = LocalDate.parse("2027-02-28")
        val facts = listOf(fact("2026-07-01", 100_000), fact("2027-01-20", 100_000), fact("2027-02-02", 150_000))
        val year = insights(Range.YEAR, today, facts, listOf(food), emptyList(), 0, today)
        assertEquals(Totals(), year.previous)
        assertEquals(100_000L, insights(Range.MONTH, today, facts, listOf(food), emptyList(), 0, today).previous.expense)
        assertEquals(Totals(), insights(Range.MONTH, today, facts.drop(1), listOf(food), emptyList(), 0, today).previous)
    }

    @Test fun findingsSayWhatChanged() {
        val today = LocalDate.parse("2027-02-28")
        val facts = listOf(fact("2027-01-03", 100_000), fact("2027-02-02", 150_000), fact("2027-02-10", 600_000, salary))
        val texts = findings(insights(Range.MONTH, today, facts, listOf(food, salary), emptyList(), 0, today), Currency.BDT).map { it.text }
        assertEquals(
            listOf("You've spent 50% more than by this time last month", "You've kept 75% of what you earned", "Food went up the most, by ৳500"),
            texts,
        )
    }

    private fun coach(facts: List<Fact>, today: LocalDate, goal: Long? = null, categories: List<Category> = listOf(food, rent.copy(essential = true), salary), rules: List<RecurringRule> = emptyList(), moved: Long = 0): Overview {
        val accounts = listOf(AccountBalance(cash, 10_000_000), AccountBalance(dps, 5_000_000))
        val month = insights(Range.MONTH, today, facts, categories, rules, 15_000_000, today)
        return overview(month, facts, rules, emptyMap(), categories, accounts, goal, moved, Currency.BDT, today)
    }

    /** Salary on the 1st and [perDay] on food daily, for each month. */
    private fun steady(vararg months: Pair<String, Long>, until: LocalDate) = months.flatMap { (month, perDay) ->
        val m = YearMonth.parse(month)
        listOf(fact("$month-01", 5_000_000, salary)) +
            (1..m.lengthOfMonth()).map { m.atDay(it) }.filter { it <= until }.map { fact("$it", perDay) }
    }

    @Test fun trendsCompareTheSameDaysAndLeaveBillsOut() {
        val today = LocalDate.parse("2027-04-10")
        val facts = (steady("2027-01" to 10_000L, "2027-02" to 20_000L, "2027-03" to 30_000L, "2027-04" to 30_000L, until = today) +
            fact("2027-03-02", 1_800_000, rent, recurring = true)).sortedBy { it.epochDay }
        val trend = trends(facts, listOf(food, rent, salary), YearMonth.of(2027, 4), today).single()
        assertEquals(food, trend.category)
        assertEquals(300_000L, trend.current)
        assertEquals("three months, each up to the 10th", 200_000L, trend.usual)
        assertEquals(2, trend.risingFor)
        assertEquals(listOf(0L, 0L, 310_000L, 560_000L, 930_000L, 300_000L), trend.months)
        assertEquals(emptyList<Trend>(), trends(facts, listOf(food), YearMonth.of(2027, 1), today))
    }

    @Test fun highSpendingBringsConcreteIdeas() {
        val today = LocalDate.parse("2027-02-10")
        val facts = steady("2027-01" to 20_000L, "2027-02" to 100_000L, until = today)
        val data = coach(facts, today, goal = 3_000_000)
        assertEquals("salary less 28 days at this pace", 5_000_000L - 2_800_000, data.plan.projected)
        assertEquals(800_000L, data.plan.gap)
        assertEquals(true, data.isHigh)
        assertEquals("a cut within reach", 800_000L / 18, data.plan.easePerDay)
        assertNull("more than is being spent", coach(facts, today, goal = 4_900_000).plan.easePerDay)
        val tip = data.tips.single()
        assertEquals(TipKind.RISING, tip.kind)
        assertEquals("the pace so far less the usual rest of a month", 100_000L * 18 - 20_000L * 21, tip.keeps)
        // The same spending on something essential is left alone.
        assertEquals(emptyList<Tip>(), coach(facts, today, 3_000_000, listOf(food.copy(essential = true), salary)).tips)
    }

    @Test fun limitsAndSavingAreSuggestedWhenTheyFit() {
        val today = LocalDate.parse("2027-02-10")
        val facts = steady("2027-01" to 20_000L, "2027-02" to 20_000L, until = today)
        val capped = listOf(food.copy(monthlyBudget = 150_000), salary)
        val limit = coach(facts, today, categories = capped).tips.single()
        assertEquals(TipKind.LIMIT to "Give Food a rest", limit.kind to limit.title)

        val spare = coach(facts, today, goal = 1_000_000, moved = 400_000)
        assertEquals(false, spare.isHigh)
        assertEquals(TipKind.MOVE to 600_000L, spare.tips.first().let { it.kind to it.keeps })
        assertEquals(TipKind.FREQUENT, spare.tips[1].kind)
        assertEquals("already moved", TipKind.FREQUENT, coach(facts, today, 1_000_000, moved = 1_000_000).tips.first().kind)
    }

    @Test fun overviewCountsWins() {
        val today = LocalDate.parse("2027-03-08")
        val facts = steady("2027-01" to 20_000L, "2027-02" to 20_000L, until = today) +
            fact("2027-03-01", 5_000_000, salary) + fact("2027-03-02", 10_000)
        val data = coach(facts, today)
        assertEquals(2, data.streak)
        assertEquals("the 1st and the 3rd to the 7th", 6, data.noSpendDays)
        assertEquals(15_000_000L * 10 / ((620_000 + 560_000) / 2), data.cushion)
        val empty = coach(emptyList(), today, goal = 100)
        assertEquals(listOf(0, 0, null, null), listOf(empty.streak, empty.noSpendDays, empty.cushion, empty.plan.projected))
        assertEquals(emptyList<Tip>(), empty.tips)
    }

    @Test fun nudgesBeforeALimitIsPassed() {
        val today = LocalDate.parse("2027-02-10")
        val capped = food.copy(monthlyBudget = 100_000)
        val month = insights(Range.MONTH, today, listOf(fact("2027-02-02", 90_000)), listOf(capped), emptyList(), 0, today)
        assertNull(nudge(capped, 10_000, month, Currency.BDT))
        assertEquals("This takes Food ৳50 past its limit this month. Can it wait?", nudge(capped, 15_000, month, Currency.BDT))
        assertNull(nudge(capped.copy(essential = true), 15_000, month, Currency.BDT))
    }

    @Test fun allTimeCoversEverything() {
        val today = LocalDate.parse("2027-02-10")
        val facts = listOf(fact("2024-05-03", 1000), fact("2027-02-01", 9000, salary), fact("2027-02-02", 500))
        val all = insights(Range.ALL, today, facts, listOf(food, salary), emptyList(), 20_000, today)
        assertEquals(DateSpan(LocalDate.parse("2024-05-03"), today), all.span)
        assertEquals(Totals(9000, 1500), all.totals)
        assertEquals(Totals(), all.previous)
        assertEquals("the end of the first day", 11_500L, all.money.first().balance)
        assertEquals(20_000L, all.money.last().balance)
    }
}
