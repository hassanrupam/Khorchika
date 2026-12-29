package com.khorchika.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.BudgetPeriod
import com.khorchika.app.Insights
import com.khorchika.app.Overview
import com.khorchika.app.Range
import com.khorchika.app.TipKind
import com.khorchika.app.Upcoming
import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.Category
import com.khorchika.app.data.RuleKind
import com.khorchika.app.findings
import com.khorchika.app.format
import com.khorchika.app.roughly
import com.khorchika.app.totals
import com.khorchika.app.upcoming
import com.khorchika.app.withBudget
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** The whole picture at a glance: all the money, this month's saving, and what would help most. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    vm: AppViewModel,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit,
    onTransfer: (Long) -> Unit,
    onRule: (Long) -> Unit,
    onPlan: () -> Unit,
    onAccounts: () -> Unit,
    onActivity: () -> Unit,
    onInsights: (Range) -> Unit,
    onSettings: () -> Unit,
) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val bills by vm.bills.collectAsStateWithLifecycle()
    val (remindersOn, askForReminders) = rememberReminderPermission()
    val budget by vm.currentBudget.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val latest by vm.latest.collectAsStateWithLifecycle()
    val setupHidden by vm.setupHidden.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    val entrance = rememberEntrance(ready = dashboard != null && rules != null && budget != null)
    var settingGoal by remember { mutableStateOf(false) }
    var limiting by remember { mutableStateOf<Category?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(greeting(), style = MaterialTheme.typography.titleLarge)
                        Text(
                            today.format(homeDay),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "Settings") } },
            )
        },
        floatingActionButton = { AddButton(expanded = atTop, onAdd) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = list,
            contentPadding = PaddingValues(start = Gutter, end = Gutter, top = 4.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val data = dashboard ?: return@LazyColumn
            val loadedRules = rules ?: return@LazyColumn
            val loadedBudget = budget ?: return@LazyColumn
            val overview = data.overview
            risingItem(entrance, 0, "hero") { OverviewHero(overview) { onInsights(Range.ALL) } }
            if (bills.isNotEmpty()) {
                risingItem(entrance, 1, "bills") { BillsPanel(bills, today) { vm.openBill(it.item.rule.id) } }
            }
            // Until the guide is done with, it is the one asking for a goal.
            if (overview.plan.goal != null || setupHidden == true) risingItem(entrance, 1, "goal") { GoalCard(overview.plan) { settingGoal = true } }
            if (!remindersOn && loadedRules.any { it.rule.confirm && it.rule.active }) {
                risingItem(entrance, 2, "reminders") { ReminderPrompt(askForReminders) }
            }
            val steps = listOf(
                SetupStep("Enter your balances", "Cash, bank, bKash and Nagad", onAccounts, accounts.any { it.account.openingBalance != 0L }),
                SetupStep("Add salary, rent, bills or DPS", "Get reminders and never miss a payment", { onRule(0) }, loadedRules.isNotEmpty()),
                SetupStep("Set a savings goal", "See every day whether you're on track", { settingGoal = true }, overview.plan.goal != null),
                SetupStep("Set limits", "Know early when a category runs high", onPlan, loadedBudget.status != null),
            )
            if (setupHidden == false && steps.any { !it.done }) risingItem(entrance, 2, "setup") { SetupCard(steps, vm::hideSetup) }
            if (data.month.totals.expense > 0) {
                risingItem(entrance, 2, "coach") {
                    CoachPanel(overview, hasUsual = data.month.trends.isNotEmpty()) { tip ->
                        when {
                            tip.kind == TipKind.MOVE -> onTransfer(0)
                            tip.ruleId != null -> onRule(tip.ruleId)
                            else -> limiting = tip.category
                        }
                    }
                }
                risingItem(entrance, 3, "compare") { ComparePanel(data.month) { onInsights(Range.MONTH) } }
            }
            if (latest.isNotEmpty()) risingItem(entrance, 4, "wins") { Wins(overview) }
            // Anything already open is under "To pay".
            val open = bills.associate { it.item.rule.id to it.count }
            val seen = mutableMapOf<Long, Int>()
            val next = upcoming(loadedRules, accounts.associate { it.account.id to it.balance }, today, today.plusMonths(1))
                .filter { seen.merge(it.item.rule.id, 1, Int::plus)!! > (open[it.item.rule.id] ?: 0) }.take(3)
            if (next.isNotEmpty()) {
                risingItem(entrance, 5, "upcoming") {
                    SectionHeader("Coming up")
                    Panel { next.forEach { UpcomingRow(it, today, onRule) } }
                }
            }
            risingItem(entrance, 6, "accounts") {
                LinkHeader("Accounts", "See all", onAccounts)
                AccountStrip(accounts, onAccounts)
            }
            if (latest.isNotEmpty()) {
                risingItem(entrance, 7, "latest") {
                    LinkHeader("Latest", "See all", onActivity)
                    Panel {
                        latest.forEach { item ->
                            ItemRow(
                                item.category.name,
                                detail = listOf(dayLabel(item.date), item.entry.note).filter { it.isNotEmpty() }.joinToString(" · "),
                                leading = { EmojiBadge(item.category.emoji, item.category.id) },
                                onClick = { onOpen(item.entry.id) },
                            ) { Amount(if (item.isExpense) RuleKind.EXPENSE else RuleKind.INCOME, item.entry.amount) }
                        }
                    }
                }
            }
        }
    }

    val data = dashboard
    if (settingGoal && data != null) {
        GoalSheet(data.overview.plan, onDismiss = { settingGoal = false }, onSave = vm::setGoal)
    }
    limiting?.let { category ->
        val period = budget?.period ?: BudgetPeriod.MONTH
        // A limit at the usual amount asks for no more than going back to normal.
        val usual = data?.month?.trends?.find { it.category.id == category.id }?.usualFull?.let(::roughly)
        BudgetSheet(
            category, period, onDismiss = { limiting = null },
            suggested = usual?.let { if (period == BudgetPeriod.WEEK) roughly(it * 12 / 52) else it }?.takeIf { it > 0 },
        ) { vm.save(category.withBudget(period, it)) }
    }
}

