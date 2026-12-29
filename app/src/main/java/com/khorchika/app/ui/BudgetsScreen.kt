package com.khorchika.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.BudgetPeriod
import com.khorchika.app.BudgetStatus
import com.khorchika.app.amountToInput
import com.khorchika.app.budget
import com.khorchika.app.data.Category
import com.khorchika.app.data.TxType
import com.khorchika.app.format
import com.khorchika.app.parseAmount
import com.khorchika.app.roughly
import com.khorchika.app.withBudget
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val shortDay = DateTimeFormatter.ofPattern("d MMM")

@Composable
fun BudgetsScreen(vm: AppViewModel) {
    val state by vm.shownBudget.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val shown = state ?: return
    var settingGoal by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Category?>(null) }
    var suggestions by remember { mutableStateOf<List<Pair<Category, Long>>?>(null) }
    val scope = rememberCoroutineScope()
    val entrance = rememberEntrance()

    val period = shown.period
    val spent = shown.spent
    val (budgeted, unbudgeted) = categories.filter { it.type == TxType.EXPENSE }.partition { it.budget(period) != null }

    Scaffold(
        topBar = {
            val start = shown.span.start
            if (period == BudgetPeriod.MONTH) {
                MonthTopBar(YearMonth.from(start), vm::showMonth)
            } else {
                PeriodTopBar(
                    "${start.format(shortDay)} – ${shown.span.end.format(shortDay)}",
                    "week",
                    onPrevious = { vm.showWeek(start.minusWeeks(1)) },
                    onNow = { vm.showWeek(LocalDate.now()) },
                    onNext = { vm.showWeek(start.plusWeeks(1)) },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            dashboard?.let { risingItem(entrance, 0, "goal") { GoalCard(it.overview.plan) { settingGoal = true } } }
            risingItem(entrance, 0, "period") { Segments(BudgetPeriod.entries, period, BudgetPeriod::label, onSelect = vm::setPeriod) }
            risingItem(entrance, 1, "summary") {
                val status = shown.status
                if (status != null) {
                    HeroCard { BudgetHero(status) }
                } else {
                    Panel {
                        EmptyState(
                            Icons.Outlined.Savings,
                            "No ${period.label.lowercase()} limits yet",
                            "Tap a category below to set a limit you don't want to pass in a ${period.unit()}.",
                        )
                    }
                }
            }
            if (budgeted.isNotEmpty()) {
                risingItem(entrance, 2, "budgeted") {
                    Panel {
                        budgeted.forEach { category ->
                            BudgetRow(category, spent[category.id] ?: 0, category.budget(period)!!) { editing = category }
                        }
                    }
                }
            }
            if (unbudgeted.isNotEmpty()) {
                risingItem(entrance, 3, "unbudgeted") {
                    Row(Modifier.padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Without a limit", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { scope.launch { suggestions = vm.budgetSuggestions(period) } }) {
                            Icon(Icons.Outlined.AutoAwesome, null, Modifier.padding(end = 6.dp).size(18.dp))
                            Text("Suggest limits")
                        }
                    }
                    Panel {
                        unbudgeted.forEach { category ->
                            ItemRow(
                                category.name,
                                detail = spent[category.id]?.let { "${LocalCurrency.current.format(it)} so far" },
                                leading = { EmojiBadge(category.emoji, category.id) },
                                onClick = { editing = category },
                            ) { Text("Set", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                        }
                    }
                }
            }
        }
    }

    editing?.let { category ->
        BudgetSheet(category, period, onDismiss = { editing = null }) { vm.save(category.withBudget(period, it)) }
    }
    dashboard?.takeIf { settingGoal }?.let {
        GoalSheet(it.overview.plan, onDismiss = { settingGoal = false }, onSave = vm::setGoal)
    }
    suggestions?.let { list ->
        SuggestionsSheet(list, period, onDismiss = { suggestions = null }) { vm.saveBudgets(period, list) }
    }
}

private fun BudgetPeriod.unit() = if (this == BudgetPeriod.WEEK) "week" else "month"

@Composable
private fun SuggestionsSheet(list: List<Pair<Category, Long>>, period: BudgetPeriod, onDismiss: () -> Unit, onApply: () -> Unit) {
    val currency = LocalCurrency.current
    val none = list.isEmpty()
    FormSheet(
        title = if (none) "Nothing to suggest yet" else "Suggested limits",
        onDismiss = onDismiss,
        action = if (none) "OK" else "Use these limits",
        onAction = { if (!none) onApply() },
    ) {
        Text(
            if (none) "Suggestions need last month's entries, or a recurring expense such as rent."
            else "Per ${period.unit()}, from your past spending and recurring items. You can change any of them later.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        list.forEach { (category, amount) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                EmojiBadge(category.emoji, category.id)
                Text(category.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(currency.format(amount), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** The contents of a [HeroCard]: where the period is heading. What is left is never offered as money to spend. */
@Composable
fun BudgetHero(status: BudgetStatus) {
    val currency = LocalCurrency.current
    val over = status.left < 0
    val projected = status.projected
    val heading = projected != null && projected > status.budget
    val finished = status.daysLeft == 0
    val (title, amount) = when {
        over -> "Past your limits by" to -status.left
        finished -> "Kept within your limits" to status.left
        projected == null -> "Your limits add up to" to status.budget
        heading -> "Heading past your limits by about" to roughly(projected - status.budget)
        else -> "On pace to keep about" to roughly(status.budget - projected)
    }
    Text(title, style = MaterialTheme.typography.labelLarge, color = Hero.muted)
    CountingAmount(amount, MaterialTheme.typography.displaySmall, if (over || heading) Hero.alert else Hero.content)
    Meter(
        status.spent.toFloat() / status.budget,
        if (over || heading) Hero.alert else Hero.accent,
        Modifier.padding(top = 12.dp, bottom = 8.dp),
        track = Hero.overlay,
    )
    Text(
        "${currency.format(status.spent)} used of ${currency.format(status.budget)}",
        style = MaterialTheme.typography.bodyMedium,
        color = Hero.muted,
    )
    if (finished) return
    val excess = (projected ?: 0) - status.budget
    val advice = when {
        over -> "Pausing extras for the ${status.daysLeft} days left keeps this from growing."
        heading -> "${currency.format(roughly(excess / status.daysLeft + 999))} less a day brings you back inside."
        projected != null -> "Whatever stays unspent is yours to save."
        else -> "Too early to see a pace. Check back in a few days."
    } + if (status.upcoming > 0) " ${currency.format(status.upcoming)} of bills is still to come." else ""
    Surface(Modifier.padding(top = 14.dp).fillMaxWidth(), MaterialTheme.shapes.small, Hero.overlay, Hero.content) {
        Text(advice, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun BudgetRow(category: Category, spent: Long, budget: Long, onClick: () -> Unit) {
    val currency = LocalCurrency.current
    val color = when {
        spent > budget -> MaterialTheme.colorScheme.error
        spent * 10 >= budget * 8 -> LocalChartColors.current.warning
        else -> MaterialTheme.colorScheme.primary
    }
    MeterRow(
        category,
        if (spent > budget) "${currency.format(spent - budget)} over" else "${spent * 100 / budget}% used",
        spent.toFloat() / budget,
        color,
        "${currency.format(spent)} of your ${currency.format(budget)} limit",
        amountColor = color,
        onClick = onClick,
    )
}

@Composable
fun BudgetSheet(category: Category, period: BudgetPeriod, onDismiss: () -> Unit, suggested: Long? = null, onSave: (Long?) -> Unit) {
    val current = category.budget(period)
    var text by remember { mutableStateOf((current ?: suggested)?.let(::amountToInput).orEmpty()) }
    val focus = remember { FocusRequester() }
    val amount = parseAmount(text)
    FormSheet(
        title = "${category.emoji} ${category.name}",
        onDismiss = onDismiss,
        action = "Save limit",
        enabled = amount != null,
        onAction = { onSave(amount) },
        secondary = if (current == null) null else "Remove limit",
        onSecondary = { onSave(null) },
    ) {
        Text("The most this should take in a ${period.unit()}. Lower means more saved.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        AmountInput(text, { text = it }, focus)
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
