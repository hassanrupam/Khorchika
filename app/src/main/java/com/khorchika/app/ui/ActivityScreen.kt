package com.khorchika.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.Totals
import com.khorchika.app.data.EntryWithCategory
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.TransferWithAccounts
import com.khorchika.app.format
import com.khorchika.app.totals
import java.time.LocalDate
import kotlin.math.abs

/** Everything recorded, a month at a time, and the search over all of it. */
@Composable
fun ActivityScreen(vm: AppViewModel, onAdd: () -> Unit, onOpen: (Long) -> Unit, onTransfer: (Long) -> Unit) {
    val state by vm.monthState.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val entrance = rememberEntrance(ready = state.entries != null)
    val atTop by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(searching, query) { vm.search(if (searching) query else "") }
    BackHandler(enabled = searching) { searching = false }

    Scaffold(
        topBar = {
            if (searching) {
                SearchBar(query, onQuery = { query = it }, onClose = { searching = false })
            } else {
                MonthTopBar(state.month, vm::showMonth) {
                    IconButton(onClick = { query = ""; searching = true }) {
                        Icon(Icons.Default.Search, "Search all entries")
                    }
                }
            }
        },
        floatingActionButton = {
            if (!searching) AddButton(expanded = atTop, onAdd)
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = list,
            contentPadding = PaddingValues(start = Gutter, end = Gutter, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (searching) {
                if (results.isEmpty()) {
                    item {
                        if (query.isBlank()) {
                            EmptyState(Icons.Default.Search, "Search every month", "Type part of a note or a category name.")
                        } else {
                            EmptyState(Icons.Default.Search, "Nothing found", "No note or category contains “${query.trim()}”.")
                        }
                    }
                }
                timeline(entrance, results, emptyList(), onOpen, onTransfer)
                return@LazyColumn
            }
            val entries = state.entries ?: return@LazyColumn
            if (entries.isEmpty() && state.transfers.isEmpty()) {
                risingItem(entrance, 0, "empty") {
                    EmptyState(
                        Icons.AutoMirrored.Outlined.ReceiptLong,
                        "No entries this month",
                        "Tap “Add entry” to record what you earned or paid for.",
                    )
                }
                return@LazyColumn
            }
            risingItem(entrance, 0, "kept") { HeroCard { KeptFigures(entries.totals()) } }
            timeline(entrance, entries, state.transfers, onOpen, onTransfer)
        }
    }
}

@Composable
fun AddButton(expanded: Boolean, onAdd: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onAdd,
        expanded = expanded,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        icon = { Icon(Icons.Default.Add, "Add entry") },
        text = { Text("Add entry") },
    )
}

/** The contents of a [HeroCard] for any period: what was kept comes first, what was spent second. */
@Composable
fun KeptFigures(totals: Totals, more: @Composable RowScope.() -> Unit = {}) {
    val over = totals.balance < 0
    val label = when {
        totals.income == 0L -> "Spent"
        over -> "Spent beyond your income"
        else -> "Kept"
    }
    Text(label, style = MaterialTheme.typography.labelLarge, color = Hero.muted)
    CountingAmount(abs(totals.balance), MaterialTheme.typography.displaySmall, if (over && totals.income > 0) Hero.alert else Hero.content)
    if (totals.income > 0) {
        if (!over) {
            Text("${totals.balance * 100 / totals.income}% of what came in", style = MaterialTheme.typography.bodyMedium, color = Hero.muted)
        }
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HeroFigure("Income", totals.income, Modifier.weight(1f))
            HeroFigure("Spent", totals.expense, Modifier.weight(1f))
            more()
        }
    }
}

@Composable
fun HeroFigure(label: String, value: Long, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Hero.muted)
        CountingAmount(value, MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close search") }
        },
        title = {
            TextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text("Search notes and categories") },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
    )
}

/** One card per day, newest first, headed by what was spent that day. */
private fun LazyListScope.timeline(
    entrance: Entrance,
    entries: List<EntryWithCategory>,
    transfers: List<TransferWithAccounts>,
    onOpen: (Long) -> Unit,
    onTransfer: (Long) -> Unit,
) {
    val entriesOn = entries.groupBy { it.date }
    val transfersOn = transfers.groupBy { it.date }
    (entriesOn.keys + transfersOn.keys).sortedDescending().forEachIndexed { index, date ->
        risingItem(entrance, 4 + index, "day-$date") {
            val day = entriesOn[date].orEmpty()
            val spent = day.totals().expense
            SectionHeader(dayLabel(date), trailing = if (spent > 0) LocalCurrency.current.format(spent) else null)
            Panel {
                day.forEach { item ->
                    ItemRow(
                        item.category.name,
                        detail = listOf(item.account.name, item.entry.note).filter { it.isNotEmpty() }.joinToString(" · "),
                        leading = { EmojiBadge(item.category.emoji, item.category.id) },
                        onClick = { onOpen(item.entry.id) },
                    ) { Amount(if (item.isExpense) RuleKind.EXPENSE else RuleKind.INCOME, item.entry.amount) }
                }
                transfersOn[date].orEmpty().forEach { item ->
                    ItemRow(
                        item.transfer.note.ifEmpty { if (item.to.kind.isSavings) "Saved" else "Transfer" },
                        detail = "${item.from.name} → ${item.to.name}",
                        leading = { AccountBadge(item.to) },
                        onClick = { onTransfer(item.transfer.id) },
                    ) { Amount(RuleKind.TRANSFER, item.transfer.amount) }
                }
            }
        }
    }
}

/** The sign, not just the colour, tells income from expense; transfers have none. */
@Composable
fun Amount(kind: RuleKind, amount: Long) {
    val sign = when (kind) {
        RuleKind.INCOME -> "+"
        RuleKind.EXPENSE -> "−"
        RuleKind.TRANSFER -> ""
    }
    Text(
        sign + LocalCurrency.current.format(amount),
        style = MaterialTheme.typography.titleMedium,
        color = when (kind) {
            RuleKind.INCOME -> MaterialTheme.colorScheme.primary
            RuleKind.EXPENSE -> MaterialTheme.colorScheme.onSurface
            RuleKind.TRANSFER -> MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

fun dayLabel(date: LocalDate): String = when (date) {
    LocalDate.now() -> "Today"
    LocalDate.now().minusDays(1) -> "Yesterday"
    else -> date.format(dayFormat)
}
