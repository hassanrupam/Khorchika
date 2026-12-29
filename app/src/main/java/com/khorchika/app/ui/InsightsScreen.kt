package com.khorchika.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.CategoryShare
import com.khorchika.app.Finding
import com.khorchika.app.Insights
import com.khorchika.app.Range
import com.khorchika.app.Tone
import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.AccountKind
import com.khorchika.app.findings
import com.khorchika.app.format
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private const val OTHER = -1L
private val sinceDay = DateTimeFormatter.ofPattern("d MMMM yyyy")
private val chartDay = DateTimeFormatter.ofPattern("d MMM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightsScreen(vm: AppViewModel) {
    val state by vm.insights.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val year by vm.year.collectAsStateWithLifecycle()
    val month by vm.monthState.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val currency = LocalCurrency.current
    val entrance = rememberEntrance(ready = state != null)
    val openMonth = { value: YearMonth ->
        vm.showMonth(value)
        vm.setRange(Range.MONTH)
    }

    Scaffold(
        topBar = {
            if (range == Range.MONTH) {
                MonthTopBar(month.month, vm::showMonth)
            } else if (range == Range.ALL) {
                TopAppBar(title = { Text("All time", style = MaterialTheme.typography.titleLarge) })
            } else {
                PeriodTopBar(
                    "$year", "year",
                    onPrevious = { vm.showYear(year - 1) },
                    onNow = { vm.showYear(LocalDate.now().year) },
                    onNext = { vm.showYear(year + 1) },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            risingItem(entrance, 0, "range") {
                Segments(Range.entries, range, Range::label) {
                    // Switching keeps the time being looked at instead of jumping back to today.
                    if (it == Range.YEAR) vm.showYear(month.month.year)
                    vm.setRange(it)
                }
            }
            val data = state ?: return@LazyColumn
            risingItem(entrance, 1, "summary") { SummaryHero(data) }
            if (data.totals.expense == 0L && data.totals.income == 0L) {
                risingItem(entrance, 2, "empty") {
                    Panel {
                        EmptyState(
                            Icons.Outlined.PieChart,
                            if (data.range == Range.ALL) "Nothing recorded yet" else "Nothing recorded this ${data.range.unit}",
                            "Charts appear here once you add income or expenses.",
                        )
                    }
                }
            }
            val notes = findings(data, currency)
            if (notes.isNotEmpty()) {
                risingItem(entrance, 2, "findings") {
                    SectionHeader("What stands out")
                    Panel(Modifier) { Column(Modifier.padding(vertical = 8.dp)) { notes.forEach { FindingRow(it) } } }
                }
            }
            if (data.range == Range.MONTH && data.totals.expense > 0) {
                risingItem(entrance, 3, "spending") {
                    SectionHeader("Spending day by day")
                    ChartPanel { SpendingChart(data) }
                }
            }
            if (data.trends.isNotEmpty()) {
                risingItem(entrance, 3, "trends") {
                    SectionHeader("Against your usual")
                    Panel {
                        Text(
                            "Everyday spending${if (data.isRunning) " by this day of the month" else ""}, against your average of up to 3 months before. Bills are left out.",
                            Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        data.trends.forEach { TrendRow(it, data.isRunning) }
                    }
                }
            }
            if (data.categories.isNotEmpty()) {
                risingItem(entrance, 4, "categories") {
                    SectionHeader("Where the money went")
                    CategoryPanel(data)
                }
            }
            if (data.range == Range.MONTH && data.totals.expense > 0) {
                risingItem(entrance, 5, "calendar") {
                    SectionHeader("Spending calendar")
                    ChartPanel { SpendingCalendar(YearMonth.from(data.span.start), data.daily, today) }
                }
            }
            if (data.months.any { it.totals.income + it.totals.expense > 0 }) {
                risingItem(entrance, 6, "months") {
                    SectionHeader(
                        when (data.range) {
                            Range.MONTH -> "Last 6 months"
                            Range.YEAR -> "Month by month"
                            Range.ALL -> "Last 12 months"
                        },
                    )
                    ChartPanel {
                        MonthBars(data.months, YearMonth.from(data.span.start).takeIf { data.range == Range.MONTH }, openMonth)
                    }
                }
            }
            if (data.money.size > 1) {
                risingItem(entrance, 7, "money") {
                    SectionHeader("All your money over time")
                    ChartPanel {
                        val points = data.money
                        AreaChart(
                            points.map { it.balance },
                            points.size,
                            LocalChartColors.current.income,
                            label = { points[it].date.format(chartDay) },
                            axis = listOf(points.first(), points[points.size / 2], points.last()).map { it.date.format(chartDay) }.distinct(),
                        )
                        Text(
                            "Across every account, savings included.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (data.isRunning && accounts.any { it.balance != 0L }) {
                risingItem(entrance, 7, "split") {
                    SectionHeader("Where your money is", trailing = currency.format(accounts.sumOf { it.balance }))
                    ChartPanel { MoneySplit(accounts) }
                }
            }
        }
    }
}

@Composable
private fun ChartPanel(content: @Composable ColumnScope.() -> Unit) = Panel {
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable
private fun SummaryHero(data: Insights) {
    HeroCard {
        val months = if (data.range == Range.ALL) {
            ChronoUnit.MONTHS.between(YearMonth.from(data.span.start), YearMonth.from(data.span.end)) + 1
        } else {
            data.months.count { it.totals.expense > 0 }.toLong()
        }
        KeptFigures(data.totals) {
            if (data.range != Range.MONTH && months > 0) HeroFigure("Spent a month", data.totals.expense / months / 100 * 100, Modifier.weight(1f))
        }
        if (data.range == Range.ALL) {
            Text(
                "Since ${data.span.start.format(sinceDay)}",
                Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = Hero.muted,
            )
        }
    }
}

@Composable
private fun FindingRow(finding: Finding) {
    val scheme = MaterialTheme.colorScheme
    val (icon, tint) = when (finding.tone) {
        Tone.GOOD -> Icons.Outlined.CheckCircle to scheme.primary
        Tone.BAD -> Icons.Outlined.ErrorOutline to LocalChartColors.current.expense
        Tone.NEUTRAL -> Icons.Outlined.Lightbulb to scheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
        Text(finding.text, Modifier.weight(1f))
    }
}

/** How spending added up through the month, against the month before. */
@Composable
fun SpendingChart(data: Insights, compact: Boolean = false) {
    val days = data.daily.size
    AreaChart(
        data.spending,
        days,
        LocalChartColors.current.expense,
        label = { "Spent by ${data.span.start.plusDays(it.toLong()).format(chartDay)}" },
        axis = listOf(1, 8, 15, 22, days).map { "$it" },
        height = if (compact) 120.dp else 170.dp,
        compare = data.previousSpending.takeIf { list -> list.any { it > 0 } }.orEmpty(),
        names = (if (data.isRunning) "This month" else "This one") to (if (data.isRunning) "Last month" else "Month before"),
    )
}

@Composable
private fun CategoryPanel(data: Insights) {
    val currency = LocalCurrency.current
    val palette = LocalChartColors.current.series
    val grey = MaterialTheme.colorScheme.outline
    val total = data.totals.expense
    var selected by remember(data.span) { mutableStateOf<Long?>(null) }
    var showAll by remember(data.span) { mutableStateOf(false) }
    // Slivers can't be told apart in a donut, so they share one slice; the list still names each.
    fun colour(item: CategoryShare) = item.slot?.takeIf { item.amount * 100 / total >= 3 }?.let(palette::get)
    val (drawn, small) = data.categories.partition { colour(it) != null }
    // Drawn in palette order, which is the order its neighbours were checked to stay distinct in.
    val slices = drawn.sortedBy { it.slot }.map { Slice(it.category.id, it.category.name, it.amount, colour(it)!!) } +
        listOf(Slice(OTHER, "Other", small.sumOf { it.amount }, grey)).filter { it.amount > 0 }
    Panel {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp)) { Donut(slices, selected) { selected = it } }
        val listed = if (showAll) data.categories else data.categories.take(6)
        listed.forEach { item ->
            val percent = item.amount * 100 / total
            val key = if (colour(item) == null) OTHER else item.category.id
            val change = item.amount - item.previous
            MeterRow(
                item.category,
                currency.format(item.amount),
                item.amount.toFloat() / data.categories.first().amount,
                colour(item) ?: grey,
                "${if (percent == 0L) "Under 1" else percent}%" + when {
                    data.previous.expense == 0L || change == 0L -> ""
                    item.previous == 0L -> " · none last ${data.range.unit}".takeIf { data.isRunning } ?: " · none the ${data.range.unit} before"
                    change > 0 -> " · ${currency.format(change)} more"
                    else -> " · ${currency.format(-change)} less"
                },
                onClick = { selected = if (selected == key) null else key },
            )
        }
        if (data.categories.size > 6) {
            TextButton(onClick = { showAll = !showAll }, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp)) {
                Text(if (showAll) "Show fewer" else "Show all ${data.categories.size}")
            }
        }
    }
}

@Composable
private fun MoneySplit(accounts: List<AccountBalance>) {
    val palette = LocalChartColors.current.series
    val totals = accounts.groupBy { it.account.kind }.mapValues { (_, list) -> list.sumOf { it.balance } }
    SplitBar(
        AccountKind.entries.filter { (totals[it] ?: 0L) != 0L }
            .map { Slice(it.ordinal.toLong(), it.label, totals.getValue(it), palette[it.ordinal]) },
    )
}
