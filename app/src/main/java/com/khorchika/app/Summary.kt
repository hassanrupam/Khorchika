package com.khorchika.app

import com.khorchika.app.data.Category
import com.khorchika.app.data.EntryWithCategory
import com.khorchika.app.data.TransferWithAccounts
import java.time.YearMonth

data class Totals(val income: Long = 0, val expense: Long = 0) {
    val balance: Long get() = income - expense
}

data class CategoryTotal(val category: Category, val amount: Long)

data class MonthTotals(val month: YearMonth, val totals: Totals)

fun List<EntryWithCategory>.totals(): Totals {
    val (expense, income) = partition { it.isExpense }
    return Totals(income.sumOf { it.entry.amount }, expense.sumOf { it.entry.amount })
}

/** Expense per category, largest first. */
fun List<EntryWithCategory>.expenseByCategory(): List<CategoryTotal> =
    filter { it.isExpense }
        .groupBy { it.category }
        .map { (category, entries) -> CategoryTotal(category, entries.sumOf { it.entry.amount }) }
        .sortedByDescending { it.amount }

/** Totals for the [count] months ending at [last], oldest first, including empty months. */
fun List<EntryWithCategory>.monthlyTotals(last: YearMonth, count: Int): List<MonthTotals> {
    val byMonth = groupBy { YearMonth.from(it.date) }
    return (count - 1 downTo 0).map { back ->
        val month = last.minusMonths(back.toLong())
        MonthTotals(month, byMonth[month].orEmpty().totals())
    }
}

fun toCsv(entries: List<EntryWithCategory>, transfers: List<TransferWithAccounts>): String = buildString {
    append("Date,Type,Category,Amount,Note,Account,To account\r\n")
    val rows = entries.map {
        it.date to listOf(
            if (it.isExpense) "Expense" else "Income",
            csvText(it.category.name),
            amountToInput(it.entry.amount),
            csvText(it.entry.note),
            csvText(it.account.name),
            "",
        )
    } + transfers.map {
        it.date to listOf(
            "Transfer",
            "",
            amountToInput(it.transfer.amount),
            csvText(it.transfer.note),
            csvText(it.from.name),
            csvText(it.to.name),
        )
    }
    rows.sortedBy { it.first }.forEach { (date, cells) ->
        append(date).append(',').append(cells.joinToString(",")).append("\r\n")
    }
}

/** Quotes text, and defuses leading characters a spreadsheet would run as a formula. */
private fun csvText(text: String): String {
    val safe = if (text.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$text" else text
    return if (safe.any { it in ",\"\r\n" }) "\"${safe.replace("\"", "\"\"")}\"" else safe
}