private val homeDay = DateTimeFormatter.ofPattern("EEEE, d MMMM")

private fun greeting(): String = when (LocalTime.now().hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun OverviewHero(data: Overview, onClick: () -> Unit) {
    val currency = LocalCurrency.current
    HeroCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("All your money", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Hero.muted)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "See your overall view", Modifier.size(20.dp), tint = Hero.muted)
        }
        CountingAmount(data.money, MaterialTheme.typography.displayMedium)
        if (data.monthChange != 0L) {
            val up = data.monthChange > 0
            Text(
                if (up) "${currency.format(data.monthChange)} kept so far this month"
                else "${currency.format(-data.monthChange)} more out than in so far this month",
                style = MaterialTheme.typography.bodyMedium,
                color = if (up) Hero.accent else Hero.alert,
            )
        }
        if (data.history.size > 7) Sparkline(data.history.map { it.balance }, Hero.accent, Modifier.padding(top = 14.dp))
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroFigure("Everyday", data.everyday, Modifier.weight(1f))
            HeroFigure("Savings", data.savings, Modifier.weight(1f))
        }
    }
}

/** This month against last, then the categories that moved most from their usual. */
@Composable
private fun ComparePanel(month: Insights, onOpen: () -> Unit) {
    LinkHeader("Compared with last month", "All trends", onOpen)
    Panel {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SpendingChart(month, compact = true)
            findings(month, LocalCurrency.current).firstOrNull()?.let {
                Text(it.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        month.trends.take(3).forEach { TrendRow(it, running = true) }
    }
}

@Composable
private fun Wins(data: Overview) {
    val tiles = listOfNotNull(
        data.cushion?.let {
            val text = if (it >= 100) "${it / 10}" else "${it / 10}.${it % 10}"
            Triple(Icons.Outlined.Shield, text, "months your money would last")
        },
        data.streak.takeIf { it > 0 }?.let { Triple(Icons.Outlined.LocalFireDepartment, "$it", if (it == 1) "month ended with money kept" else "months in a row with money kept") },
        data.noSpendDays.takeIf { it > 0 }?.let { Triple(Icons.Outlined.EventAvailable, "$it", if (it == 1) "no-spend day this month" else "no-spend days this month") },
    )
    if (tiles.isEmpty()) return
    SectionHeader("What's going well")
    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.forEach { (icon, figure, label) ->
            Panel(Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.padding(14.dp)) {
                    Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(figure, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineMedium)
                    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private class SetupStep(val title: String, val detail: String, val onClick: () -> Unit, val done: Boolean)

@Composable
private fun SetupCard(steps: List<SetupStep>, onHide: () -> Unit) {
    Panel {
        Row(Modifier.padding(start = 18.dp, end = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Get set up", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(
                "${steps.count { it.done }} of ${steps.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = onHide) { Icon(Icons.Default.Close, "Hide setup guide", Modifier.size(20.dp)) }
        }
        steps.forEach { step ->
            ItemRow(
                step.title,
                Modifier.alpha(if (step.done) 0.6f else 1f),
                detail = if (step.done) "Done" else step.detail,
                leading = {
                    Icon(
                        if (step.done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = step.onClick,
            ) {
                if (!step.done) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun AccountStrip(accounts: List<AccountBalance>, onClick: () -> Unit) {
    val currency = LocalCurrency.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        accounts.forEach { (account, balance) ->
            val source = remember { MutableInteractionSource() }
            Surface(
                onClick,
                Modifier.pressScale(source, 0.94f),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                interactionSource = source,
            ) {
                Column(Modifier.widthIn(min = 124.dp).padding(14.dp)) {
                    AccountBadge(account)
                    Text(
                        account.name,
                        Modifier.padding(top = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        currency.format(balance),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpcomingRow(next: Upcoming, today: LocalDate, onRule: (Long) -> Unit) {
    val currency = LocalCurrency.current
    val rule = next.item.rule
    val days = ChronoUnit.DAYS.between(today, next.date)
    ItemRow(
        next.item.title,
        detail = "${if (days == 1L) "Tomorrow" else "In $days days"} · ${next.item.route()}",
        warning = if (next.shortBy > 0) "${next.item.account.name} will be ${currency.format(next.shortBy)} short" else null,
        leading = { RuleBadge(next.item) },
        onClick = { onRule(rule.id) },
    ) { Amount(rule.kind, rule.amount) }
}
