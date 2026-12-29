package com.khorchika.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.data.Account
import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.AccountKind
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.RuleWithDetails
import com.khorchika.app.format
import java.time.LocalDate

/** Where the money is, and what moves it automatically. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(vm: AppViewModel, onRule: (Long) -> Unit) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val currency = LocalCurrency.current
    var editing by remember { mutableStateOf<AccountBalance?>(null) }
    val entrance = rememberEntrance(ready = accounts.isNotEmpty() && rules != null)
    val (savings, everyday) = accounts.partition { it.account.kind.isSavings }

    Scaffold(topBar = { TopAppBar(title = { Text("Accounts", style = MaterialTheme.typography.titleLarge) }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            risingItem(entrance, 0, "total") {
                HeroCard {
                    Text("Main balance", style = MaterialTheme.typography.labelLarge, color = Hero.muted)
                    CountingAmount(everyday.sumOf { it.balance }, MaterialTheme.typography.displaySmall)
                    if (savings.isNotEmpty()) {
                        Text(
                            "+ ${currency.format(savings.sumOf { it.balance })} in savings",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Hero.muted,
                        )
                    }
                }
            }
            val (mobile, other) = everyday.partition { it.account.kind == AccountKind.MOBILE }
            listOf(
                Triple("Cash and bank", other, AccountKind.BANK),
                Triple("MFS", mobile, AccountKind.MOBILE),
                Triple("Savings", savings, AccountKind.DPS),
            ).forEachIndexed { index, (title, group, newKind) ->
                risingItem(entrance, 1 + index, title) {
                    val total = currency.format(group.sumOf { it.balance }).takeIf { group.size > 1 }
                    SectionHeader(title, trailing = total, addLabel = "Add") {
                        editing = AccountBalance(Account(name = "", kind = newKind), 0)
                    }
                    Panel {
                        if (group.isEmpty()) {
                            Note(
                                when (newKind) {
                                    AccountKind.DPS -> "Add a DPS or investment to track what you've saved."
                                    AccountKind.MOBILE -> "Add bKash, Nagad, Rocket, Upay or another mobile wallet."
                                    else -> "Add your cash and bank accounts."
                                },
                            )
                        }
                        group.forEach { item ->
                            ItemRow(
                                item.account.name,
                                detail = (item.account.provider?.label ?: item.account.kind.label).takeIf { it != item.account.name },
                                leading = { AccountBadge(item.account) },
                                onClick = { editing = item },
                            ) {
                                Text(
                                    currency.format(item.balance),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (item.balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            val loaded = rules ?: return@LazyColumn
            risingItem(entrance, 4, "recurring") {
                SectionHeader("Recurring", addLabel = "Add recurring") { onRule(0) }
                Panel {
                    if (loaded.isEmpty()) Note("Set up salary, rent, DPS and bills once. You're reminded of what has to be paid, and the rest is added on its date.")
                    loaded.forEach { item ->
                        ItemRow(
                            item.title,
                            Modifier.alpha(if (item.rule.active) 1f else 0.6f),
                            detail = "${currency.format(item.rule.amount)} ${item.route()}\n${item.schedule()}",
                            leading = { RuleBadge(item) },
                            onClick = { onRule(item.rule.id) },
                        ) {
                            Switch(
                                checked = item.rule.active,
                                onCheckedChange = { vm.setActive(item.rule, it) },
                                enabled = !item.rule.isFinished,
                                modifier = Modifier.semantics { contentDescription = "${item.title} active" },
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { item ->
        AccountSheet(
            item,
            onDismiss = { editing = null },
            onSave = { vm.save(it) },
            onDelete = if (item.account.id == 0L) null else ({ vm.deleteAccount(item.account) }),
        )
    }
}

@Composable
fun RuleBadge(item: RuleWithDetails) {
    val category = item.category
    if (category != null) EmojiBadge(category.emoji, category.id) else item.toAccount?.let { AccountBadge(it) }
}

/** "to Bank", "from Cash" or "Bank → DPS". */
fun RuleWithDetails.route(): String = when (rule.kind) {
    RuleKind.INCOME -> "to ${account.name}"
    RuleKind.EXPENSE -> "from ${account.name}"
    RuleKind.TRANSFER -> "${account.name} → ${toAccount?.name.orEmpty()}"
}

private fun RuleWithDetails.schedule(): String = when {
    rule.isFinished -> "Finished"
    !rule.active -> "Paused"
    rule.confirm && rule.nextDay + rule.windowDays < LocalDate.now().toEpochDay() -> "Overdue since ${formatDay(rule.nextDay + rule.windowDays)}"
    rule.confirm -> "${rule.frequency.label}, pay by ${formatDay(rule.nextDay + rule.windowDays)}"
    else -> "${rule.frequency.label}, next ${formatDay(rule.nextDay)}"
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        Modifier.padding(18.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
